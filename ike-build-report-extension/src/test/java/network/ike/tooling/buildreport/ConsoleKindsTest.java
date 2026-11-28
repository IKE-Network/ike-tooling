package network.ike.tooling.buildreport;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Console warnings gated by kind: a message's identity with what changes from run to run taken out, the
 * ledger's outstanding list beside its ignore list, and a warning on neither list failing the gate.
 */
class ConsoleKindsTest {

    private static final BuildActivity.Context TESTS = new BuildActivity.Context("kview", "maven-surefire-plugin:test");

    @TempDir
    Path tempDir;

    private final ConsoleMessages console = new ConsoleMessages();

    private void stderr(String text) {
        console.accept("[WARNING] [stderr] " + text, TESTS, "");
    }

    @Test
    void aStackTraceOnStderrIsTheOneMessageThatBeginsIt() {
        stderr("Exception in thread \"JGit-Receive-Pack\" java.io.UncheckedIOException: org.eclipse.jgit.errors.UnpackException: x");
        stderr("\tat org.eclipse.jgit.transport.InternalPushConnection$1.run(InternalPushConnection.java:78)");
        stderr("Caused by: java.io.EOFException: Packfile is truncated.");
        stderr("\tat java.base/java.lang.Thread.run(Thread.java:1583)");
        stderr("\t... 2 more");

        assertThat(console.snapshot()).singleElement().satisfies(item -> {
            assertThat(item.message()).startsWith("[stderr] Exception in thread \"JGit-Receive-Pack\"");
            assertThat(item.count()).isEqualTo(1);
        });
    }

    @Test
    void theDateLineJavaLoggingPrintsAboveAMessageIsPartOfThatMessage() {
        stderr("Nov 26, 2026 2:50:28 PM org.apache.lucene.internal.vectorization.VectorizationProvider lookup");
        stderr("WARNING: You are running with unsupported Java 27.");
        stderr("Nov 26, 2026 2:51:30 PM org.apache.lucene.internal.vectorization.PanamaVectorizationProvider <init>");
        stderr("INFO: Java vector incubator API enabled; uses preferredBitSize=128");

        assertThat(console.snapshot()).extracting(ConsoleMessages.Item::message).containsExactlyInAnyOrder(
                "[stderr] WARNING: You are running with unsupported Java 27.",
                "[stderr] INFO: Java vector incubator API enabled; uses preferredBitSize=128");
    }

    @Test
    void aLineMacOsLoggedIsOneMessageWhateverTheTimeAndProcess() {
        stderr("2026-11-26 14:56:07.709 java[23842:35584178] CVDisplayLinkStart error: -6661");
        stderr("2026-11-26 14:57:39.231 java[26911:35614435] CVDisplayLinkStart error: -6661");

        assertThat(console.snapshot()).singleElement().satisfies(item -> {
            assertThat(item.message()).isEqualTo("[stderr] CVDisplayLinkStart error: -6661");
            assertThat(item.count()).isEqualTo(2);
        });
    }

    @Test
    void theHomeFolderIsWrittenAsATilde() {
        assertThat(ConsoleMessages.withoutHome(
                "WARNING: A Java agent has been loaded dynamically (/Users/teamcity/.m2/repository/a.jar)", "/Users/teamcity"))
                .isEqualTo("WARNING: A Java agent has been loaded dynamically (~/.m2/repository/a.jar)");
        assertThat(ConsoleMessages.withoutHome("/x/y", "/")).isEqualTo("/x/y");
    }

    @Test
    void theLedgerReadsOutstandingEntriesEachWithItsIssue() throws IOException {
        Ledger ledger = load("""
                mode: gate
                console:
                  ignore:
                    - match: "Using incubator modules"
                      reason: JVM notice
                  outstanding:
                    - match: "Mockito is currently self-attaching"
                      issue: IKE-Network/ike-issues#7
                      reason: load Mockito as an agent
                """);

        assertThat(ledger.consoleIgnores()).extracting(ConsoleIgnore::match).containsExactly("Using incubator modules");
        assertThat(ledger.consoleOutstanding()).containsExactly(new ConsoleOutstanding(
                "Mockito is currently self-attaching", "IKE-Network/ike-issues#7", "load Mockito as an agent"));
        assertThat(Ledger.load(write(LedgerWriter.render(ledger))).consoleOutstanding())
                .as("a rewrite of the ledger keeps the list").isEqualTo(ledger.consoleOutstanding());
    }

