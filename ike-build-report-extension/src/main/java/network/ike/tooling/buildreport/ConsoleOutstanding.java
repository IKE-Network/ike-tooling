package network.ike.tooling.buildreport;

import java.util.Objects;

/**
 * One entry in the ledger's {@code console: outstanding:} list: a kind of
 * console warning the project means to remove, and the issue that will
 * remove it.
 *
 * <p>The two console lists differ in what they promise. An
 * {@link ConsoleIgnore ignore} rule is for a warning that cannot
 * reasonably be removed, such as a JVM's notice about an incubating
 * module; its lines leave every count. An outstanding entry is for a
 * warning that can be removed and has not been yet; its lines still
 * count, and the receipt lists them under the entry's issue. A warning
 * on neither list is a new kind, and in {@code mode: gate} it fails the
 * build. The outstanding list only shrinks: an entry that matched
 * nothing in a session is reported, so it can be taken out.</p>
 *
 * <p>An entry matches by plain substring, as an ignore rule does, and
 * for the same reason: the text is copied from the receipt.</p>
 *
 * @param match  text a warning's message must contain to be covered
 * @param issue  the issue that will remove the warning, such as
 *               {@code IKE-Network/ike-issues#N}
 * @param reason what the warning is and how it is to be removed; may be empty
 */
public record ConsoleOutstanding(String match, String issue, String reason) {

    /**
     * Validates the entry.
     *
     * @param match  text a warning's message must contain to be covered
     * @param issue  the issue that will remove the warning
     * @param reason what the warning is; null becomes empty
     */
    public ConsoleOutstanding {
        Objects.requireNonNull(match, "match");
        if (match.isBlank()) {
            throw new IllegalArgumentException("an outstanding console entry needs non-blank match text");
        }
        if (issue == null || issue.isBlank()) {
            throw new IllegalArgumentException("an outstanding console entry needs the issue that will remove it: " + match);
        }
        reason = reason == null ? "" : reason;
    }

    /**
     * Says whether this entry covers a console message.
     *
     * @param item the consolidated message
     * @return true when the message's text contains {@link #match()}
     */
    public boolean covers(ConsoleMessages.Item item) {
        return item.message().contains(match);
    }
}
