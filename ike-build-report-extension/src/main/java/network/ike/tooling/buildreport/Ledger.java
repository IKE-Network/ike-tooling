package network.ike.tooling.buildreport;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/**
 * The committed acceptance ledger, normally read from
 * {@code .mvn/build-report.yaml} at the execution root.
 *
 * <p>Expected shape:</p>
 *
 * <pre>{@code
 * mode: report          # report | gate
 * accepted:
 *   - key: model-problem/bom-import-from-reactor
 *     count: 2
 *     reason: accepted by design — see IKE-WORKSPACE.md
 *     since: 2026-08-10
 * console:
 *   ignore:               # console warnings that cannot reasonably be removed; they do not count
 *     - match: "Using incubator modules: jdk.incubator.vector"
 *       reason: JVM notice, printed once per forked test JVM
 *   outstanding:          # warnings to remove, each with its issue; they count, and gate nothing
 *     - match: "Mockito is currently self-attaching"
 *       issue: IKE-Network/ike-issues#N
 *       reason: load Mockito as a -javaagent
 * measures:               # bounds on the session's measures (ike-issues#1207)
 *   - key: warnings.compiler.deprecation
 *     at-most: 415        # may not rise above; at-least is a floor
 *     reason: the October 2026 clean-up baseline
 *     since: 2026-10-09
 *   - key: coverage.line.percent
 *     at-least: 38.5
 *     slack: 0.5          # the room a mechanical tightening leaves
 * sizes:                  # files or trees to size, by glob under the root
 *   - key: size.komet-desktop.image
 *     path: komet-desktop/target/image/**
 * }</pre>
 *
 * <p>A missing file yields {@link #empty()}: report mode, no accepted
 * entries — every warning finding surfaces under ATTENTION.</p>
 */
public final class Ledger {

    private final LedgerMode mode;
    private final List<AcceptedEntry> entries;
    private final List<ConsoleIgnore> consoleIgnores;
    private final List<ConsoleOutstanding> consoleOutstanding;
    private final List<MeasureEntry> measures;
    private final List<SizeEntry> sizes;

    private Ledger(
            LedgerMode mode,
            List<AcceptedEntry> entries,
            List<ConsoleIgnore> consoleIgnores,
            List<ConsoleOutstanding> consoleOutstanding,
            List<MeasureEntry> measures,
            List<SizeEntry> sizes) {
        this.mode = mode;
        this.entries = List.copyOf(entries);
        this.consoleIgnores = List.copyOf(consoleIgnores);
        this.consoleOutstanding = List.copyOf(consoleOutstanding);
        this.measures = List.copyOf(measures);
        this.sizes = List.copyOf(sizes);
    }

    /**
     * Returns the bounds this ledger places on the session's measures.
     *
     * @return the measure entries in declaration order
     */
    public List<MeasureEntry> measures() {
        return measures;
    }

    /**
     * Returns the files and trees this ledger asks the session to size.
     *
     * @return the size entries in declaration order
     */
    public List<SizeEntry> sizes() {
        return sizes;
    }

    /**
     * Returns the console warnings this project has chosen not to count.
     *
     * @return the ignore rules in declaration order
     */
    public List<ConsoleIgnore> consoleIgnores() {
        return consoleIgnores;
    }

    /**
     * Returns the console warnings this project means to remove, each with
     * the issue that will remove it. A counted warning on neither this list
     * nor the ignore list is a new kind, which gates in {@code mode: gate}.
     *
     * @return the outstanding entries in declaration order
     */
    public List<ConsoleOutstanding> consoleOutstanding() {
        return consoleOutstanding;
    }

    /**
     * Creates the ledger used when no ledger file exists.
     *
     * @return an empty ledger in {@link LedgerMode#REPORT} mode
     */
    public static Ledger empty() {
        return new Ledger(LedgerMode.REPORT, List.of(), List.of(), List.of(), List.of(), List.of());
    }

    /**
     * Creates a ledger from parts — the construction path for tooling
     * that rewrites ledgers (the ratchet goal).
     *
     * @param mode    the enforcement posture
     * @param entries the accepted entries in declaration order
     * @return the ledger
     */
    public static Ledger of(LedgerMode mode, List<AcceptedEntry> entries) {
        return of(mode, entries, List.of());
    }

