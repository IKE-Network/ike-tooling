package network.ike.plugin;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link ReleaseTagStyle}, against real git repositories whose
 * tags are like those the IKE and Komet repositories carry.
 */
class ReleaseTagStyleTest {

    @TempDir
    Path tempDir;

    @Test
    void each_style_names_and_recognizes_its_own_tags() {
        assertThat(ReleaseTagStyle.V_PREFIXED.tagFor("160")).isEqualTo("v160");
        assertThat(ReleaseTagStyle.V_PREFIXED.versionOf("v160")).isEqualTo("160");
        assertThat(ReleaseTagStyle.V_PREFIXED.isReleaseTag("1.127.2")).isFalse();
        assertThat(ReleaseTagStyle.BARE.tagFor("1.127.2")).isEqualTo("1.127.2");
        assertThat(ReleaseTagStyle.BARE.isReleaseTag("v1.127.2")).isFalse();
        assertThat(ReleaseTagStyle.BARE.isReleaseTag("19-sep-2023-0542pm")).isFalse();
        assertThat(ReleaseTagStyle.BARE.isReleaseTag("checkpoint/main-20260812")).isFalse();
    }

    @Test
    void latest_is_by_version_and_ignores_lookalikes() throws Exception {
        File repo = repoWithTags("1.9.0", "1.43.0", "1.127.1",
                "19-sep-2023-0542pm", "v0.6.0");
        assertThat(ReleaseTagStyle.BARE.latestIn(repo)).contains("1.127.1");
        assertThat(ReleaseTagStyle.V_PREFIXED.latestIn(repo)).contains("v0.6.0");
        assertThat(ReleaseTagStyle.latestTagIn(repo)).contains("1.127.1");
    }

    @Test
    void latest_version_is_found_whichever_style_it_has() throws Exception {
        File repo = repoWithTags("4", "5", "v6");
        assertThat(ReleaseTagStyle.latestTagIn(repo)).contains("v6");
        assertThat(ReleaseTagStyle.latestVersionIn(repo)).contains("6");
    }

    @Test
    void the_other_style_conflicts_and_the_remedy_names_the_property()
            throws Exception {
        File repo = repoWithTags("1.0.1", "1.0.2");
        assertThat(ReleaseTagStyle.BARE.conflictIn(repo)).isEmpty();
        assertThat(ReleaseTagStyle.V_PREFIXED.conflictIn(repo)).get().asString()
                .contains("2 of this repository's 2 release tags")
                .contains("<ike.release.tagStyle>BARE</ike.release.tagStyle>");
    }

    @Test
    void one_stray_tag_does_not_become_the_convention() throws Exception {
        // The provider's history: 1 to 6 bare, and a stray v6.
        File repo = repoWithTags("1", "2", "3", "4", "5", "6", "v6");
        assertThat(ReleaseTagStyle.V_PREFIXED.conflictIn(repo)).isPresent();
        assertThat(ReleaseTagStyle.BARE.conflictIn(repo)).isEmpty();
    }

    @Test
    void a_first_release_may_choose_either_style() throws Exception {
        File repo = repoWithTags("checkpoint/main-20260812");
        for (ReleaseTagStyle style : ReleaseTagStyle.values()) {
            assertThat(style.conflictIn(repo)).isEmpty();
            assertThat(style.latestIn(repo)).isEmpty();
        }
        assertThat(ReleaseTagStyle.latestTagIn(repo)).isEmpty();
    }

    @Test
    void a_directory_that_is_not_a_repository_has_no_releases()
            throws Exception {
        File dir = Files.createDirectory(tempDir.resolve("plain")).toFile();
        assertThat(ReleaseTagStyle.latestVersionIn(dir)).isEmpty();
        assertThat(ReleaseTagStyle.V_PREFIXED.conflictIn(dir)).isEmpty();
    }

    private File repoWithTags(String... tags) throws Exception {
        File repo = Files.createDirectory(tempDir.resolve("repo")).toFile();
        git(repo, "init", "-q", "-b", "main");
        git(repo, "-c", "user.name=test", "-c", "user.email=test@example.invalid",
                "-c", "commit.gpgsign=false", "-c", "core.hooksPath=/dev/null",
                "commit", "-q", "--allow-empty", "-m", "initial");
        for (String tag : tags) {
            git(repo, "-c", "tag.gpgsign=false", "tag", tag);
        }
        return repo;
    }

    private static void git(File dir, String... args) throws Exception {
        String[] command = new String[args.length + 1];
        command[0] = "git";
        System.arraycopy(args, 0, command, 1, args.length);
        Process process = new ProcessBuilder(command).directory(dir)
                .inheritIO().start();
        assertThat(process.waitFor()).isZero();
    }
}
