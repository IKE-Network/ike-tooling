package network.ike.plugin.deploy;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import network.ike.plugin.deploy.SnapshotMetadataHealer.Credentials;
import network.ike.plugin.deploy.SnapshotMetadataHealer.Outcome;
import network.ike.plugin.deploy.SnapshotMetadataHealer.Result;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link SnapshotMetadataHealer} against a real HTTP repository: an in-process
 * {@link HttpServer} that stores files, answers GET, PUT and DELETE, and can
 * demand Basic credentials, refuse writes or deletes, and rewrite the
 * metadata while it is being repaired, as Nexus can
 * (IKE-Network/ike-issues#1160, IKE-Network/ike-issues#1107).
 */
class SnapshotMetadataHealerTest {

    private static final String DIR = "network/ike/platform/ike-parent/188-SNAPSHOT/";
    private static final String XML = DIR + "maven-metadata.xml";
    private static final byte[] METADATA =
            "<metadata><versioning><snapshot><buildNumber>1</buildNumber></snapshot></versioning></metadata>"
                    .getBytes(StandardCharsets.UTF_8);
    private static final byte[] REWRITTEN =
            "<metadata><versioning/></metadata>".getBytes(StandardCharsets.UTF_8);
    private static final Credentials DEPLOYER = new Credentials("deployer", "s3cret");

    private final Map<String, byte[]> files = new ConcurrentHashMap<>();
    private final List<String> requests = new ArrayList<>();
    private volatile Credentials required;
    private volatile int putStatus = 201;
    private volatile int deleteStatus = 204;
    /** Runs after each write the repository stores: a test's stand-in for Nexus's own writes. */
    private volatile Runnable afterPut = () -> {};
    private HttpServer server;
    private URI repository;
    private SnapshotMetadataHealer healer;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/repository/ike-snapshots/", this::handle);
        server.start();
        repository = URI.create("http://127.0.0.1:" + server.getAddress().getPort()
                + "/repository/ike-snapshots/");
        healer = new SnapshotMetadataHealer(HttpClient.newHttpClient(), Duration.ofSeconds(5));
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void consistentMetadataIsLeftAlone() {
        files.put(XML, METADATA);
        files.put(XML + ".sha1", digest("SHA-1", METADATA));
        files.put(XML + ".md5", digest("MD5", METADATA));

        Result result = heal("188-SNAPSHOT");

        assertThat(result.outcome()).isEqualTo(Outcome.CONSISTENT);
        assertThat(result.rewritten()).isEmpty();
        assertThat(result.deleted()).isEmpty();
        assertThat(requests).allMatch(r -> r.startsWith("GET"));
        assertThat(files).containsKeys(XML, XML + ".sha1", XML + ".md5");
    }

    @Test
    void metadataNexusRewroteHasItsStaleChecksumsRewrittenToMatch() {
        // The Nexus fault: its rebuild replaced the XML; the deploy's checksums remain.
        files.put(XML, REWRITTEN);
        files.put(XML + ".sha1", digest("SHA-1", METADATA));
        files.put(XML + ".md5", digest("MD5", METADATA));
        files.put(DIR + "ike-parent-188-20260929.010327-1.pom", METADATA);

        Result result = heal("188-SNAPSHOT");

        assertThat(result.outcome()).isEqualTo(Outcome.CHECKSUMS_REWRITTEN);
        assertThat(result.detail()).contains("sha1 stored").contains("md5 stored");
        assertThat(result.rewritten()).containsExactly(XML + ".sha1", XML + ".md5");
        assertThat(result.deleted()).isEmpty();
        assertThat(files.get(XML)).as("the metadata is left as the repository wrote it").isEqualTo(REWRITTEN);
        assertThat(files.get(XML + ".sha1")).isEqualTo(digest("SHA-1", REWRITTEN));
        assertThat(files.get(XML + ".md5")).isEqualTo(digest("MD5", REWRITTEN));
        assertThat(files)
                .as("artifacts in the version directory are never touched")
                .containsEntry(DIR + "ike-parent-188-20260929.010327-1.pom", METADATA);
        assertThat(requests).as("nothing is deleted").noneMatch(r -> r.startsWith("DELETE"));
    }

    @Test
    void aStaleMd5BesideAMatchingSha1IsRewrittenToo() {
        files.put(XML, METADATA);
        files.put(XML + ".sha1", digest("SHA-1", METADATA));
        files.put(XML + ".md5", digest("MD5", REWRITTEN));

        Result result = heal("188-SNAPSHOT");

        assertThat(result.outcome()).isEqualTo(Outcome.CHECKSUMS_REWRITTEN);
        assertThat(result.detail()).contains("md5").doesNotContain("sha1 stored");
        assertThat(result.rewritten()).containsExactly(XML + ".md5");
        assertThat(files.get(XML + ".md5")).isEqualTo(digest("MD5", METADATA));
    }

    @Test
    void staleChecksumsMavenDoesNotReadAreLeftAsTheyAre() {
        // What a deploy leaves when Nexus wrote all four sidecars earlier: Maven replaces the XML,
        // .sha1 and .md5, and the .sha256 and .sha512 stay those of the earlier metadata. Every
        // repair of the Komet installer builds of 2026-12-03 was of this kind.
        files.put(XML, METADATA);
        files.put(XML + ".sha1", digest("SHA-1", METADATA));
        files.put(XML + ".md5", digest("MD5", METADATA));
        files.put(XML + ".sha256", digest("SHA-256", REWRITTEN));
        files.put(XML + ".sha512", digest("SHA-512", REWRITTEN));

        Result result = heal("188-SNAPSHOT");

        assertThat(result.outcome()).isEqualTo(Outcome.STALE_UNREAD);
        assertThat(result.detail()).contains("sha256 stored").contains("sha512 stored")
                .doesNotContain("sha1 stored").doesNotContain("md5 stored");
        assertThat(result.rewritten()).isEmpty();
        assertThat(result.deleted()).isEmpty();
        assertThat(requests).as("nothing is written or deleted").allMatch(r -> r.startsWith("GET"));
        assertThat(files.get(XML + ".sha256")).isEqualTo(digest("SHA-256", REWRITTEN));
        assertThat(files.get(XML + ".sha512")).isEqualTo(digest("SHA-512", REWRITTEN));
    }

    @Test
    void onlyTheChecksumsMavenReadsAreRewritten() {
        files.put(XML, REWRITTEN);
        files.put(XML + ".sha1", digest("SHA-1", METADATA));
        files.put(XML + ".sha256", digest("SHA-256", METADATA));

        Result result = heal("188-SNAPSHOT");

        assertThat(result.outcome()).isEqualTo(Outcome.CHECKSUMS_REWRITTEN);
        assertThat(result.rewritten()).containsExactly(XML + ".sha1");
        assertThat(files.get(XML + ".sha1")).isEqualTo(digest("SHA-1", REWRITTEN));
        assertThat(files.get(XML + ".sha256"))
                .as("the deploy that follows would make it stale again")
                .isEqualTo(digest("SHA-256", METADATA));
    }

    @Test
    void aBuildWhoseMavenReadsOtherChecksumsNamesThem() {
        healer = new SnapshotMetadataHealer(HttpClient.newHttpClient(), Duration.ofSeconds(5),
                List.of(" SHA512", ".sha256", "sha1", "md5", "crc32"));
        files.put(XML, METADATA);
        files.put(XML + ".sha1", digest("SHA-1", METADATA));
        files.put(XML + ".sha256", digest("SHA-256", REWRITTEN));

        Result result = heal("188-SNAPSHOT");

        assertThat(result.outcome()).isEqualTo(Outcome.CHECKSUMS_REWRITTEN);
        assertThat(result.rewritten()).containsExactly(XML + ".sha256");
        assertThat(files.get(XML + ".sha256")).isEqualTo(digest("SHA-256", METADATA));
    }

    @Test
    void namesThatAreNoChecksumLeaveTheDefault() {
        healer = new SnapshotMetadataHealer(HttpClient.newHttpClient(), Duration.ofSeconds(5), List.of("", "crc32"));
        files.put(XML, REWRITTEN);
        files.put(XML + ".sha1", digest("SHA-1", METADATA));

        assertThat(heal("188-SNAPSHOT").outcome()).isEqualTo(Outcome.CHECKSUMS_REWRITTEN);
    }

    @Test
    void sidecarsWrittenAsDigestAndFileNameAreRead() {
        files.put(XML, METADATA);
        files.put(XML + ".sha1", (HexFormat.of().formatHex(sha("SHA-1", METADATA))
                + "  maven-metadata.xml\n").getBytes(StandardCharsets.US_ASCII));

        assertThat(heal("188-SNAPSHOT").outcome()).isEqualTo(Outcome.CONSISTENT);
    }

    @Test
    void metadataWithoutSidecarsIsConsistent() {
        files.put(XML, METADATA);

        assertThat(heal("188-SNAPSHOT").outcome()).isEqualTo(Outcome.CONSISTENT);
        assertThat(files).containsKey(XML);
    }

    @Test
    void noMetadataYetIsAbsent() {
        Result result = heal("188-SNAPSHOT");

        assertThat(result.outcome()).isEqualTo(Outcome.ABSENT);
        assertThat(requests).containsExactly("GET /repository/ike-snapshots/" + XML);
    }

    @Test
    void aReleaseVersionIsNeverRead() {
        files.put("network/ike/platform/ike-parent/188/maven-metadata.xml", REWRITTEN);

        Result result = heal("188");

        assertThat(result.outcome()).isEqualTo(Outcome.NOT_A_SNAPSHOT);
        assertThat(requests).isEmpty();
    }

    @Test
    void credentialsAreSentWhenTheRepositoryDemandsThem() {
        required = DEPLOYER;
        files.put(XML, REWRITTEN);
        files.put(XML + ".sha1", digest("SHA-1", METADATA));

        Result result = healer.heal(repository, Optional.of(DEPLOYER),
                "network.ike.platform", "ike-parent", "188-SNAPSHOT");

        assertThat(result.outcome()).isEqualTo(Outcome.CHECKSUMS_REWRITTEN);
        assertThat(files.get(XML + ".sha1")).isEqualTo(digest("SHA-1", REWRITTEN));
    }

    @Test
    void anUnreadableRepositoryIsReportedAndNothingIsChanged() {
        required = DEPLOYER;
        files.put(XML, REWRITTEN);
        files.put(XML + ".sha1", digest("SHA-1", METADATA));

        Result result = heal("188-SNAPSHOT");

        assertThat(result.outcome()).isEqualTo(Outcome.UNREACHABLE);
        assertThat(result.detail()).contains("401");
        assertThat(files.get(XML)).isEqualTo(REWRITTEN);
        assertThat(files.get(XML + ".sha1")).isEqualTo(digest("SHA-1", METADATA));
    }

    @Test
    void aRefusedRewriteFallsBackToDeletingTheMetadataWithEverySidecar() {
        putStatus = 403;
        files.put(XML, REWRITTEN);
        files.put(XML + ".sha1", digest("SHA-1", METADATA));
        files.put(XML + ".md5", digest("MD5", METADATA));
        files.put(DIR + "ike-parent-188-20260929.010327-1.pom", METADATA);

        Result result = heal("188-SNAPSHOT");

        assertThat(result.outcome()).isEqualTo(Outcome.DELETED);
        assertThat(result.detail()).contains("sha1 stored").contains("PUT ").contains("answered 403");
        assertThat(result.rewritten()).isEmpty();
        assertThat(result.deleted()).containsExactly(XML, XML + ".sha1", XML + ".md5");
        assertThat(files).doesNotContainKeys(XML, XML + ".sha1", XML + ".md5");
        assertThat(files)
                .as("artifacts in the version directory are never touched")
                .containsKey(DIR + "ike-parent-188-20260929.010327-1.pom");
        assertThat(requests)
                .as("the absent sha256 and sha512 are asked for too, harmlessly")
                .contains("DELETE /repository/ike-snapshots/" + XML + ".sha256",
                        "DELETE /repository/ike-snapshots/" + XML + ".sha512");
    }

    @Test
    void aRefusedRewriteAndARefusedDeleteAreReportedWithTheMetadataLeftInPlace() {
        putStatus = 403;
        deleteStatus = 403;
        files.put(XML, REWRITTEN);
        files.put(XML + ".sha1", digest("SHA-1", METADATA));

        Result result = heal("188-SNAPSHOT");

        assertThat(result.outcome()).isEqualTo(Outcome.DELETE_FAILED);
        assertThat(result.detail()).contains("PUT ").contains("DELETE ").contains("answered 403");
        assertThat(result.deleted()).isEmpty();
        assertThat(files).containsKeys(XML, XML + ".sha1");
    }

    @Test
    void metadataRewrittenAgainDuringTheRepairIsRepairedAgain() {
        byte[] later = "<metadata><versioning><lastUpdated>2</lastUpdated></versioning></metadata>"
                .getBytes(StandardCharsets.UTF_8);
        files.put(XML, REWRITTEN);
        files.put(XML + ".sha1", digest("SHA-1", METADATA));
        AtomicInteger writes = new AtomicInteger();
        afterPut = () -> {
            if (writes.incrementAndGet() == 1) {
                files.put(XML, later);
            }
        };

        Result result = heal("188-SNAPSHOT");

        assertThat(result.outcome()).isEqualTo(Outcome.CHECKSUMS_REWRITTEN);
        assertThat(result.rewritten()).as("one path, however often it was written")
                .containsExactly(XML + ".sha1");
        assertThat(files.get(XML)).isEqualTo(later);
        assertThat(files.get(XML + ".sha1")).isEqualTo(digest("SHA-1", later));
        assertThat(writes).hasValue(2);
    }

    @Test
    void metadataThatKeepsChangingIsDeletedForTheDeployToWriteFresh() {
        files.put(XML, REWRITTEN);
        files.put(XML + ".sha1", digest("SHA-1", METADATA));
        AtomicInteger writes = new AtomicInteger();
        afterPut = () -> files.put(XML, ("<metadata><versioning><lastUpdated>" + writes.incrementAndGet()
                + "</lastUpdated></versioning></metadata>").getBytes(StandardCharsets.UTF_8));

        Result result = heal("188-SNAPSHOT");

        assertThat(result.outcome()).isEqualTo(Outcome.DELETED);
        assertThat(result.detail()).contains("something else is writing the metadata");
        assertThat(writes).as("two rewrites, then no more").hasValue(2);
        assertThat(files).doesNotContainKeys(XML, XML + ".sha1");
    }

    @Test
    void aRepositoryUrlWithoutTheTrailingSlashResolvesTheSame() {
        files.put(XML, REWRITTEN);
        files.put(XML + ".sha1", digest("SHA-1", METADATA));
        String noSlash = repository.toString().substring(0, repository.toString().length() - 1);

        Result result = healer.heal(URI.create(noSlash), Optional.empty(),
                "network.ike.platform", "ike-parent", "188-SNAPSHOT");

        assertThat(result.outcome()).isEqualTo(Outcome.CHECKSUMS_REWRITTEN);
        assertThat(files.get(XML + ".sha1")).isEqualTo(digest("SHA-1", REWRITTEN));
    }

    @Test
    void anUnreachableHostIsReportedNotThrown() {
        server.stop(0);

        Result result = heal("188-SNAPSHOT");

        assertThat(result.outcome()).isEqualTo(Outcome.UNREACHABLE);
    }

    // ── Fixture ──────────────────────────────────────────────────────

    private Result heal(String version) {
        return healer.heal(repository, Optional.empty(), "network.ike.platform", "ike-parent", version);
    }

    private void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        synchronized (requests) {
            requests.add(exchange.getRequestMethod() + " " + path);
        }
        String key = path.substring("/repository/ike-snapshots/".length());
        byte[] sent = exchange.getRequestBody().readAllBytes();
        Credentials needed = required;
        if (needed != null && !needed.header().equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
            respond(exchange, 401, null);
            return;
        }
        switch (exchange.getRequestMethod()) {
            case "GET" -> {
                byte[] body = files.get(key);
                respond(exchange, body == null ? 404 : 200, body);
            }
            case "PUT" -> {
                if (putStatus == 201) {
                    files.put(key, sent);
                    afterPut.run();
                }
                respond(exchange, putStatus, null);
            }
            case "DELETE" -> {
                if (!files.containsKey(key)) {
                    respond(exchange, 404, null);
                } else if (deleteStatus == 204) {
                    files.remove(key);
                    respond(exchange, 204, null);
                } else {
                    respond(exchange, deleteStatus, null);
                }
            }
            default -> respond(exchange, 405, null);
        }
    }

    private static void respond(HttpExchange exchange, int status, byte[] body) throws IOException {
        if (body == null) {
            exchange.sendResponseHeaders(status, -1);
            exchange.close();
            return;
        }
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }

    private static byte[] digest(String algorithm, byte[] content) {
        return HexFormat.of().formatHex(sha(algorithm, content)).getBytes(StandardCharsets.US_ASCII);
    }

    private static byte[] sha(String algorithm, byte[] content) {
        try {
            return MessageDigest.getInstance(algorithm).digest(content);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
