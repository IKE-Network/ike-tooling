package network.ike.plugin;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The command line {@link ChildMaven} builds for a Maven an IKE goal
 * starts (IKE-Network/ike-issues#1469). What a real child Maven does
 * with it is proven in {@link ChildMavenIntegrationTest}.
 */
class ChildMavenTest {

    @Test
    void none_startsTheChildExactlyAsBefore() {
        assertThat(ChildMaven.NONE.isEmpty()).isTrue();
        assertThat(ChildMaven.NONE.arguments()).isEmpty();
        assertThat(ChildMaven.NONE.command("/work/app/mvnw", "site", "site:stage", "-B"))
                .containsExactly("/work/app/mvnw", "site", "site:stage", "-B");
    }

    @Test
    void of_withoutASession_isNone() {
        assertThat(ChildMaven.of(null, null)).isEqualTo(ChildMaven.NONE);
    }

    @Test
    void arguments_comeInOneOrder_eachInTheFormEveryMaven4Reads() {
        ChildMaven child = new ChildMaven(
                Path.of("/ci/settings.xml"),
                Path.of("/ci/install.xml"),
                Path.of("/ci/project.xml"),
                Path.of("/ci/repository"));

        assertThat(child.isEmpty()).isFalse();
        assertThat(child.arguments()).containsExactly(
                "-s", "/ci/settings.xml",
                "-Dmaven.installation.settings=/ci/install.xml",
                "-Dmaven.project.settings=/ci/project.xml",
                "-Dmaven.repo.local=/ci/repository");
    }

    @Test
    void command_putsTheCallersValuesBetweenTheExecutableAndTheGoals() {
        ChildMaven child = new ChildMaven(Path.of("/ci/settings.xml"),
                null, null, Path.of("/ci/repository"));

        assertThat(child.command(new File("/work/app/mvnw"),
                "clean", "deploy", "-P", "release,signArtifacts"))
                .containsExactly("/work/app/mvnw",
                        "-s", "/ci/settings.xml",
                        "-Dmaven.repo.local=/ci/repository",
                        "clean", "deploy", "-P", "release,signArtifacts");
    }

    @Test
    void command_keepsAPathWithASpaceAsOneArgument() {
        ChildMaven child = new ChildMaven(
                Path.of("/build temp/ci-settings.xml"), null, null,
                Path.of("/build temp/repository"));

        assertThat(child.command("/work/mvnw", List.of("validate")))
                .containsExactly("/work/mvnw",
                        "-s", "/build temp/ci-settings.xml",
                        "-Dmaven.repo.local=/build temp/repository",
                        "validate");
    }

    @Test
    void command_isAFreshListEachTime() {
        ChildMaven child = new ChildMaven(Path.of("/ci/settings.xml"), null, null, null);
        List<String> first = child.command("/work/mvnw", List.of("validate"));
        first.add("-X");

        assertThat(child.command("/work/mvnw", List.of("validate")))
                .containsExactly("/work/mvnw", "-s", "/ci/settings.xml", "validate");
    }

    @Test
    void unlessDefault_dropsWhatTheChildWouldReadAnyway(@TempDir Path tmp)
            throws Exception {
        Path home = tmp.resolve("home/.m2/settings.xml");
        Files.createDirectories(home.getParent());
        Files.writeString(home, "<settings/>");
        Path ci = tmp.resolve("ci-settings.xml");
        Files.writeString(ci, "<settings/>");
        Path link = tmp.resolve("linked-settings.xml");
        Files.createSymbolicLink(link, home);

        assertThat(ChildMaven.unlessDefault(home, home)).isNull();
        assertThat(ChildMaven.unlessDefault(
                tmp.resolve("home/.m2/../.m2/settings.xml"), home)).isNull();
        assertThat(ChildMaven.unlessDefault(link, home))
                .as("another name for the default file").isNull();
        assertThat(ChildMaven.unlessDefault(ci, home)).isEqualTo(ci);
        assertThat(ChildMaven.unlessDefault(null, home)).isNull();
    }

    @Test
    void unlessDefault_dropsAProjectSettingsPathMavenLeftUninterpolated() {
        // Run outside any project, Maven reports the project settings
        // file as "<cwd>/${session.rootDirectory}/.mvn/settings.xml".
        assertThat(ChildMaven.unlessDefault(
                Path.of("/work/${session.rootDirectory}/.mvn/settings.xml"), null))
                .isNull();
    }

    @Test
    void unlessDefault_keepsAFileWhenThereIsNoDefaultToCompare() {
        assertThat(ChildMaven.unlessDefault(Path.of("/ci/project.xml"), null))
                .isEqualTo(Path.of("/ci/project.xml"));
    }
}
