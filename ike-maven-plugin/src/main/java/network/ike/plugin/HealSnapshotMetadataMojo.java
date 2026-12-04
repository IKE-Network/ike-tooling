/*
 * Copyright © 2026 IKE Network (support@ike.network)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package network.ike.plugin;

import network.ike.plugin.deploy.SnapshotMetadataHealer;
import network.ike.plugin.deploy.SnapshotMetadataHealer.Credentials;
import network.ike.plugin.deploy.SnapshotMetadataHealer.Result;
import org.apache.maven.api.Project;
import org.apache.maven.api.Session;
import org.apache.maven.api.di.Inject;
import org.apache.maven.api.model.DeploymentRepository;
import org.apache.maven.api.model.DistributionManagement;
import org.apache.maven.api.plugin.Log;
import org.apache.maven.api.plugin.Mojo;
import org.apache.maven.api.plugin.annotations.Parameter;
import org.apache.maven.api.settings.Server;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * {@code ike:heal-snapshot-metadata} — before a snapshot deploy, repairs the
 * version's {@code maven-metadata.xml} on the deploy target when a checksum
 * sidecar Maven reads no longer matches it (IKE-Network/ike-issues#1160).
 *
 * <p>Nexus can leave that pair inconsistent after its background metadata
 * rebuild (IKE-Network/ike-issues#1107), and every later deploy of the
 * version then fails checksum validation. {@code ike-parent} binds this goal
 * to {@code before:deploy}, so the repair happens ahead of
 * {@code maven-deploy-plugin} and a plain {@code install} never reaches the
 * network. The repair rewrites the stale sidecars to match the metadata;
 * it deletes the metadata only when the repository refuses that. Sidecars
 * Maven does not read ({@code .sha256} and {@code .sha512} by default) are
 * left alone. See {@link SnapshotMetadataHealer} for exactly what is read,
 * written and deleted, and why.
 *
 * <p>The goal never fails the build. A repository it cannot read or repair
 * is logged, and the deploy that follows reports the underlying problem.
 *
 * <p>A repair that succeeded is reported at INFO. Only what the goal could
 * not do is a warning: metadata it could neither rewrite the sidecars of nor
 * delete, and a repository it could not read.
 */
@org.apache.maven.api.plugin.annotations.Mojo(name = IkeGoal.NAME_HEAL_SNAPSHOT_METADATA)
public class HealSnapshotMetadataMojo implements Mojo {

    /** Maven logger, injected by the plugin runtime. */
    @Inject
    Log log;

    /** The Maven session, for settings (server credentials) and properties. */
    @Inject
    Session session;

    /** The project about to be deployed. */
    @Inject
    Project project;

    /** Skip the check entirely: plain Maven deploy behaviour. */
    @Parameter(property = "ike.metadata.heal.skip", defaultValue = "false")
    boolean skip;

    /** Timeout, in seconds, for each request to the repository. */
    @Parameter(property = "ike.metadata.heal.timeoutSeconds", defaultValue = "20")
    int timeoutSeconds;

    /**
     * The checksum sidecars this build's Maven reads beside downloaded
     * metadata, as comma-separated file suffixes. Only a mismatch in one of
     * these is repaired. The default is the resolver's default checksum
     * algorithms; a build that sets other algorithms
     * ({@code aether.checksums.algorithms}) names the same ones here.
     */
    @Parameter(property = "ike.metadata.heal.checksums", defaultValue = "sha1,md5")
    String checksums;

    /** Creates this goal instance. */
    public HealSnapshotMetadataMojo() {}

