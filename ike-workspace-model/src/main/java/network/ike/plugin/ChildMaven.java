package network.ike.plugin;

import org.apache.maven.api.Session;
import org.apache.maven.api.plugin.Log;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * The caller's settings and local repository, as a Maven that an IKE
 * goal starts must be given them (IKE-Network/ike-issues#1469).
 *
 * <p>A Maven an IKE goal starts — {@code mvnw site site:stage} under
 * {@code ike:site-publish}, a member's {@code ike:release-publish}
 * under {@code ws:release-publish}, and the rest — is a new process.
 * It does not inherit the caller's command line, so without this it
 * reads the settings of whichever user runs it, not the {@code -s} the
 * caller was given, and resolves into that user's
 * {@code ~/.m2/repository}, not the caller's
 * {@code -Dmaven.repo.local}. When the two differ, the halves of one
 * goal resolve from different repositories.
 *
 * <p>A child gets the caller's values <em>that the caller set</em>,
 * and nothing else:
 * <ul>
 *   <li>the user settings file, when it is not the user's own
 *       {@code ~/.m2/settings.xml} ({@code -s} or
 *       {@code -Dmaven.user.settings}), passed as {@code -s};</li>
 *   <li>the installation settings file, when it is not the running
 *       Maven's own {@code conf/settings.xml} ({@code -is}), passed as
 *       {@code -Dmaven.installation.settings};</li>
 *   <li>the project settings file, when it is not the project's own
 *       {@code .mvn/settings.xml} ({@code -ps}), passed as
 *       {@code -Dmaven.project.settings};</li>
 *   <li>the local repository, when the caller named one
 *       ({@code -Dmaven.repo.local}), passed as
 *       {@code -Dmaven.repo.local}.</li>
 * </ul>
 * The caller's other {@code -D} values and its profiles are not
 * passed: each call site names the ones its child needs, as a release
 * names {@code -P release,signArtifacts}. A caller that set none of
 * the four starts its children exactly as before.
 *
 * <p>Each value travels as its own command-line argument, so a path
 * with a space is passed whole. Every level reads its own session, so
 * a child that starts a Maven of its own passes the values on.
 *
 * <p><b>How the settings files are read.</b> Maven 4's API gives a
 * plugin the local repository ({@link Session#getLocalRepository()})
 * but not the settings files: under {@code -s} the
 * {@code maven.user.settings} property still names
 * {@code ~/.m2/settings.xml}. Maven keeps the files on its execution
 * request, which a Maven 4 plugin cannot name — its class is not
 * visible in a Maven 4 plugin's realm. {@link #of(Session, Log)}
 * therefore reads them by reflection on the session object
 * ({@code getMavenSession().getRequest().getUserSettingsFile()} and
 * its siblings). If that ever fails, it warns and falls back to the
 * {@code maven.*.settings} user properties alone.
 *
 * @param userSettings         the caller's user settings file, or
 *                             {@code null} when it is the default
 * @param installationSettings the caller's installation settings
 *                             file, or {@code null} when it is the
 *                             default
 * @param projectSettings      the caller's project settings file, or
 *                             {@code null} when it is the default
 * @param localRepository      the caller's local repository, or
 *                             {@code null} when the caller named none
 */
public record ChildMaven(Path userSettings, Path installationSettings,
                         Path projectSettings, Path localRepository) {

    /** A child given nothing of its caller's: started as before #1469. */
    public static final ChildMaven NONE = new ChildMaven(null, null, null, null);

    /** Maven's property for the user settings file. */
    static final String USER_SETTINGS = "maven.user.settings";

    /** Maven's property for the installation settings file. */
    static final String INSTALLATION_SETTINGS = "maven.installation.settings";

    /** Maven's property for the project settings file. */
    static final String PROJECT_SETTINGS = "maven.project.settings";

    /** Maven's property for the local repository. */
    static final String REPO_LOCAL = "maven.repo.local";

    /**
     * The values a Maven started by the goal running in {@code session}
     * must be given.
     *
     * <p>Never throws: with no session (a unit test) the result is
     * {@link #NONE}; when the settings files cannot be read from the
     * session it warns on {@code log} and keeps what the user
     * properties say.
     *
     * @param session the running goal's session; may be {@code null}
     * @param log     where a failure to read the settings files is
     *                reported; may be {@code null}
     * @return the caller's values a child gets
     */
    public static ChildMaven of(Session session, Log log) {
        if (session == null) {
            return NONE;
        }
        Map<String, String> user = safe(session::getUserProperties);
        Map<String, String> system = safe(session::getSystemProperties);
        Path top = topDirectory(session);

        Path userFile = userProperty(user, USER_SETTINGS, top);
        Path installationFile = userProperty(user, INSTALLATION_SETTINGS, top);
        Path projectFile = userProperty(user, PROJECT_SETTINGS, top);
        try {
            Object request = executionRequest(session);
            if (userFile == null) {
                userFile = requestFile(request, "getUserSettingsFile");
            }
            if (installationFile == null) {
                installationFile = requestFile(request, "getInstallationSettingsFile");
            }
            if (projectFile == null) {
                projectFile = requestFile(request, "getProjectSettingsFile");
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            if (log != null) {
                log.warn("Cannot read this Maven's settings file names ("
                        + e + "): a Maven this goal starts gets the -s"
                        + " and -is given here only if they were given"
                        + " as -D" + USER_SETTINGS + " / -D"
                        + INSTALLATION_SETTINGS
                        + " (IKE-Network/ike-issues#1469)");
            }
        }

        String home = system.getOrDefault("user.home",
                System.getProperty("user.home", ""));
        String mavenHome = system.getOrDefault("maven.home",
                System.getProperty("maven.home", ""));
        ChildMaven child = new ChildMaven(
                unlessDefault(userFile,
                        home.isEmpty() ? null : Path.of(home, ".m2", "settings.xml")),
                unlessDefault(installationFile,
                        mavenHome.isEmpty() ? null : Path.of(mavenHome, "conf", "settings.xml")),
                unlessDefault(projectFile, projectDefault(session)),
                localRepository(session, user));
        if (log != null && !child.isEmpty()) {
            log.debug("A Maven this goal starts gets: "
                    + String.join(" ", child.arguments()));
        }
        return child;
    }

    /**
     * Whether a child gets nothing of its caller's.
     *
     * @return {@code true} when every value is the default
     */
    public boolean isEmpty() {
        return userSettings == null && installationSettings == null
                && projectSettings == null && localRepository == null;
    }

    /**
     * The arguments that give a child its caller's values, in the order
     * user settings, installation settings, project settings, local
     * repository. Empty for {@link #NONE}.
     *
     * @return the arguments, each one whole (a path with a space is one
     *         argument)
     */
    public List<String> arguments() {
        List<String> arguments = new ArrayList<>();
        if (userSettings != null) {
            arguments.add("-s");
            arguments.add(userSettings.toString());
        }
        if (installationSettings != null) {
            arguments.add("-D" + INSTALLATION_SETTINGS + "=" + installationSettings);
        }
        if (projectSettings != null) {
            arguments.add("-D" + PROJECT_SETTINGS + "=" + projectSettings);
        }
        if (localRepository != null) {
            arguments.add("-D" + REPO_LOCAL + "=" + localRepository);
        }
        return List.copyOf(arguments);
    }

    /**
     * A child's whole command line: the executable, then the caller's
     * values ({@link #arguments()}), then the child's own goals and
     * options.
     *
     * @param executable the Maven to start — normally the project's
     *                   {@code mvnw}
     * @param goals      the child's goals and options
     * @return the command, ready for {@link ReleaseSupport#exec}
     */
    public String[] command(String executable, String... goals) {
        return command(executable, Arrays.asList(goals)).toArray(new String[0]);
    }

    /**
     * A child's whole command line, as {@link #command(String, String...)}.
     *
     * @param executable the Maven to start
     * @param goals      the child's goals and options
     * @return the command
     */
    public String[] command(File executable, String... goals) {
        return command(executable.getAbsolutePath(), goals);
    }

    /**
     * A child's whole command line, as {@link #command(String, String...)}.
     *
     * @param executable the Maven to start
     * @param goals      the child's goals and options
     * @return the command, a new modifiable list
     */
    public List<String> command(String executable, List<String> goals) {
        List<String> command = new ArrayList<>();
        command.add(executable);
        command.addAll(arguments());
        command.addAll(goals);
        return command;
    }

    // ── Reading the session ──────────────────────────────────────────

    /**
     * Maven's execution request behind a Maven 4 session — where the
     * settings file names live. Reflection, since a Maven 4 plugin
     * cannot name the request's class.
     */
    private static Object executionRequest(Session session)
            throws ReflectiveOperationException {
        Object mavenSession = invoke(session, "getMavenSession");
        if (mavenSession == null) {
            throw new IllegalStateException("the session has no Maven session");
        }
        Object request = invoke(mavenSession, "getRequest");
        if (request == null) {
            throw new IllegalStateException("the Maven session has no request");
        }
        return request;
    }

    private static Path requestFile(Object request, String getter)
            throws ReflectiveOperationException {
        return invoke(request, getter) instanceof File file ? file.toPath() : null;
    }

    private static Object invoke(Object target, String name)
            throws ReflectiveOperationException {
        Method method = target.getClass().getMethod(name);
        method.trySetAccessible();
        return method.invoke(target);
    }

    private static Path userProperty(Map<String, String> user, String key, Path top) {
        String value = user.get(key);
        if (value == null || value.isBlank()) {
            return null;
        }
        Path path = Path.of(value);
        return top != null ? top.resolve(path) : path;
    }

    private static Path localRepository(Session session, Map<String, String> user) {
        if (user.get(REPO_LOCAL) == null) {
            return null;
        }
        try {
            return session.getLocalRepository().getPath().toAbsolutePath().normalize();
        } catch (RuntimeException e) {
            Path top = topDirectory(session);
            return userProperty(user, REPO_LOCAL, top);
        }
    }

    private static Path projectDefault(Session session) {
        try {
            return session.getRootDirectory().resolve(".mvn").resolve("settings.xml");
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static Path topDirectory(Session session) {
        try {
            return session.getTopDirectory();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * {@code file}, unless it is what a child would read anyway: the
     * default, or a project settings path Maven left uninterpolated
     * (no root directory).
     */
    static Path unlessDefault(Path file, Path defaultFile) {
        if (file == null || file.toString().contains("${")) {
            return null;
        }
        Path absolute = file.toAbsolutePath().normalize();
        if (defaultFile == null) {
            return absolute;
        }
        Path defaultAbsolute = defaultFile.toAbsolutePath().normalize();
        if (absolute.equals(defaultAbsolute)) {
            return null;
        }
        try {
            if (Files.exists(absolute) && Files.exists(defaultAbsolute)
                    && Files.isSameFile(absolute, defaultAbsolute)) {
                return null;
            }
        } catch (IOException e) {
            // Cannot tell: pass it — naming the same file twice is harmless.
        }
        return absolute;
    }

    private static Map<String, String> safe(Supplier<Map<String, String>> source) {
        try {
            Map<String, String> map = source.get();
            return map != null ? map : Map.of();
        } catch (RuntimeException e) {
            return Map.of();
        }
    }
}
