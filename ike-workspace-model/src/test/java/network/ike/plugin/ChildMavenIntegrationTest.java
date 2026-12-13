package network.ike.plugin;

import network.ike.support.enums.TypedMarker;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * A real Maven that a goal starts reads its caller's settings and
 * local repository, not its user's (IKE-Network/ike-issues#1469).
 *
 * <p>No mocks. Each test runs a real outer Maven — the Maven running
 * this build ({@code maven.home}, passed by Surefire) — under a scratch
 * user home whose own {@code settings.xml} names the mirror
 * {@code home-mirror}. A stand-in goal ({@code ChildMavenProbe}, a
 * lifecycle participant compiled here against that Maven and loaded
 * with {@code -Dmaven.ext.class.path}) reads {@link ChildMaven} from
 * the outer Maven's session, as a goal does, and starts a real child
 * Maven through {@link ReleaseSupport#exec} in a scratch project.
 *
 * <p>The child project's parent POM exists only in a file repository
 * that the caller's mirrors reach ({@code caller-mirror},
 * {@code install-mirror}, {@code project-mirror}); the user home's
 * {@code home-mirror} reaches an empty one. So the child builds only
 * if it read the caller's settings, and the
 * {@code _remote.repositories} file Maven writes beside the parent POM
 * in the local repository names the mirror that served it — the proof
 * of which settings the child read, and which local repository it
 * wrote to.
 */
@DisabledOnOs(value = OS.WINDOWS, disabledReason = "starts bin/mvn, a POSIX script")
class ChildMavenIntegrationTest {

    private static final String PARENT_DIR = "t/ike/child-parent/1";

    @TempDir
    Path tmp;

    private Path mavenHome;
    private Path home;
    private Path outer;
    private Path child;
    private Path commandFile;
    private String extClassPath;

    @BeforeEach
    void scaffold() throws Exception {
        String mavenHomeProperty = System.getProperty("maven.home");
        assumeTrue(mavenHomeProperty != null
                        && Files.isExecutable(Path.of(mavenHomeProperty, "bin", "mvn")),
                "needs the Maven running the build (maven.home, set by Surefire)");
        mavenHome = Path.of(mavenHomeProperty);

        Path callerRemote = Files.createDirectories(tmp.resolve("caller-remote"));
        Files.createDirectories(callerRemote.resolve(PARENT_DIR));
        Path parentPom = callerRemote.resolve(PARENT_DIR).resolve("child-parent-1.pom");
        Files.writeString(parentPom, """
                <project xmlns="http://maven.apache.org/POM/4.0.0">
                  <modelVersion>4.0.0</modelVersion>
                  <groupId>t.ike</groupId>
                  <artifactId>child-parent</artifactId>
                  <version>1</version>
                  <packaging>pom</packaging>
                </project>
                """);
        // Maven 4 refuses an artifact a repository serves without a checksum.
        Files.writeString(parentPom.resolveSibling("child-parent-1.pom.sha1"),
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1")
                        .digest(Files.readAllBytes(parentPom))));
        Path homeRemote = Files.createDirectories(tmp.resolve("home-remote"));

        home = Files.createDirectories(tmp.resolve("home"));
        writeSettings(home.resolve(".m2/settings.xml"), "home-mirror", homeRemote);

