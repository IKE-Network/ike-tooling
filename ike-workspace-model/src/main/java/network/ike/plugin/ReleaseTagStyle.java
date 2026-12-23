package network.ike.plugin;

import org.apache.maven.api.plugin.MojoException;

import java.io.File;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * How a repository names its release tags. IKE's own repositories carry
 * {@code v}-prefixed tags ({@code v160}); the repositories of the Komet
 * working set carry bare version tags ({@code 1.127.1}).
 *
 * <p>A repository keeps one style. The style governs the tags a release
 * writes and the tags read back as "the last release", for the goal that
 * releases one repository ({@code ike:release-publish}) as for the goals
 * that release a working set. When the two disagreed, a repository of a
 * bare-tagged working set that was released alone gained a {@code v} tag,
 * and the working set could no longer see that release.
 *
 * <p>Select it in the root POM of the repository, or of the working set:
 * {@code <ike.release.tagStyle>BARE</ike.release.tagStyle>}.
 */
public enum ReleaseTagStyle {

    /** IKE's own convention: {@code v160}, {@code v1.127.2}. */
    V_PREFIXED("v"),

    /** A version with no prefix: {@code 1.127.2}. */
    BARE("");

    /** The POM property, and goal parameter, that selects the style. */
    public static final String PROPERTY = "ike.release.tagStyle";

    private final String prefix;
    private final Pattern releaseTagPattern;

    ReleaseTagStyle(String prefix) {
        this.prefix = prefix;
        this.releaseTagPattern = Pattern.compile(
                "^" + Pattern.quote(prefix) + "\\d+(\\.\\d+)*$");
    }

    /**
     * The tag naming this release version in this style.
     *
     * @param version the release version, e.g. {@code 1.127.2}
     * @return the tag name, e.g. {@code v1.127.2} or {@code 1.127.2}
     */
    public String tagFor(String version) {
        return prefix + version;
    }

    /**
     * The version a tag in this style names, the inverse of
     * {@link #tagFor}.
     *
     * @param tag a tag for which {@link #isReleaseTag} is true
     * @return the version portion, with any prefix removed
     */
    public String versionOf(String tag) {
        return tag.startsWith(prefix) ? tag.substring(prefix.length()) : tag;
    }

    /**
     * The {@code git tag -l} glob selecting candidate release tags. It is
     * deliberately loose: a glob cannot express "digits and dots only", so
     * {@link #isReleaseTag} does the real filtering.
     *
     * @return the glob pattern
     */
    public String tagGlob() {
        return prefix + "[0-9]*";
    }

    /**
     * Whether a tag names a release in this style: the prefix followed by
     * a dotted run of digits and nothing else. {@code 1.43.0} is a
     * release; {@code 19-sep-2023-0542pm} beside it is not.
     *
     * @param tag the tag name to test
     * @return {@code true} when the tag names a release
     */
    public boolean isReleaseTag(String tag) {
        return tag != null && releaseTagPattern.matcher(tag.strip()).matches();
    }

    /**
     * The newest release tag of a repository in this style, by version.
     *
     * @param repository the repository's directory
     * @return the tag, or empty when there is none or the tags cannot be
     *         read
     */
    public Optional<String> latestIn(File repository) {
        return tagsIn(repository).stream()
                .filter(this::isReleaseTag)
                .max(Comparator.comparing(this::versionOf,
                        ReleaseTagStyle::compareVersions));
    }

    /**
     * The newest version a repository has released, whichever style its
     * tag has. For readers that look at a repository other than the one
     * being built, whose own POM property they do not have.
     *
     * @param repository the repository's directory
     * @return the version without a prefix, or empty when there is none or
     *         the tags cannot be read
     */
    public static Optional<String> latestVersionIn(File repository) {
        return latestTagIn(repository)
                .map(tag -> styleOf(tag).orElseThrow().versionOf(tag));
    }

    /**
     * The newest release tag of a repository, whichever style it has. When
     * both styles name the newest version, the {@code v}-prefixed tag is
     * returned.
     *
     * @param repository the repository's directory
     * @return the tag, or empty when there is none or the tags cannot be
     *         read
     */
    public static Optional<String> latestTagIn(File repository) {
        String newest = null;
        for (ReleaseTagStyle style : values()) {
            String candidate = style.latestIn(repository).orElse(null);
            if (candidate != null && (newest == null || compareVersions(
                    style.versionOf(candidate),
                    styleOf(newest).orElseThrow().versionOf(newest)) > 0)) {
                newest = candidate;
            }
        }
        return Optional.ofNullable(newest);
    }

    /**
     * Why a release in this style would break the repository's own
     * convention: most of its release tags have the other style. One stray
     * tag therefore neither hides the convention nor becomes it.
     *
     * @param repository the repository's directory
     * @return the explanation with its remedy, or empty when the style
     *         matches, or the repository has no releases to compare with
     */
    public Optional<String> conflictIn(File repository) {
        List<String> tags = tagsIn(repository);
        ReleaseTagStyle other = this == BARE ? V_PREFIXED : BARE;
        long mine = tags.stream().filter(this::isReleaseTag).count();
        long theirs = tags.stream().filter(other::isReleaseTag).count();
        if (theirs <= mine) {
            return Optional.empty();
        }
        return Optional.of("This release would be tagged like '"
                + tagFor("1") + "' (" + PROPERTY + "=" + name() + "), but "
                + theirs + " of this repository's " + (mine + theirs)
                + " release tags are like '" + other.tagFor("1")
                + "'. Set <" + PROPERTY + ">" + other.name() + "</" + PROPERTY
                + "> in the root POM's <properties>.");
    }

    private static Optional<ReleaseTagStyle> styleOf(String tag) {
        return Arrays.stream(values())
                .filter(style -> style.isReleaseTag(tag)).findFirst();
    }

    private static List<String> tagsIn(File repository) {
        try {
            String tags = ReleaseSupport.execCapture(repository,
                    "git", "tag", "-l");
            return tags == null ? List.of()
                    : tags.lines().map(String::strip).toList();
        } catch (MojoException e) {
            return List.of();
        }
    }

    private static int compareVersions(String left, String right) {
        String[] a = left.split("\\.");
        String[] b = right.split("\\.");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            BigInteger x = i < a.length ? new BigInteger(a[i]) : BigInteger.ZERO;
            BigInteger y = i < b.length ? new BigInteger(b[i]) : BigInteger.ZERO;
            if (!x.equals(y)) {
                return x.compareTo(y);
            }
        }
        return 0;
    }
}
