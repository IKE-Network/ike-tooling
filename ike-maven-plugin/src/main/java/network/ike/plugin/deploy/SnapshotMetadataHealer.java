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
package network.ike.plugin.deploy;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Repairs a snapshot version's {@code maven-metadata.xml} whose checksum
 * sidecars no longer match it, so the next deploy can proceed
 * (IKE-Network/ike-issues#1160).
 *
 * <p>Nexus rebuilds metadata in the background after a deploy and can
 * rewrite a version's {@code maven-metadata.xml} without writing a matching
 * {@code .sha1} (IKE-Network/ike-issues#1107). The next deploy of that
 * version downloads the pair, fails checksum validation under Maven 4's
 * default checksum policy, and stops; nothing on the client side repairs it.
 *
 * <p><strong>What counts as broken.</strong> Maven reads only some of the
 * sidecars: {@code .sha1}, and {@code .md5} when there is no {@code .sha1}
 * (the resolver's default checksum algorithms). Nexus also writes
 * {@code .sha256} and {@code .sha512} when it rewrites metadata, and Maven
 * neither reads nor replaces those. After a deploy that Nexus does not
 * rewrite they are stale, they stay stale, and they stop nothing. The healer
 * therefore acts only when a sidecar <em>Maven reads</em> disagrees with the
 * XML. Sidecars Maven does not read are reported as
 * {@link Outcome#STALE_UNREAD} and left as they are: the deploy that follows
 * would make them stale again whatever was done to them.
 *
 * <p><strong>How it repairs.</strong> It rewrites each disagreeing sidecar
 * Maven reads with the digest of the XML the repository serves, then reads
 * the pair again to see that it holds. The XML is whatever Nexus last wrote
 * and is valid; only the checksum beside it is out of date. Nothing is
 * deleted, so the version is never without metadata, and the repository does
 * far less work than for a delete: on 2026-12-03 a build that deleted the
 * metadata of 61 artifacts while it deployed in parallel left Nexus without
 * database connections for half a minute at a time.
 *
 * <p>Deleting the metadata and its sidecars, so the deploy writes them
 * fresh, is kept as the fallback for a repository that refuses the rewrite
 * or keeps changing the metadata underneath it.
 *
 * <p>The healer touches only {@code <group>/<artifact>/<version>/maven-metadata.xml}
 * and its {@code .sha1}, {@code .md5}, {@code .sha256} and {@code .sha512}
 * sidecars, only for a {@code -SNAPSHOT} version. Artifacts and release
 * versions are never touched. A repository that cannot be read is reported
 * and left to the deploy, which reports the underlying problem itself.
 */
public final class SnapshotMetadataHealer {

    /** The metadata file this healer checks. */
    static final String METADATA = "maven-metadata.xml";

    /**
     * The sidecars Maven reads beside downloaded metadata unless a build
     * configures other checksum algorithms, as file suffixes without the dot.
     */
    public static final List<String> READ_BY_MAVEN = List.of("sha1", "md5");

    /** How many times the sidecars are rewritten before falling back to a delete. */
    private static final int REWRITES = 2;

    /** What the healer found and did for one version. */
    public enum Outcome {
        /** The version is not a snapshot; nothing was read. */
        NOT_A_SNAPSHOT,
        /** No metadata yet: the version was never deployed, or it was cleaned up. */
        ABSENT,
        /** The metadata matches every checksum sidecar present, or none is present. */
        CONSISTENT,
        /** Only sidecars Maven does not read disagree; nothing was changed. */
        STALE_UNREAD,
        /** A sidecar Maven reads disagreed; those sidecars were rewritten to match the metadata. */
        CHECKSUMS_REWRITTEN,
        /** The sidecars could not be rewritten; the metadata and its sidecars were deleted. */
        DELETED,
        /** The sidecars could not be rewritten, and the metadata could not be deleted. */
        DELETE_FAILED,
        /** The repository could not be read; the deploy reports why. */
        UNREACHABLE
    }

    /**
     * The result for one version.
     *
     * @param outcome   what was found and done
     * @param detail    a one-line explanation for the build log
     * @param rewritten the repository-relative paths of the sidecars rewritten, in order
     * @param deleted   the repository-relative paths deleted, in order
     */
    public record Result(Outcome outcome, String detail, List<String> rewritten, List<String> deleted) {

        /**
         * Creates a result, copying {@code rewritten} and {@code deleted}.
         *
         * @param outcome   what was found and done
         * @param detail    a one-line explanation for the build log
         * @param rewritten the repository-relative paths of the sidecars rewritten
         * @param deleted   the repository-relative paths deleted
         */
        public Result {
            rewritten = List.copyOf(rewritten);
            deleted = List.copyOf(deleted);
        }

        private static Result of(Outcome outcome, String detail) {
            return new Result(outcome, detail, List.of(), List.of());
        }
    }

    /**
     * Credentials for the repository, as Maven's settings give them for the
     * deploy target's server id.
     *
     * @param username the user name
     * @param password the password
     */
    public record Credentials(String username, String password) {

        /** @return the value of an HTTP {@code Authorization} header for Basic auth */
        String header() {
            String pair = username + ":" + password;
            return "Basic " + Base64.getEncoder().encodeToString(pair.getBytes(StandardCharsets.UTF_8));
        }
    }

    private final HttpClient client;
    private final Duration timeout;
    private final Set<Checksum> readByMaven;

    /**
     * Creates a healer for a Maven that reads the default sidecars,
     * {@link #READ_BY_MAVEN}.
     *
     * @param client  the HTTP client to reach the repository with
     * @param timeout the timeout for each request
     */
    public SnapshotMetadataHealer(HttpClient client, Duration timeout) {
        this(client, timeout, READ_BY_MAVEN);
    }

    /**
     * Creates a healer.
     *
     * @param client      the HTTP client to reach the repository with
     * @param timeout     the timeout for each request
     * @param readByMaven the sidecars the build's Maven reads, as file suffixes
     *                    without the dot ({@code sha1}, {@code md5},
     *                    {@code sha256}, {@code sha512}); names that are none
     *                    of these are ignored, and when none is left the
     *                    default {@link #READ_BY_MAVEN} applies
     */
    public SnapshotMetadataHealer(HttpClient client, Duration timeout, Collection<String> readByMaven) {
        this.client = client;
        this.timeout = timeout;
        Set<Checksum> named = Checksum.named(readByMaven);
        this.readByMaven = named.isEmpty() ? Checksum.named(READ_BY_MAVEN) : named;
    }

    /**
     * Checks one version's metadata and repairs it when a checksum sidecar
     * Maven reads disagrees with it.
     *
     * @param repository  the deploy repository's base URL
     * @param credentials the repository credentials, or empty to send none
     * @param groupId     the artifact's group id
     * @param artifactId  the artifact id
     * @param version     the version being deployed
     * @return what was found and done
     */
    public Result heal(URI repository, Optional<Credentials> credentials,
                       String groupId, String artifactId, String version) {
        if (!version.endsWith("-SNAPSHOT")) {
            return Result.of(Outcome.NOT_A_SNAPSHOT, version + " is not a snapshot");
        }
        String directory = groupId.replace('.', '/') + "/" + artifactId + "/" + version + "/";
        String metadataPath = directory + METADATA;
        List<String> rewritten = new ArrayList<>();
        try {
            String mismatch = null;
            String obstacle;
            for (int rewrites = 0; ; rewrites++) {
                Reading reading = read(repository, credentials, metadataPath);
                if (reading.stopped() != null) {
                    Result stopped = reading.stopped();
                    return new Result(stopped.outcome(), stopped.detail(), rewritten, List.of());
                }
                List<Stale> blocking = reading.stale().stream()
                        .filter(stale -> readByMaven.contains(stale.checksum()))
                        .toList();
                if (blocking.isEmpty()) {
                    if (mismatch != null) {
                        return new Result(Outcome.CHECKSUMS_REWRITTEN, mismatch, rewritten, List.of());
                    }
                    if (reading.stale().isEmpty()) {
                        return Result.of(Outcome.CONSISTENT, metadataPath + " matches its checksums");
                    }
                    return Result.of(Outcome.STALE_UNREAD, "only checksum files Maven does not read disagree ("
                            + describe(reading.stale()) + "); left as they are");
                }
                if (mismatch == null) {
                    mismatch = describe(blocking);
                }
                if (rewrites == REWRITES) {
                    obstacle = "the checksum files disagreed again after " + REWRITES
                            + " rewrites, so something else is writing the metadata";
                    break;
                }
                obstacle = rewrite(repository, credentials, metadataPath, blocking, rewritten);
                if (obstacle != null) {
                    break;
                }
            }
            return delete(repository, credentials, metadataPath, mismatch + "; " + obstacle, rewritten);
        } catch (IOException e) {
            return new Result(Outcome.UNREACHABLE,
                    "could not read " + metadataPath + ": " + e.getMessage(), rewritten, List.of());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Result(Outcome.UNREACHABLE,
                    "interrupted reading " + metadataPath, rewritten, List.of());
        }
    }

    /**
     * One reading of the metadata and its sidecars.
     *
     * @param stopped the result to return at once, when the metadata is absent
     *                or the repository could not be read; otherwise null
     * @param stale   the sidecars present that disagree with the metadata
     */
    private record Reading(Result stopped, List<Stale> stale) {}

    /**
     * A sidecar that disagrees with the metadata.
     *
     * @param checksum which sidecar
     * @param stored   the digest the sidecar holds
     * @param actual   the digest of the metadata the repository serves
     */
    private record Stale(Checksum checksum, String stored, String actual) {}

    private Reading read(URI repository, Optional<Credentials> credentials, String metadataPath)
            throws IOException, InterruptedException {
        HttpResponse<byte[]> metadata = send(repository, metadataPath, "GET", credentials);
        if (metadata.statusCode() == 404) {
            return new Reading(Result.of(Outcome.ABSENT, metadataPath + " does not exist yet"), List.of());
        }
        if (metadata.statusCode() != 200) {
            return new Reading(Result.of(Outcome.UNREACHABLE,
                    "GET " + metadataPath + " answered " + metadata.statusCode()), List.of());
        }
        List<Stale> stale = new ArrayList<>();
        for (Checksum checksum : Checksum.values()) {
            HttpResponse<byte[]> sidecar =
                    send(repository, metadataPath + checksum.suffix, "GET", credentials);
            if (sidecar.statusCode() == 404) {
                continue;
            }
            if (sidecar.statusCode() != 200) {
                return new Reading(Result.of(Outcome.UNREACHABLE, "GET " + metadataPath + checksum.suffix
                        + " answered " + sidecar.statusCode()), List.of());
            }
            String stored = storedDigest(sidecar.body());
            String actual = checksum.of(metadata.body());
            if (!actual.equals(stored)) {
                stale.add(new Stale(checksum, stored, actual));
            }
        }
        return new Reading(null, stale);
    }

    /**
     * Writes each stale sidecar with the digest of the metadata.
     *
     * @return null when every sidecar was written; otherwise what the
     *         repository answered to the write it refused
     */
    private String rewrite(URI repository, Optional<Credentials> credentials, String metadataPath,
                           List<Stale> stale, List<String> rewritten) throws IOException, InterruptedException {
        for (Stale sidecar : stale) {
            String target = metadataPath + sidecar.checksum().suffix;
            HttpRequest.Builder request = HttpRequest.newBuilder(resolve(repository, target))
                    .timeout(timeout)
                    .header("Content-Type", "text/plain")
                    .PUT(HttpRequest.BodyPublishers.ofString(sidecar.actual(), StandardCharsets.US_ASCII));
            credentials.ifPresent(c -> request.header("Authorization", c.header()));
            int status = client.send(request.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
            if (status != 200 && status != 201 && status != 204) {
                return "PUT " + target + " answered " + status;
            }
            if (!rewritten.contains(target)) {
                rewritten.add(target);
            }
        }
        return null;
    }

    private Result delete(URI repository, Optional<Credentials> credentials, String metadataPath,
                          String why, List<String> rewritten) throws IOException, InterruptedException {
        List<String> deleted = new ArrayList<>();
        List<String> targets = new ArrayList<>();
        targets.add(metadataPath);
        for (Checksum checksum : Checksum.values()) {
            targets.add(metadataPath + checksum.suffix);
        }
        for (String target : targets) {
            int status = send(repository, target, "DELETE", credentials).statusCode();
            if (status == 200 || status == 202 || status == 204) {
                deleted.add(target);
            } else if (status != 404) {
                return new Result(Outcome.DELETE_FAILED, why + "; DELETE " + target
                        + " answered " + status, rewritten, deleted);
            }
        }
        return new Result(Outcome.DELETED, why, rewritten, deleted);
    }

    private HttpResponse<byte[]> send(URI repository, String path, String method,
                                      Optional<Credentials> credentials)
            throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(resolve(repository, path))
                .timeout(timeout)
                .method(method, HttpRequest.BodyPublishers.noBody());
        credentials.ifPresent(c -> request.header("Authorization", c.header()));
        return client.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private static URI resolve(URI repository, String path) {
        String base = repository.toString();
        return URI.create(base.endsWith("/") ? base + path : base + "/" + path);
    }

    private static String describe(List<Stale> stale) {
        return stale.stream()
                .map(sidecar -> sidecar.checksum().suffix.substring(1) + " stored "
                        + abbreviate(sidecar.stored()) + ", actual " + abbreviate(sidecar.actual()))
                .collect(Collectors.joining("; "));
    }

    /**
     * The digest in a checksum sidecar: its first whitespace-separated token,
     * lower case. Sidecars written as {@code <digest>  <file name>} parse too.
     */
    static String storedDigest(byte[] sidecar) {
        String text = new String(sidecar, StandardCharsets.US_ASCII).strip();
        int space = indexOfWhitespace(text);
        return (space < 0 ? text : text.substring(0, space)).toLowerCase(Locale.ROOT);
    }

    private static int indexOfWhitespace(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (Character.isWhitespace(text.charAt(i))) {
                return i;
            }
        }
        return -1;
    }

    private static String abbreviate(String digest) {
        return digest.length() > 8 ? digest.substring(0, 8) + "…" : digest;
    }

    /** The checksum sidecars that are compared with the metadata. */
    private enum Checksum {
        SHA1(".sha1", "SHA-1"),
        MD5(".md5", "MD5"),
        SHA256(".sha256", "SHA-256"),
        SHA512(".sha512", "SHA-512");

        private final String suffix;
        private final String algorithm;

        Checksum(String suffix, String algorithm) {
            this.suffix = suffix;
            this.algorithm = algorithm;
        }

        /** The sidecars named by file suffix, with or without the dot, in any case. */
        static Set<Checksum> named(Collection<String> suffixes) {
            Set<Checksum> named = EnumSet.noneOf(Checksum.class);
            for (String suffix : suffixes) {
                String wanted = suffix.strip().toLowerCase(Locale.ROOT);
                for (Checksum checksum : values()) {
                    if (checksum.suffix.equals(wanted) || checksum.suffix.substring(1).equals(wanted)) {
                        named.add(checksum);
                    }
                }
            }
            return named;
        }

        String of(byte[] content) {
            try {
                return HexFormat.of().formatHex(MessageDigest.getInstance(algorithm).digest(content));
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException(algorithm + " is a required JDK algorithm", e);
            }
        }
    }
}