    /**
     * Creates a ledger from parts, console ignore rules included.
     *
     * @param mode           the enforcement posture
     * @param entries        the accepted entries in declaration order
     * @param consoleIgnores the console ignore rules in declaration order
     * @return the ledger
     */
    public static Ledger of(LedgerMode mode, List<AcceptedEntry> entries, List<ConsoleIgnore> consoleIgnores) {
        return of(mode, entries, consoleIgnores, List.of(), List.of());
    }

    /**
     * Creates a ledger from every part, measure bounds and sizes included.
     *
     * @param mode           the enforcement posture
     * @param entries        the accepted entries in declaration order
     * @param consoleIgnores the console ignore rules in declaration order
     * @param measures       the bounds on the session's measures
     * @param sizes          the files and trees to size
     * @return the ledger
     */
    public static Ledger of(
            LedgerMode mode,
            List<AcceptedEntry> entries,
            List<ConsoleIgnore> consoleIgnores,
            List<MeasureEntry> measures,
            List<SizeEntry> sizes) {
        return of(mode, entries, consoleIgnores, List.of(), measures, sizes);
    }

    /**
     * Creates a ledger from every part, the outstanding console warnings included.
     *
     * @param mode               the enforcement posture
     * @param entries            the accepted entries in declaration order
     * @param consoleIgnores     the console ignore rules in declaration order
     * @param consoleOutstanding the console warnings to remove, in declaration order
     * @param measures           the bounds on the session's measures
     * @param sizes              the files and trees to size
     * @return the ledger
     */
    public static Ledger of(
            LedgerMode mode,
            List<AcceptedEntry> entries,
            List<ConsoleIgnore> consoleIgnores,
            List<ConsoleOutstanding> consoleOutstanding,
            List<MeasureEntry> measures,
            List<SizeEntry> sizes) {
        Objects.requireNonNull(mode, "mode");
        return new Ledger(mode, entries, consoleIgnores, consoleOutstanding, measures, sizes);
    }

    /**
     * Loads a ledger from a YAML file.
     *
     * @param file the ledger file, typically {@code .mvn/build-report.yaml}
     * @return the parsed ledger, or {@link #empty()} when the file does not exist
     * @throws IOException              when the file exists but cannot be read
     * @throws IllegalArgumentException when the YAML shape is not a ledger
     */
    public static Ledger load(Path file) throws IOException {
        Objects.requireNonNull(file, "file");
        if (!Files.exists(file)) {
            return empty();
        }
        try (Reader reader = Files.newBufferedReader(file)) {
            Yaml yaml = new Yaml(new SafeConstructor(new LoaderOptions()));
            Object root = yaml.load(reader);
            if (root == null) {
                return empty();
            }
            if (!(root instanceof Map)) {
                throw new IllegalArgumentException(
                        "ledger root must be a mapping, was: " + root.getClass().getSimpleName());
            }
            Map<?, ?> map = (Map<?, ?>) root;
            LedgerMode mode = parseMode(map.get("mode"));
            List<AcceptedEntry> entries = parseEntries(map.get("accepted"));
            return new Ledger(mode, entries, parseConsoleIgnores(map.get("console")),
                    parseConsoleOutstanding(map.get("console")),
                    parseMeasures(map.get("measures")), parseSizes(map.get("sizes")));
        }
    }