        outer = project("outer", """
                <project xmlns="http://maven.apache.org/POM/4.0.0">
                  <modelVersion>4.0.0</modelVersion>
                  <groupId>t.ike</groupId>
                  <artifactId>outer</artifactId>
                  <version>1</version>
                  <packaging>pom</packaging>
                </project>
                """);
        child = project("child", """
                <project xmlns="http://maven.apache.org/POM/4.0.0">
                  <modelVersion>4.0.0</modelVersion>
                  <parent>
                    <groupId>t.ike</groupId>
                    <artifactId>child-parent</artifactId>
                    <version>1</version>
                    <relativePath/>
                  </parent>
                  <artifactId>child</artifactId>
                  <packaging>pom</packaging>
                </project>
                """);
        commandFile = tmp.resolve("child-command.txt");
        extClassPath = compileProbe();
    }

    @Test
    void child_readsTheCallersSettingsFile_notItsUsers() throws Exception {
        Path caller = writeSettings(tmp.resolve("caller.xml"), "caller-mirror", callerRemote());

        Run run = outerMaven("-s", caller.toString());

        assertThat(run.exit()).as(run.output()).isZero();
        assertThat(childCommand()).containsExactly(mvn(),
                "-s", caller.toString(), "-B", "validate");
        assertThat(servedBy(home.resolve(".m2/repository"))).isEqualTo("caller-mirror");
        assertThat(run.output()).doesNotContain("home-mirror");
    }

    @Test
    void child_resolvesIntoTheCallersLocalRepository_andNotTheUsers() throws Exception {
        Path caller = writeSettings(tmp.resolve("caller.xml"), "caller-mirror", callerRemote());
        Path callerRepository = tmp.resolve("caller-repository");

        Run run = outerMaven("-s", caller.toString(),
                "-Dmaven.repo.local=" + callerRepository);

        assertThat(run.exit()).as(run.output()).isZero();
        assertThat(childCommand()).containsExactly(mvn(),
                "-s", caller.toString(),
                "-Dmaven.repo.local=" + callerRepository,
                "-B", "validate");
        assertThat(servedBy(callerRepository)).isEqualTo("caller-mirror");
        assertThat(home.resolve(".m2/repository")).doesNotExist();
    }

    @Test
    void child_givenNothing_whenTheCallerSetNothing_readsItsUsersSettingsAsBefore()
            throws Exception {
        Run run = outerMaven();

        // Today's command, unchanged: the wrapper and the goals. The
        // outer Maven's own -D values (the probe's) are not passed on.
        assertThat(childCommand()).containsExactly(mvn(), "-B", "validate");
        // And this fixture tells the two apart: on its user's settings
        // the child cannot find the parent.
        assertThat(run.exit()).isNotZero();
        assertThat(run.output()).contains("home-mirror")
                .contains("t.ike:child-parent");
    }

    @Test
    void child_getsPathsWithSpacesWhole() throws Exception {
        Path caller = writeSettings(tmp.resolve("caller settings/settings.xml"),
                "caller-mirror", callerRemote());
        Path callerRepository = tmp.resolve("caller repository");

        Run run = outerMaven("-s", caller.toString(),
                "-Dmaven.repo.local=" + callerRepository);

        assertThat(run.exit()).as(run.output()).isZero();
        assertThat(servedBy(callerRepository)).isEqualTo("caller-mirror");
        assertThat(home.resolve(".m2/repository")).doesNotExist();
    }

    @Test
    void child_readsUserSettingsTheCallerNamedByProperty() throws Exception {
        Path caller = writeSettings(tmp.resolve("caller.xml"), "caller-mirror", callerRemote());

        Run run = outerMaven("-Dmaven.user.settings=" + caller);

        assertThat(run.exit()).as(run.output()).isZero();
        assertThat(childCommand()).containsExactly(mvn(),
                "-s", caller.toString(), "-B", "validate");
        assertThat(servedBy(home.resolve(".m2/repository"))).isEqualTo("caller-mirror");
    }

    @Test
    void child_readsTheInstallationSettingsTheCallerNamed() throws Exception {
        // No user settings, so the installation settings' mirror decides.
        Files.delete(home.resolve(".m2/settings.xml"));
        Path install = writeSettings(tmp.resolve("install.xml"), "install-mirror", callerRemote());

        Run run = outerMaven("-is", install.toString());

        assertThat(run.exit()).as(run.output()).isZero();
        assertThat(childCommand()).containsExactly(mvn(),
                "-Dmaven.installation.settings=" + install, "-B", "validate");
        assertThat(servedBy(home.resolve(".m2/repository"))).isEqualTo("install-mirror");
    }

    @Test
    void child_readsTheProjectSettingsTheCallerNamed() throws Exception {
        Files.delete(home.resolve(".m2/settings.xml"));
        Path project = writeSettings(tmp.resolve("project.xml"), "project-mirror", callerRemote());

        Run run = outerMaven("-ps", project.toString());

        assertThat(run.exit()).as(run.output()).isZero();
        assertThat(childCommand()).containsExactly(mvn(),
                "-Dmaven.project.settings=" + project, "-B", "validate");
        assertThat(servedBy(home.resolve(".m2/repository"))).isEqualTo("project-mirror");
    }

    // ── Fixture ──────────────────────────────────────────────────────

    private record Run(int exit, String output) {}

    /**
     * Runs the outer Maven in {@code outer} under the scratch user home,
     * with the stand-in goal loaded; {@code callerArgs} are what its
     * caller gave it.
     */
    private Run outerMaven(String... callerArgs) throws Exception {
        List<String> command = new ArrayList<>(List.of(mvn(), "-B"));
        command.addAll(Arrays.asList(callerArgs));
        command.add("-Dmaven.ext.class.path=" + extClassPath);
        command.add("-Dike.probe.childDir=" + child);
        command.add("-Dike.probe.commandFile=" + commandFile);
        command.add("validate");

        ProcessBuilder pb = new ProcessBuilder(command)
                .directory(outer.toFile())
                .redirectErrorStream(true);
        Map<String, String> env = pb.environment();
        // The scratch home is every Maven's home here, the child's
        // included (it inherits this environment), and nothing of the
        // machine's own Maven setup leaks in.
        env.remove("MAVEN_ARGS");
        env.remove("MAVEN_CONFIG");
        env.put("MAVEN_SKIP_RC", "true");
        env.put("HOME", home.toString());
        env.put("MAVEN_OPTS", "-Duser.home=" + home);
        env.put("JAVA_HOME", System.getProperty("java.home"));
        Process process = pb.start();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        Thread drain = Thread.ofVirtual().start(() -> {
            try (InputStream in = process.getInputStream()) {
                in.transferTo(output);
            } catch (IOException ignored) {
                // the process ended
            }
        });
        if (!process.waitFor(5, TimeUnit.MINUTES)) {
            process.destroyForcibly();
            throw new AssertionError("outer Maven did not finish in 5 minutes: "
                    + output.toString(StandardCharsets.UTF_8));
        }
        drain.join();
        return new Run(process.exitValue(), output.toString(StandardCharsets.UTF_8));
    }

    private String mvn() {
        return mavenHome.resolve("bin").resolve("mvn").toString();
    }

    private Path callerRemote() {
        return tmp.resolve("caller-remote");
    }

    private List<String> childCommand() throws IOException {
        assertThat(commandFile).as("the stand-in goal ran").exists();
        return Files.readAllLines(commandFile);
    }

    /**
     * The repository id recorded beside the parent POM in
     * {@code localRepository}: the mirror the child resolved it through.
     * Maven 4 records a mirror as {@code <id>-<sha1 of what it
     * mirrors>}; the suffix is dropped here.
     */
    private static String servedBy(Path localRepository) throws IOException {
        Path record = localRepository.resolve(PARENT_DIR).resolve("_remote.repositories");
        assertThat(record).as("the child resolved the parent into " + localRepository)
                .exists();
        return Files.readAllLines(record).stream()
                .filter(line -> line.startsWith("child-parent-1.pom>"))
                .map(line -> line.substring("child-parent-1.pom>".length(),
                        line.length() - 1))
                .map(id -> id.replaceFirst("-[0-9a-f]{40}$", ""))
                .findFirst().orElseThrow();
    }

    private static Path writeSettings(Path file, String mirrorId, Path remote)
            throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, """
                <settings>
                  <mirrors>
                    <mirror>
                      <id>%s</id>
                      <mirrorOf>*</mirrorOf>
                      <url>%s</url>
                    </mirror>
                  </mirrors>
                </settings>
                """.formatted(mirrorId, remote.toUri()));
        return file;
    }

    private Path project(String name, String pom) throws IOException {
        Path dir = Files.createDirectories(tmp.resolve(name));
        Files.createDirectories(dir.resolve(".mvn"));
        Files.writeString(dir.resolve("pom.xml"), pom);
        return dir;
    }

    /**
     * Compiles the stand-in goal against the outer Maven's own jars and
     * this module's classes, and returns its
     * {@code maven.ext.class.path}.
     */
    private String compileProbe() throws Exception {
        Path source = tmp.resolve("probe-src/network/ike/plugin/probe/ChildMavenProbe.java");
        Files.createDirectories(source.getParent());
        try (InputStream in = getClass().getResourceAsStream(
                "/child-maven-probe/ChildMavenProbe.java")) {
            assertThat(in).as("probe source on the test classpath").isNotNull();
            Files.write(source, in.readAllBytes());
        }
        Path classes = Files.createDirectories(tmp.resolve("probe-classes"));
        Path model = location(ChildMaven.class);
        Path javaSupport = location(TypedMarker.class);
        String classpath;
        try (Stream<Path> jars = Stream.concat(
                Files.list(mavenHome.resolve("lib")), Files.list(mavenHome.resolve("boot")))) {
            classpath = Stream.concat(
                            jars.filter(jar -> jar.toString().endsWith(".jar")),
                            Stream.of(model))
                    .map(Path::toString)
                    .collect(Collectors.joining(File.pathSeparator));
        }
        JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
        ByteArrayOutputStream errors = new ByteArrayOutputStream();
        int status = javac.run(null, errors, errors,
                "-proc:none", "-classpath", classpath,
                "-d", classes.toString(), source.toString());
        assertThat(status).as(errors.toString(StandardCharsets.UTF_8)).isZero();
        Path index = classes.resolve("META-INF/sisu/javax.inject.Named");
        Files.createDirectories(index.getParent());
        Files.writeString(index, "network.ike.plugin.probe.ChildMavenProbe\n");
        return String.join(File.pathSeparator,
                classes.toString(), model.toString(), javaSupport.toString());
    }

    private static Path location(Class<?> type) throws URISyntaxException {
        return Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI());
    }
}