    @Test
    void anOutstandingEntryWithoutItsIssueIsRefused() {
        assertThatThrownBy(() -> load("""
                console:
                  outstanding:
                    - match: "something to remove"
                """)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("issue");
    }

    @Test
    void aWarningOnNeitherListIsANewKindAndOnlyItGates() throws IOException {
        ReceiptRenderer.Console sorted = ReceiptRenderer.Console.of(true, List.of(
                        warning("[stderr] WARNING: Using incubator modules: jdk.incubator.vector", ""),
                        warning("[stderr] Mockito is currently self-attaching to enable the inline-mock-maker.", ""),
                        warning("pkg.SomeTest — 1 of 9 skipped", "tests: skipped"),
                        warning("[stderr] CVDisplayLinkStart error: -6661", "")),
                0,
                List.of(new ConsoleIgnore("Using incubator modules", "JVM notice")),
                List.of(new ConsoleOutstanding("Mockito is currently self-attaching", "IKE-Network/ike-issues#7", ""),
                        new ConsoleOutstanding("a warning long gone", "IKE-Network/ike-issues#8", "")));

        assertThat(sorted.newKinds()).extracting(ConsoleMessages.Item::message)
                .as("the ignored, the outstanding and the skips, which a measure of its own gates, are not new")
                .containsExactly("[stderr] CVDisplayLinkStart error: -6661");
        assertThat(sorted.items()).extracting(ConsoleMessages.Item::message)
                .as("an outstanding warning still counts").contains("[stderr] Mockito is currently self-attaching to enable the inline-mock-maker.");
        assertThat(sorted.outstanding()).extracting(ReceiptRenderer.Outstanding::lines).containsExactly(1, 0);

        List<Finding> findings = sorted.newKindFindings();
        assertThat(findings).singleElement().satisfies(finding -> {
            assertThat(finding.category()).isEqualTo(FindingCategory.CONSOLE);
            assertThat(finding.key()).startsWith("console/message/");
        });
        assertThat(ReceiptRenderer.Console.of(true, List.of(warning("[stderr] CVDisplayLinkStart error: -6661", "")), 0,
                List.of()).newKindFindings()).extracting(Finding::key)
                .as("the same message is the same finding in every session").containsExactly(findings.getFirst().key());

        Ledger gate = load("mode: gate\n");
        List<LedgerEvaluation.AttentionItem> gating = gate.gatingAttention(gate.evaluate(findings));
        assertThat(new GateVerdict(gate.mode(), gating, false, false, null).shouldFailBuild()).isTrue();
        Ledger report = load("mode: report\n");
        assertThat(new GateVerdict(report.mode(), report.gatingAttention(report.evaluate(findings)), false, false, null)
                .shouldFailBuild()).as("report mode lists it and fails nothing").isFalse();
    }

    @Test
    void theReceiptListsOutstandingWarningsByIssueAndAnEntryNoLongerSeen() {
        ReceiptRenderer.Console sorted = ReceiptRenderer.Console.of(true, List.of(
                        warning("[stderr] Mockito is currently self-attaching", ""),
                        warning("[stderr] CVDisplayLinkStart error: -6661", "")),
                0, List.of(),
                List.of(new ConsoleOutstanding("Mockito is currently self-attaching", "IKE-Network/ike-issues#7", "use the agent"),
                        new ConsoleOutstanding("a warning long gone", "IKE-Network/ike-issues#8", "")));

        String receipt = ReceiptRenderer.render("test", ZonedDateTime.now(), LedgerMode.GATE, "",
                new LedgerEvaluation(List.of(), List.of(), List.of(), List.of()), null, sorted);

        assertThat(receipt).contains("Outstanding in `.mvn/build-report.yaml`")
                .contains("IKE-Network/ike-issues#7 — use the agent")
                .contains("`a warning long gone` — IKE-Network/ike-issues#8 — not seen this session; take it off the list")
                .contains("1 of them warnings of a new kind")
                .doesNotContain("never gated");
    }

    @Test
    void theMeasuresCountNewKindsAndOutstandingLines() {
        ReceiptRenderer.Console sorted = ReceiptRenderer.Console.of(true, List.of(
                        warning("[stderr] Mockito is currently self-attaching", "", 10),
                        warning("[stderr] CVDisplayLinkStart error: -6661", "", 6),
                        warning("[stderr] [Fatal Error] :1:1: Content is not allowed in prolog.", "", 1)),
                0, List.of(),
                List.of(new ConsoleOutstanding("Mockito is currently self-attaching", "IKE-Network/ike-issues#7", "")));

        Measures measures = MeasureCollector.collect(tempDir, List.of(), null, sorted, Ledger.empty());

        assertThat(measures.value(MeasureKey.WARNINGS_TOTAL)).isEqualTo(17.0);
        assertThat(measures.value(MeasureKey.WARNINGS_KINDS_NEW)).isEqualTo(2.0);
        assertThat(measures.value(MeasureKey.WARNINGS_OUTSTANDING)).isEqualTo(10.0);
    }

    private static ConsoleMessages.Item warning(String message, String kind) {
        return warning(message, kind, 1);
    }

    private static ConsoleMessages.Item warning(String message, String kind, int count) {
        return new ConsoleMessages.Item(ConsoleMessages.Level.WARNING, message, count, Map.of("kview", count),
                List.of("maven-surefire-plugin:test"), kind, 0);
    }

    private Ledger load(String yaml) throws IOException {
        return Ledger.load(write(yaml));
    }

    private Path write(String yaml) throws IOException {
        Path file = Files.createTempFile(tempDir, "build-report", ".yaml");
        Files.writeString(file, yaml);
        return file;
    }
}