    private static List<MeasureEntry> parseMeasures(Object value) {
        if (value == null) {
            return List.of();
        }
        if (!(value instanceof List)) {
            throw new IllegalArgumentException(
                    "measures must be a list, was: " + value.getClass().getSimpleName());
        }
        List<MeasureEntry> measures = new ArrayList<>();
        for (Object item : (List<?>) value) {
            if (!(item instanceof Map)) {
                throw new IllegalArgumentException("measure entries must be mappings, found: " + item);
            }
            Map<?, ?> entry = (Map<?, ?>) item;
            Object key = entry.get("key");
            if (key == null) {
                throw new IllegalArgumentException("measure entry is missing its key: " + entry);
            }
            MeasureEntry.Bound bound = null;
            Object limit = null;
            for (MeasureEntry.Bound candidate : MeasureEntry.Bound.values()) {
                Object declared = entry.get(candidate.yaml());
                if (declared == null) {
                    continue;
                }
                if (bound != null) {
                    throw new IllegalArgumentException(
                            "measure entry '" + key + "' declares both at-most and at-least");
                }
                bound = candidate;
                limit = declared;
            }
            if (bound == null) {
                throw new IllegalArgumentException("measure entry '" + key + "' needs at-most or at-least");
            }
            if (!(limit instanceof Number)) {
                throw new IllegalArgumentException(
                        "measure entry '" + key + "' " + bound.yaml() + " must be a number, was: " + limit);
            }
            Object slack = entry.get("slack");
            if (slack != null && !(slack instanceof Number)) {
                throw new IllegalArgumentException(
                        "measure entry '" + key + "' slack must be a number, was: " + slack);
            }
            measures.add(new MeasureEntry(
                    String.valueOf(key),
                    bound,
                    ((Number) limit).doubleValue(),
                    slack == null ? 0.0 : ((Number) slack).doubleValue(),
                    entry.get("reason") == null ? "" : String.valueOf(entry.get("reason")),
                    stringifySince(entry.get("since")),
                    entry.get("mode") == null ? null : parseMode(entry.get("mode"))));
        }
        return measures;
    }

    private static List<SizeEntry> parseSizes(Object value) {
        if (value == null) {
            return List.of();
        }
        if (!(value instanceof List)) {
            throw new IllegalArgumentException(
                    "sizes must be a list, was: " + value.getClass().getSimpleName());
        }
        List<SizeEntry> sizes = new ArrayList<>();
        for (Object item : (List<?>) value) {
            if (!(item instanceof Map)) {
                throw new IllegalArgumentException("size entries must be mappings, found: " + item);
            }
            Map<?, ?> entry = (Map<?, ?>) item;
            Object key = entry.get("key");
            Object path = entry.get("path");
            if (key == null || path == null) {
                throw new IllegalArgumentException("size entry needs a key and a path: " + entry);
            }
            sizes.add(new SizeEntry(String.valueOf(key), String.valueOf(path)));
        }
        return sizes;
    }

    private static List<ConsoleIgnore> parseConsoleIgnores(Object console) {
        if (console == null) {
            return List.of();
        }
        if (!(console instanceof Map)) {
            throw new IllegalArgumentException(
                    "console must be a mapping, was: " + console.getClass().getSimpleName());
        }
        Object value = ((Map<?, ?>) console).get("ignore");
        if (value == null) {
            return List.of();
        }
        if (!(value instanceof List)) {
            throw new IllegalArgumentException(
                    "console ignore must be a list, was: " + value.getClass().getSimpleName());
        }
        List<ConsoleIgnore> rules = new ArrayList<>();
        for (Object item : (List<?>) value) {
            // A bare string is a rule with no reason.
            Object match = item instanceof Map ? ((Map<?, ?>) item).get("match") : item;
            Object reason = item instanceof Map ? ((Map<?, ?>) item).get("reason") : null;
            if (match == null || String.valueOf(match).isBlank()) {
                throw new IllegalArgumentException("console ignore rule is missing its match text: " + item);
            }
            rules.add(new ConsoleIgnore(
                    String.valueOf(match), reason == null ? "" : String.valueOf(reason).strip()));
        }
        return rules;
    }

    private static List<ConsoleOutstanding> parseConsoleOutstanding(Object console) {
        if (!(console instanceof Map)) {
            return List.of();                                    // the ignore list's parse reports a wrong shape
        }
        Object value = ((Map<?, ?>) console).get("outstanding");
        if (value == null) {
            return List.of();
        }
        if (!(value instanceof List)) {
            throw new IllegalArgumentException(
                    "console outstanding must be a list, was: " + value.getClass().getSimpleName());
        }
        List<ConsoleOutstanding> entries = new ArrayList<>();
        for (Object item : (List<?>) value) {
            if (!(item instanceof Map)) {
                throw new IllegalArgumentException(
                        "an outstanding console entry must be a mapping with match and issue: " + item);
            }
            Map<?, ?> entry = (Map<?, ?>) item;
            Object match = entry.get("match");
            Object issue = entry.get("issue");
            Object reason = entry.get("reason");
            if (match == null || String.valueOf(match).isBlank()) {
                throw new IllegalArgumentException("outstanding console entry is missing its match text: " + item);
            }
            entries.add(new ConsoleOutstanding(String.valueOf(match), issue == null ? null : String.valueOf(issue).strip(),
                    reason == null ? "" : String.valueOf(reason).strip()));
        }
        return entries;
    }