    @Override
    public void execute() {
        if (skip) {
            log.info("Snapshot metadata check skipped (ike.metadata.heal.skip)");
            return;
        }
        String version = project.getVersion();
        if (!version.endsWith("-SNAPSHOT")) {
            log.debug("Snapshot metadata check: " + version + " is a release; nothing to do");
            return;
        }
        if (Boolean.parseBoolean(property("maven.deploy.skip"))) {
            log.debug("Snapshot metadata check: maven.deploy.skip is set; nothing to do");
            return;
        }
        Optional<Target> target = snapshotTarget();
        if (target.isEmpty()) {
            log.debug("Snapshot metadata check: no snapshot deploy repository; nothing to do");
            return;
        }
        Target repository = target.get();
        SnapshotMetadataHealer healer = new SnapshotMetadataHealer(
                HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(timeoutSeconds))
                        .followRedirects(HttpClient.Redirect.NORMAL)
                        .build(),
                Duration.ofSeconds(timeoutSeconds),
                checksums == null ? SnapshotMetadataHealer.READ_BY_MAVEN : List.of(checksums.split(",")));
        Result result = healer.heal(URI.create(repository.url()), credentials(repository.id()),
                project.getGroupId(), project.getArtifactId(), version);
        report(log, project.getArtifactId() + ":" + version + " on " + repository.id(), result);
    }

    /**
     * Logs what the healer found and did for one artifact.
     *
     * <p>A repair that succeeded is logged at INFO, whether the sidecars
     * were rewritten or, failing that, the metadata was deleted for the
     * deploy to write fresh. Nothing is left for a reader to do. The lines
     * name an artifact, digests and paths, so as warnings each one was a
     * kind of its own to a build gated on new kinds of console warning, and
     * such a build failed for having repaired itself
     * (IKE-Network/ike-issues#1209).
     *
     * <p>Sidecars Maven does not read that disagree are logged at DEBUG:
     * they stop nothing and nothing is done about them.
     *
     * <p>What could not be done stays a warning: metadata whose sidecars
     * could not be rewritten and that could not be deleted either, and a
     * repository that could not be read.
     *
     * @param log    the log to write to
     * @param where  the artifact and repository, as
     *               {@code <artifact>:<version> on <repository id>}
     * @param result what the healer found and did
     */
    static void report(Log log, String where, Result result) {
        switch (result.outcome()) {
            case CHECKSUMS_REWRITTEN -> {
                log.info("Snapshot metadata for " + where + " did not match the checksum files"
                        + " Maven reads (" + result.detail() + "); rewrote them to match"
                        + " (IKE-Network/ike-issues#1107):");
                result.rewritten().forEach(path -> log.info("  rewrote " + path));
            }
            case DELETED -> {
                log.info("Snapshot metadata for " + where + " did not match the checksum files"
                        + " Maven reads, and they could not be rewritten (" + result.detail()
                        + "); deleted so this deploy rewrites it (IKE-Network/ike-issues#1107):");
                result.deleted().forEach(path -> log.info("  deleted " + path));
            }
            case DELETE_FAILED -> {
                log.warn("Snapshot metadata for " + where + " does not match the checksum files"
                        + " Maven reads, and could be neither repaired nor deleted: " + result.detail());
                log.warn("  The deploy will likely fail with 'Checksum validation failed'."
                        + " Delete the version's maven-metadata.xml and its checksum files"
                        + " on the repository by hand (IKE-Network/ike-issues#1107).");
                result.deleted().forEach(path -> log.warn("  deleted " + path));
            }
            case UNREACHABLE -> log.warn("Snapshot metadata check for " + where
                    + " could not read the repository: " + result.detail());
            case CONSISTENT, STALE_UNREAD, ABSENT, NOT_A_SNAPSHOT -> log.debug("Snapshot metadata for "
                    + where + ": " + result.detail());
        }
    }

    /** The snapshot deploy target: an {@code alt*DeploymentRepository} override, else the POM's. */
    private Optional<Target> snapshotTarget() {
        for (String override : new String[]{"altSnapshotDeploymentRepository", "altDeploymentRepository"}) {
            String value = property(override);
            if (value != null && !value.isBlank()) {
                return Target.parse(value);
            }
        }
        DistributionManagement distribution = project.getModel().getDistributionManagement();
        if (distribution == null) {
            return Optional.empty();
        }
        DeploymentRepository repository = distribution.getSnapshotRepository() != null
                ? distribution.getSnapshotRepository()
                : distribution.getRepository();
        if (repository == null || repository.getUrl() == null || repository.getId() == null) {
            return Optional.empty();
        }
        return Optional.of(new Target(repository.getId(), repository.getUrl()));
    }

    /** The server credentials Maven's settings hold for {@code id}, when usable. */
    private Optional<Credentials> credentials(String id) {
        for (Server server : session.getSettings().getServers()) {
            if (!id.equals(server.getId())) {
                continue;
            }
            String username = server.getUsername();
            String password = server.getPassword();
            if (username == null || password == null) {
                return Optional.empty();
            }
            if (password.startsWith("{") && password.endsWith("}")) {
                log.debug("Snapshot metadata check: the password for " + id
                        + " is encrypted; reading without credentials");
                return Optional.empty();
            }
            return Optional.of(new Credentials(username, password));
        }
        return Optional.empty();
    }

    /** A user, system or project property; the first defined wins. */
    private String property(String name) {
        String value = session.getUserProperties().get(name);
        if (value == null) {
            value = session.getSystemProperties().get(name);
        }
        if (value == null) {
            value = project.getModel().getProperties().get(name);
        }
        return value;
    }

    /**
     * A deploy target: a server id and a repository URL.
     *
     * @param id  the server id, which keys the credentials in settings
     * @param url the repository URL
     */
    record Target(String id, String url) {

        /**
         * Parses Maven's {@code id::url} (or legacy {@code id::layout::url})
         * deployment-repository override.
         */
        static Optional<Target> parse(String value) {
            String[] parts = value.split("::");
            if (parts.length == 2) {
                return Optional.of(new Target(parts[0], parts[1]));
            }
            if (parts.length == 3) {
                return Optional.of(new Target(parts[0], parts[2]));
            }
            return Optional.empty();
        }
    }
}
