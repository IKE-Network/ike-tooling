package network.ike.plugin.release;

import network.ike.plugin.ChildMaven;
import org.apache.maven.api.plugin.Log;

import java.io.File;

/**
 * Per-invocation context carried through the release pipeline.
 *
 * <p>Bundles the resolved git root, Maven wrapper path, logger, and
 * the {@link ReleaseRequest} (user-supplied inputs). Threaded through
 * every release helper as a single parameter instead of positional
 * {@code gitRoot}/{@code mvnw} arguments, so that downstream phase
 * objects (FinalizePhase, NexusPhase, CentralPhase, ...) can be
 * extracted with stable method signatures.
 *
 * <p>Two-stage construction: the context is built early in
 * {@code runGoal()} with {@code mvnw} as {@code null} so that
 * {@code ReleasePrep} (which doesn't need {@code mvnw}) can run
 * against it. After {@code mvnw} is resolved, the mojo refines the
 * context via {@link #withMvnw(File)} before any phase that does
 * need the Maven wrapper runs (logAudit, LocalPhase, NexusPhase,
 * CentralPhase, ...). Phases that don't need {@code mvnw} must not
 * dereference it; those that do are guaranteed to run only after
 * refinement.
 *
 * <p>Every Maven the release starts runs on the caller's settings
 * and local repository: build its command with {@link #mvn(String...)},
 * which puts {@code childMaven}'s arguments between the wrapper and
 * the goals (IKE-Network/ike-issues#1469).
 *
 * <p>Carved out of {@code ReleaseDraftMojo} during the Phase 4 P2
 * prep commit (IKE-Network/ike-issues#489). Mutable per-invocation
 * state (deploy attempt counts, async-spawn paths, etc.) lives on
 * the {@code NexusOutcome} / {@code CentralOutcome} records on the
 * mojo for now; a dedicated {@code ReleaseRunState} holder is
 * introduced when the orchestrator lands.
 *
 * @param gitRoot the resolved git root for the project under release
 * @param mvnw    the resolved {@code mvnw} wrapper script; {@code null}
 *                until refined post-ReleasePrep via {@link #withMvnw(File)}
 * @param log     the Maven plugin logger
 * @param request the user-supplied release inputs
 * @param childMaven the caller's settings and local repository, for
 *                every Maven the release starts
 *                ({@link ChildMaven#NONE} when the caller set none)
 */
public record ReleaseContext(File gitRoot, File mvnw, Log log, ReleaseRequest request,
                             ChildMaven childMaven) {

    /**
     * Normalizes a {@code null} {@code childMaven} to
     * {@link ChildMaven#NONE}.
     */
    public ReleaseContext {
        childMaven = childMaven != null ? childMaven : ChildMaven.NONE;
    }

    /**
     * Returns a copy of this context with {@code mvnw} replaced.
     *
     * <p>Used to refine the early-built ({@code mvnw == null}) context
     * once the wrapper is resolved.
     *
     * @param mvnw the resolved Maven wrapper script
     * @return a new {@code ReleaseContext} with the same {@code gitRoot},
     *         {@code log}, and {@code request}, and the given {@code mvnw}
     */
    public ReleaseContext withMvnw(File mvnw) {
        return new ReleaseContext(gitRoot, mvnw, log, request, childMaven);
    }

    /**
     * The command line of a Maven the release starts at
     * {@code gitRoot}: the wrapper, the caller's settings and local
     * repository ({@link ChildMaven#arguments()}), then
     * {@code goals}.
     *
     * <p>Only after {@link #withMvnw(File)} has refined the context.
     *
     * @param goals the child's goals and options
     * @return the command, ready for {@code ReleaseSupport.exec}
     */
    public String[] mvn(String... goals) {
        return childMaven.command(mvnw, goals);
    }
}