    private static LedgerMode parseMode(Object value) {
        if (value == null) {
            return LedgerMode.REPORT;
        }
        String text = String.valueOf(value).strip().toUpperCase(Locale.ROOT);
        try {
            return LedgerMode.valueOf(text);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("mode must be report or gate, was: " + value);
        }
    }

    private static List<AcceptedEntry> parseEntries(Object value) {
        if (value == null) {
            return List.of();
        }
        if (!(value instanceof List)) {
            throw new IllegalArgumentException(
                    "accepted must be a list, was: " + value.getClass().getSimpleName());
        }
        List<AcceptedEntry> entries = new ArrayList<>();
        for (Object item : (List<?>) value) {
            if (!(item instanceof Map)) {
                throw new IllegalArgumentException("accepted entries must be mappings, found: " + item);
            }
            Map<?, ?> entry = (Map<?, ?>) item;
            Object key = entry.get("key");
            if (key == null) {
                throw new IllegalArgumentException("accepted entry is missing its key: " + entry);
            }
            Object count = entry.get("count");
            if (!(count instanceof Integer)) {
                throw new IllegalArgumentException(
                        "accepted entry '" + key + "' needs an integer count, was: " + count);
            }
            entries.add(new AcceptedEntry(
                    String.valueOf(key),
                    (Integer) count,
                    entry.get("reason") == null ? "" : String.valueOf(entry.get("reason")),
                    stringifySince(entry.get("since")),
                    entry.get("mode") == null ? null : parseMode(entry.get("mode"))));
        }
        return entries;
    }

