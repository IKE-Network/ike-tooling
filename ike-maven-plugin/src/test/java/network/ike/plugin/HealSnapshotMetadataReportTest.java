package network.ike.plugin;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import network.ike.plugin.deploy.SnapshotMetadataHealer;
import network.ike.plugin.deploy.SnapshotMetadataHealer.Outcome;
import network.ike.plugin.deploy.SnapshotMetadataHealer.Result;
import network.ike.tooling.buildreport.BuildActivity;
import network.ike.tooling.buildreport.ConsoleMessages;
import network.ike.tooling.buildreport.GateVerdict;
import network.ike.tooling.buildreport.Ledger;
import network.ike.tooling.buildreport.LedgerEvaluation;
import network.ike.tooling.buildreport.LedgerMode;
import network.ike.tooling.buildreport.ReceiptRenderer;
import org.apache.maven.api.plugin.Log;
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
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * How {@code ike:heal-snapshot-metadata} reports what it did, and what a build
 * gated on new kinds of console warning makes of the report
 * (IKE-Network/ike-issues#1107, IKE-Network/ike-issues#1209).
 *
 * <p>Each test runs the real healer against an in-process {@link HttpServer}
 * that stores files and takes writes, prints the goal's report as Maven
 * prints a log line, and hands those lines to the build report's own console
 * collector and a ledger in gate mode: the path a session takes when it ends.
 */
class HealSnapshotMetadataReportTest {

    private static final String REPOSITORY_ID = "ike-snapshots";
    private static final String GROUP = "network.ike.komet";
    private static final String VERSION = "1.0-SNAPSHOT";
    private static final byte[] METADATA =
            "<metadata><versioning><snapshot><buildNumber>7</buildNumber></snapshot></versioning></metadata>"
                    .getBytes(StandardCharsets.UTF_8);
    private static final byte[] EARLIER =
            "<metadata><versioning/></metadata>".getBytes(StandardCharsets.UTF_8);

    private final Map<String, byte[]> files = new ConcurrentHashMap<>();
    private final ConsoleLog log = new ConsoleLog();
    private volatile int readStatus = 200;
    private volatile int putStatus = 201;
    private volatile int deleteStatus = 204;
    private HttpServer server;
    private URI repository;
    private SnapshotMetadataHealer healer;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/repository/" + REPOSITORY_ID + "/", this::handle);
        server.start();
        repository = URI.create("http://127.0.0.1:" + server.getAddress().getPort()
                + "/repository/" + REPOSITORY_ID + "/");
        healer = new SnapshotMetadataHealer(HttpClient.newHttpClient(), Duration.ofSeconds(5));
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void aRepairThatSucceededIsReportedAtInfoWithEveryFileItRewrote() {
        String xml = nexusRewrote("komet-app");

        Result result = healAndReport("komet-app");

        assertThat(result.outcome()).isEqualTo(Outcome.CHECKSUMS_REWRITTEN);
        assertThat(log.lines).containsExactly(
                "[INFO] Snapshot metadata for komet-app:1.0-SNAPSHOT on ike-snapshots did not match the"
                        + " checksum files Maven reads (" + result.detail() + "); rewrote them to match"
                        + " (IKE-Network/ike-issues#1107):",
                "[INFO]   rewrote " + xml + ".sha1",
                "[INFO]   rewrote " + xml + ".md5");
        assertThat(result.detail()).contains("sha1 stored ", "md5 stored ");
        assertThat(files.get(xml)).isEqualTo(METADATA);
        assertThat(files.get(xml + ".sha1")).isEqualTo(digest("SHA-1", METADATA));
        assertThat(files.get(xml + ".md5")).isEqualTo(digest("MD5", METADATA));
    }

    @Test
    void aBuildThatRepairsEveryArtifactGivesTheGateNothingToCount() {
        List<String> artifacts = List.of("komet-app", "komet-framework", "komet-kview");
        artifacts.forEach(this::nexusRewrote);

        artifacts.forEach(artifact ->
                assertThat(healAndReport(artifact).outcome()).isEqualTo(Outcome.CHECKSUMS_REWRITTEN));

        assertThat(log.lines).hasSize(3 * artifacts.size());
        ReceiptRenderer.Console console = console();
        assertThat(console.items()).isEmpty();
        assertThat(console.newKindFindings()).isEmpty();
        assertThat(gate(console).shouldFailBuild()).isFalse();
    }

    @Test
    void checksumFilesMavenDoesNotReadAreLeftAndNotReported() {
        List<String> artifacts = List.of("komet-app", "komet-framework", "komet-kview");
        artifacts.forEach(this::mavenWroteLast);
        Map<String, byte[]> before = Map.copyOf(files);

        artifacts.forEach(artifact ->
                assertThat(healAndReport(artifact).outcome()).isEqualTo(Outcome.STALE_UNREAD));

        assertThat(log.lines).isEmpty();
        assertThat(files).containsExactlyInAnyOrderEntriesOf(before);
        assertThat(gate(console()).shouldFailBuild()).isFalse();
    }

    @Test
    void aRepairThatFellBackToDeletingIsReportedAtInfoToo() {
        String xml = nexusRewrote("komet-app");
        putStatus = 403;

        Result result = healAndReport("komet-app");

        assertThat(result.outcome()).isEqualTo(Outcome.DELETED);
        assertThat(files).isEmpty();
        assertThat(log.lines).containsExactly(
                "[INFO] Snapshot metadata for komet-app:1.0-SNAPSHOT on ike-snapshots did not match the"
                        + " checksum files Maven reads, and they could not be rewritten (" + result.detail()
                        + "); deleted so this deploy rewrites it (IKE-Network/ike-issues#1107):",
                "[INFO]   deleted " + xml,
                "[INFO]   deleted " + xml + ".sha1",
                "[INFO]   deleted " + xml + ".md5");
        assertThat(result.detail()).contains("answered 403");
        assertThat(gate(console()).shouldFailBuild()).isFalse();
    }

    @Test
    void metadataThatCouldBeNeitherRepairedNorDeletedIsStillAWarningTheGateCounts() {
        nexusRewrote("komet-app");
        putStatus = 403;
        deleteStatus = 403;

        Result result = healAndReport("komet-app");

        assertThat(result.outcome()).isEqualTo(Outcome.DELETE_FAILED);
        assertThat(log.lines).isNotEmpty().allMatch(line -> line.startsWith("[WARNING] "));
        assertThat(log.lines.getFirst()).contains("komet-app:1.0-SNAPSHOT on ike-snapshots",
                "could be neither repaired nor deleted", "answered 403");
        assertThat(gate(console()).shouldFailBuild()).isTrue();
    }

    @Test
    void aRepositoryThatCouldNotBeReadIsStillAWarningTheGateCounts() {
        nexusRewrote("komet-app");
        readStatus = 500;

        Result result = healAndReport("komet-app");

        assertThat(result.outcome()).isEqualTo(Outcome.UNREACHABLE);
        assertThat(log.lines).singleElement().satisfies(line -> assertThat(line)
                .startsWith("[WARNING] Snapshot metadata check for komet-app:1.0-SNAPSHOT on ike-snapshots"
                        + " could not read the repository: ")
                .contains("answered 500"));
        assertThat(gate(console()).shouldFailBuild()).isTrue();
    }

    @Test
    void metadataThatMatchesItsChecksumsIsNotReportedAtAll() {
        String xml = directory("komet-app") + "maven-metadata.xml";
        files.put(xml, METADATA);
        files.put(xml + ".sha1", digest("SHA-1", METADATA));
        files.put(xml + ".sha256", digest("SHA-256", METADATA));

        Result result = healAndReport("komet-app");

        assertThat(result.outcome()).isEqualTo(Outcome.CONSISTENT);
        assertThat(log.lines).isEmpty();
        assertThat(files).containsKeys(xml, xml + ".sha1", xml + ".sha256");
    }

    /**
     * Leaves an artifact's metadata as the Nexus fault leaves it
     * (IKE-Network/ike-issues#1107): the XML is the one Nexus wrote, and the
     * SHA-1 and MD5 files are still those the deploy uploaded for its own.
     *
     * @return the metadata's path in the repository
     */
    private String nexusRewrote(String artifact) {
        String xml = directory(artifact) + "maven-metadata.xml";
        files.put(xml, METADATA);
        files.put(xml + ".sha1", digest("SHA-1", EARLIER));
        files.put(xml + ".md5", digest("MD5", EARLIER));
        return xml;
    }

    /**
     * Leaves an artifact's metadata as a deploy leaves it when Nexus wrote
     * all four checksum files earlier: Maven replaced the XML and the SHA-1
     * and MD5 files, and the SHA-256 and SHA-512 files are still those of
     * the earlier metadata. Maven reads neither. The Komet macOS installer
     * builds of 2026-12-03 met this in 61 and 33 artifacts.
     *
     * @return the metadata's path in the repository
     */
    private String mavenWroteLast(String artifact) {
        String xml = directory(artifact) + "maven-metadata.xml";
        files.put(xml, METADATA);
        files.put(xml + ".sha1", digest("SHA-1", METADATA));
        files.put(xml + ".md5", digest("MD5", METADATA));
        files.put(xml + ".sha256", digest("SHA-256", EARLIER));
        files.put(xml + ".sha512", digest("SHA-512", EARLIER));
        return xml;
    }

    private static String directory(String artifact) {
        return GROUP.replace('.', '/') + "/" + artifact + "/" + VERSION + "/";
    }

    /** Checks one artifact as the goal does, and reports the result as the goal does. */
    private Result healAndReport(String artifact) {
        Result result = healer.heal(repository, Optional.empty(), GROUP, artifact, VERSION);
        HealSnapshotMetadataMojo.report(log, artifact + ":" + VERSION + " on " + REPOSITORY_ID, result);
        return result;
    }

    /** The printed lines as the build report's console collector sorts them, with no ledger lists. */
    private ReceiptRenderer.Console console() {
        ConsoleMessages messages = new ConsoleMessages();
        BuildActivity.Context goal =
                new BuildActivity.Context("komet-app", "ike-maven-plugin:heal-snapshot-metadata");
        log.lines.forEach(line -> messages.accept(line, goal, ""));
        return ReceiptRenderer.Console.of(true, messages.snapshot(), messages.overflow(), List.of(), List.of());
    }

    /** The verdict of a ledger in gate mode that accepts nothing, on a build that did not fail. */
    private static GateVerdict gate(ReceiptRenderer.Console console) {
        Ledger ledger = Ledger.of(LedgerMode.GATE, List.of());
        LedgerEvaluation evaluation = ledger.evaluate(console.newKindFindings());
        return new GateVerdict(ledger.mode(), ledger.gatingAttention(evaluation), false, false, null);
    }

    private void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath()
                .substring(("/repository/" + REPOSITORY_ID + "/").length());
        byte[] sent = exchange.getRequestBody().readAllBytes();
        byte[] body = new byte[0];
        int status;
        if ("PUT".equals(exchange.getRequestMethod())) {
            status = putStatus;
            if (status == 201) {
                files.put(path, sent);
            }
        } else if ("DELETE".equals(exchange.getRequestMethod())) {
            status = !files.containsKey(path) ? 404 : deleteStatus;
            if (status == 204) {
                files.remove(path);
            }
        } else if (readStatus != 200) {
            status = readStatus;
        } else if (files.containsKey(path)) {
            status = 200;
            body = files.get(path);
        } else {
            status = 404;
        }
        exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
        if (body.length > 0) {
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        }
        exchange.close();
    }

    private static byte[] digest(String algorithm, byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance(algorithm).digest(content))
                    .getBytes(StandardCharsets.US_ASCII);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * A log that keeps each line as Maven's console prints it, the level in
     * brackets before the text: the form the build report reads.
     */
    private static final class ConsoleLog implements Log {
        final List<String> lines = new ArrayList<>();

        private void print(String level, Object content) {
            lines.add("[" + level + "] " + content);
        }

        @Override public boolean isDebugEnabled() { return false; }
        @Override public void debug(CharSequence c) {}
        @Override public void debug(CharSequence c, Throwable e) {}
        @Override public void debug(Throwable e) {}
        @Override public void debug(Supplier<String> c) {}
        @Override public void debug(Supplier<String> c, Throwable e) {}
        @Override public boolean isInfoEnabled() { return true; }
        @Override public void info(CharSequence c) { print("INFO", c); }
        @Override public void info(CharSequence c, Throwable e) { print("INFO", c); }
        @Override public void info(Throwable e) { print("INFO", e); }
        @Override public void info(Supplier<String> c) { print("INFO", c.get()); }
        @Override public void info(Supplier<String> c, Throwable e) { print("INFO", c.get()); }
        @Override public boolean isWarnEnabled() { return true; }
        @Override public void warn(CharSequence c) { print("WARNING", c); }
        @Override public void warn(CharSequence c, Throwable e) { print("WARNING", c); }
        @Override public void warn(Throwable e) { print("WARNING", e); }
        @Override public void warn(Supplier<String> c) { print("WARNING", c.get()); }
        @Override public void warn(Supplier<String> c, Throwable e) { print("WARNING", c.get()); }
        @Override public boolean isErrorEnabled() { return true; }
        @Override public void error(CharSequence c) { print("ERROR", c); }
        @Override public void error(CharSequence c, Throwable e) { print("ERROR", c); }
        @Override public void error(Throwable e) { print("ERROR", e); }
        @Override public void error(Supplier<String> c) { print("ERROR", c.get()); }
        @Override public void error(Supplier<String> c, Throwable e) { print("ERROR", c.get()); }
    }
}
