package network.ike.plugin.probe;

import network.ike.plugin.ChildMaven;
import network.ike.plugin.ReleaseSupport;
import org.apache.maven.AbstractMavenLifecycleParticipant;
import org.apache.maven.MavenExecutionException;
import org.apache.maven.api.plugin.Log;
import org.apache.maven.execution.MavenSession;

import javax.inject.Named;
import javax.inject.Singleton;
import java.io.File;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * Stands in for an IKE goal that starts a Maven of its own, inside a
 * real Maven (IKE-Network/ike-issues#1469). Compiled by
 * {@code ChildMavenIntegrationTest} against the Maven that runs it and
 * loaded through {@code -Dmaven.ext.class.path}, so it needs no
 * artifact resolution.
 *
 * <p>Once the projects are read it does what the goals do: reads
 * {@link ChildMaven} from the Maven 4 session — the same
 * {@code org.apache.maven.api.Session} object a goal is given — builds
 * the child's command with it, writes that command to
 * {@code -Dike.probe.commandFile} one argument per line, and runs it
 * through {@link ReleaseSupport#exec} in {@code -Dike.probe.childDir}.
 * A failed child fails this Maven.
 */
@Named("ike-child-maven-probe")
@Singleton
public class ChildMavenProbe extends AbstractMavenLifecycleParticipant {

    @Override
    public void afterProjectsRead(MavenSession mavenSession)
            throws MavenExecutionException {
        String childDir = mavenSession.getUserProperties().getProperty("ike.probe.childDir");
        String commandFile = mavenSession.getUserProperties().getProperty("ike.probe.commandFile");
        if (childDir == null || commandFile == null) {
            return;
        }
        Log log = printingLog();
        ChildMaven child = ChildMaven.of(mavenSession.getSession(), log);
        String[] command = child.command(
                Path.of(System.getProperty("maven.home"), "bin", "mvn").toString(),
                "-B", "validate");
        try {
            Files.write(Path.of(commandFile), Arrays.asList(command));
            ReleaseSupport.exec(new File(childDir), log, command);
        } catch (Exception e) {
            throw new MavenExecutionException("child Maven failed: " + e.getMessage(),
                    new File(childDir, "pom.xml"));
        }
    }

    /** A {@link Log} that prints every message, prefixed with its level. */
    private static Log printingLog() {
        return (Log) Proxy.newProxyInstance(Log.class.getClassLoader(),
                new Class<?>[] {Log.class}, (proxy, method, args) -> {
                    if (method.getReturnType() == boolean.class) {
                        return true;
                    }
                    if (args != null && args.length > 0 && args[0] != null) {
                        System.out.println("[probe " + method.getName() + "] " + args[0]);
                    }
                    return null;
                });
    }
}