    /**
     * Canonicalizes the {@code since} value to an ISO date string.
     *
     * <p>YAML resolves a bare {@code 2026-08-10} scalar as a timestamp
     * ({@link java.util.Date} at midnight UTC), so the raw value must be
     * mapped back to the date the author wrote.</p>
     */
    private static String stringifySince(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof java.util.Date date) {
            return java.time.Instant.ofEpochMilli(date.getTime())
                    .atZone(java.time.ZoneOffset.UTC)
                    .toLocalDate()
                    .toString();
        }
        return String.valueOf(value);
    }

    /**
     * Returns the enforcement posture declared by the ledger.
     *
     * @return the ledger's mode; {@link LedgerMode#REPORT} when undeclared
     */
    public LedgerMode mode() {
        return mode;
    }

    /**
     * Returns the accepted entries in declaration order.
     *
     * @return an immutable list of accepted entries
     */
    public List<AcceptedEntry> entries() {
        return entries;
    }

    /**
     * Compares a session's findings against this ledger.
     *
     * <p>{@link Severity#ERROR} findings go to failures unconditionally.
     * Warning findings are grouped by key: unaccepted keys and counts
     * above expectation go to attention; counts at expectation go to
     * accepted; counts below expectation (including zero) go to both
     * accepted bookkeeping and the ratchet list.</p>
     *
     * @param findings the session's findings in observation order
     * @return the evaluation backing the receipt's sections
     */
    public LedgerEvaluation evaluate(List<Finding> findings) {
        Objects.requireNonNull(findings, "findings");
        List<Finding> failures = new ArrayList<>();
        Map<String, List<Finding>> warningsByKey = new LinkedHashMap<>();
        for (Finding finding : findings) {
            if (finding.severity() == Severity.ERROR) {
                failures.add(finding);
            } else {
                warningsByKey.computeIfAbsent(finding.key(), k -> new ArrayList<>()).add(finding);
            }
        }

        Map<String, AcceptedEntry> entriesByKey = new LinkedHashMap<>();
        for (AcceptedEntry entry : entries) {
            entriesByKey.put(entry.key(), entry);
        }

        List<LedgerEvaluation.AttentionItem> attention = new ArrayList<>();
        List<LedgerEvaluation.AcceptedStatus> accepted = new ArrayList<>();
        List<LedgerEvaluation.AcceptedStatus> ratchet = new ArrayList<>();

        for (Map.Entry<String, List<Finding>> observed : warningsByKey.entrySet()) {
            AcceptedEntry entry = entriesByKey.remove(observed.getKey());
            long count = observed.getValue().size();
            List<Finding> observedFindings = observed.getValue();
            if (entry == null) {
                attention.add(new LedgerEvaluation.AttentionItem(
                        observed.getKey(), count, null, observedFindings));
            } else if (count > entry.count()) {
                attention.add(new LedgerEvaluation.AttentionItem(
                        observed.getKey(), count, entry.count(), observedFindings));
            } else if (count == entry.count()) {
                accepted.add(new LedgerEvaluation.AcceptedStatus(entry, count));
            } else {
                accepted.add(new LedgerEvaluation.AcceptedStatus(entry, count));
                ratchet.add(new LedgerEvaluation.AcceptedStatus(entry, count));
            }
        }

        for (AcceptedEntry unobserved : entriesByKey.values()) {
            ratchet.add(new LedgerEvaluation.AcceptedStatus(unobserved, 0L));
        }

        return new LedgerEvaluation(failures, attention, accepted, ratchet);
    }

    /**
     * Filters an evaluation's attention items down to those that gate.
     *
     * <p>An attention item gates unless its key has a ledger entry whose
     * per-entry mode is {@link LedgerMode#REPORT} — the onboarding
     * override. Unaccepted keys have no entry and therefore always
     * gate.</p>
     *
     * @param evaluation the evaluation to filter
     * @return the gating attention items, in evaluation order
     */
    public List<LedgerEvaluation.AttentionItem> gatingAttention(LedgerEvaluation evaluation) {
        Objects.requireNonNull(evaluation, "evaluation");
        Map<String, AcceptedEntry> entriesByKey = new LinkedHashMap<>();
        for (AcceptedEntry entry : entries) {
            entriesByKey.put(entry.key(), entry);
        }
        List<LedgerEvaluation.AttentionItem> gating = new ArrayList<>();
        Map<String, MeasureEntry> measuresByKey = new LinkedHashMap<>();
        for (MeasureEntry measure : measures) {
            measuresByKey.put(measure.key(), measure);
        }
        for (LedgerEvaluation.AttentionItem item : evaluation.attention()) {
            String measureKey = MeasureStatus.measureKey(item.key());
            if (measureKey != null) {
                MeasureEntry bound = measuresByKey.get(measureKey);
                if (bound == null || bound.entryMode() != LedgerMode.REPORT) {
                    gating.add(item);
                }
                continue;
            }
            AcceptedEntry entry = entriesByKey.get(item.key());
            if (entry == null || entry.entryMode() != LedgerMode.REPORT) {
                gating.add(item);
            }
        }
        return gating;
    }

    /**
     * Compares a session's measures against this ledger's bounds.
     *
     * @param measures what the session measured
     * @return one status per bound, in ledger order
     */
    public List<MeasureStatus> evaluateMeasures(Measures measures) {
        Objects.requireNonNull(measures, "measures");
        List<MeasureStatus> statuses = new ArrayList<>();
        for (MeasureEntry entry : this.measures) {
            statuses.add(new MeasureStatus(entry, measures.value(entry.key())));
        }
        return statuses;
    }

    /**
     * Returns the findings violated bounds raise, to be evaluated with
     * the session's other findings.
     *
     * @param statuses the bounds' statuses
     * @return one finding per violated bound, in status order
     */
    public static List<Finding> measureFindings(List<MeasureStatus> statuses) {
        List<Finding> findings = new ArrayList<>();
        for (MeasureStatus status : statuses) {
            Finding finding = status.finding();
            if (finding != null) {
                findings.add(finding);
            }
        }
        return findings;
    }
}
