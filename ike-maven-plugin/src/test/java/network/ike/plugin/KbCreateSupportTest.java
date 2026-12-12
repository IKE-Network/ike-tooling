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

import org.apache.maven.api.plugin.MojoException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The knowledge-base genesis mechanics against the real scaffold of ike-build-standards in
 * this reactor: its templates, its foundation parent, and its project scope applied to a
 * new folder.
 */
class KbCreateSupportTest {

    @Test
    @DisplayName("A failed Maven step says what Maven said, without color codes or Maven's closing advice")
    void failedMavenStepSaysWhy() {
        String red = "\u001B[31;1m";
        String plain = "\u001B[0m";
        List<String> said = List.of(
                "[INFO] Scanning for projects...",
                "[" + red + "ERROR" + plain + "] Failed to execute goal on project my-kb: " + red
                        + "Could not resolve dependencies for project network.ike.data:my-kb:pom:1-SNAPSHOT" + plain,
                "[" + red + "ERROR" + plain + "] " + red + "\tCould not find artifact network.ike.data:loinc-kb:zip:unreasoned-pb:1"
                        + " in nexus-all (https://repo/ike-public/)" + plain,
                "[" + red + "ERROR" + plain + "] " + plain + "-> [Help 1]",
                "[" + red + "ERROR" + plain + "] ",
                "[" + red + "ERROR" + plain + "] To see the full stack trace of the errors, re-run Maven with the '-e' switch",
                "[" + red + "ERROR" + plain + "] Re-run Maven using the '-X' switch to enable verbose output",
                "[" + red + "ERROR" + plain + "] For more information about the errors and possible solutions, please read the following articles:",
                "[" + red + "ERROR" + plain + "] [Help 1] http://cwiki.apache.org/confluence/display/MAVEN/DependencyResolutionException");

        assertThat(KbCreateSupport.failure(1, List.of("/work/my-kb/mvnw", "-B", "-q", "validate"), said).lines())
                .containsExactly(
                        "Step failed (exit 1): /work/my-kb/mvnw -B -q validate",
                        "  Failed to execute goal on project my-kb: Could not resolve dependencies for project"
                                + " network.ike.data:my-kb:pom:1-SNAPSHOT",
                        "  Could not find artifact network.ike.data:loinc-kb:zip:unreasoned-pb:1"
                                + " in nexus-all (https://repo/ike-public/)");
    }

    @Test
    @DisplayName("A failed step of another tool says its last lines, and one that said nothing says only that it failed")
    void failedStepSaysItsLastLines() {
        List<String> said = List.of("one", "two", "", "three", "four", "five", "six", "fatal: not a git repository");

        assertThat(KbCreateSupport.failure(128, List.of("git", "add", "."), said).lines())
                .containsExactly("Step failed (exit 128): git add .", "  two", "  three", "  four", "  five", "  six",
                        "  fatal: not a git repository");
        assertThat(KbCreateSupport.failure(2, List.of("git", "commit"), List.of())).isEqualTo("Step failed (exit 2): git commit");
    }

    @Test
    @DisplayName("A command that exits non-zero fails with what it wrote")
    void runFailsWithWhatTheCommandWrote(@TempDir Path temp) {
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();

        assertThatThrownBy(() -> KbCreateSupport.run(new TestLog(), temp, java, "--no-such-option-of-java"))
                .isInstanceOf(MojoException.class)
                .hasMessageStartingWith("Step failed (exit 1): " + java + " --no-such-option-of-java")
                .hasMessageContaining("--no-such-option-of-java" + System.lineSeparator() + "  ")
                .hasMessageContaining("Unrecognized option");
        assertThatCode(() -> KbCreateSupport.run(new TestLog(), temp, java, "-version")).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("The kb templates are read by their path within kb/")
    void readsTemplates() {
        Map<String, String> templates = KbCreateSupport.templates(KbCreatePlanTest.SCAFFOLD);
        assertThat(templates).containsKeys(KbCreatePlan.POM_TEMPLATE, "files/README.adoc", "files/rkb.xml", "files/gitkeep",
                "files/jvm.config", "fragments/property.xml", "fragments/dependency.xml", "fragments/input.xml",
                "fragments/assembly-plugins.xml", "fragments/source-plugins.xml",
                "fragments/rocks-execution.xml", "fragments/rocks-assembly-plugin.xml", "fragments/komet-profile.xml");
    }

    @Test
    @DisplayName("The parameter names before 282 are refused, each with the name that replaced it")
    void oldNamesRefused() {
        KbCreateParameters.refuseOldNames(null, null, null);
        assertThatThrownBy(() -> KbCreateParameters.refuseOldNames("a:b:zip:unreasoned-pb:1", null, "ike-restricted"))
                .isInstanceOf(MojoException.class)
                .hasMessage("-Dlayers is now -DknowledgeSources; -DlayerRepositoryId is now -DknowledgeSourceRepositoryId."
                        + " The knowledge sources were called layers before ike-maven-plugin 282.");
        assertThatThrownBy(() -> KbCreateParameters.refuseOldNames(null, "https://repo/", null))
                .hasMessageStartingWith("-DlayerRepository is now -DknowledgeSourceRepository.");
    }

    @Test
    @DisplayName("Every pom.xml a release reads in this repository is a Maven model")
    void everyPomTheReleaseReadsParses() {
        // ike:release-publish reads every pom.xml outside target and dot-directories as a Maven
        // model before it tags. A template named pom.xml with a token where XML allows none
        // stopped the release of 280 at that step (IKE-Network/ike-issues#1370).
        List<File> poms = ReleaseSupport.findPomFiles(Path.of("..").toAbsolutePath().normalize().toFile());

        assertThat(poms).as("the repository's own POMs and the scaffold's templates named pom.xml")
                .extracting(File::getName).isNotEmpty().containsOnly("pom.xml");
        assertThat(poms).as("the knowledge-base POM template is not one of them: it is no model until rendered")
                .noneMatch(pom -> pom.toPath().endsWith(Path.of("scaffold", "kb", "pom.xml")));
        assertThatCode(() -> SnapshotScanner.scanForSnapshotVersions(poms)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("A scaffold without kb/ templates is refused with the version hint")
    void refusesScaffoldWithoutTemplates(@TempDir Path temp) {
        assertThatThrownBy(() -> KbCreateSupport.templates(temp))
                .isInstanceOf(MojoException.class)
                .hasMessageContaining("versions must match");
    }

    @Test
    @DisplayName("The default parent is the scaffold's tested foundation parent")
    void foundationParent() {
        assertThat(KbCreateSupport.foundationParentVersion(KbCreatePlanTest.SCAFFOLD)).matches("\\d+");
    }

    @Test
    @DisplayName("The project scope lays down the wrapper, .mvn, .gitignore, CLAUDE.md, README.md and the lockfile,"
            + " and nothing in the user's home")
    void appliesProjectScope(@TempDir Path temp) throws Exception {
        Path project = Files.createDirectories(temp.resolve("my-kb"));
        Path home = Files.createDirectories(temp.resolve("home"));
        Files.writeString(project.resolve("pom.xml"), "<project/>\n");

        List<String> written = KbCreateSupport.applyProjectScaffold(KbCreatePlanTest.SCAFFOLD, project, home);

        assertThat(written).contains("mvnw", "mvnw.cmd", ".mvn/wrapper/maven-wrapper.properties",
                ".mvn/extensions.xml", ".mvn/maven.config", ".gitignore", "CLAUDE.md", "README.md",
                ".ike/scaffold.lock");
        assertThat(Files.isExecutable(project.resolve("mvnw"))).isTrue();
        assertThat(Files.readString(project.resolve(".mvn/wrapper/maven-wrapper.properties")))
                .contains("apache-maven-4")
                .contains("distributionUrl=https://nexus.tinkar.org/repository/ike-public/org/apache/maven/")
                .doesNotContain("repo.maven.apache.org");
        assertThat(Files.readString(project.resolve(".ike/scaffold.lock"))).contains("mvnw");
        assertThat(home).isEmptyDirectory();
    }

    @Test
    @DisplayName("Files are written under the folder; a folder holding a project is refused")
    void writesAndRefuses(@TempDir Path temp) throws Exception {
        Path project = temp.resolve("my-kb");
        Files.createDirectories(project);
        Files.writeString(project.resolve("mvnw"), "#!/bin/sh\n");
        KbCreatePublishMojo.refuseExisting(project);

        List<String> written = KbCreatePublishMojo.write(project, Map.of(
                "pom.xml", "<project/>\n", "src/assembly/rkb.xml", "<assembly/>\n"));

        assertThat(written).containsExactlyInAnyOrder("pom.xml", "src/assembly/rkb.xml");
        assertThat(project.resolve("src/assembly/rkb.xml")).hasContent("<assembly/>");
        assertThatThrownBy(() -> KbCreatePublishMojo.refuseExisting(project))
                .isInstanceOf(MojoException.class)
                .hasMessageContaining("runs once");
        Path withGit = Files.createDirectories(temp.resolve("other-kb/.git")).getParent();
        assertThatThrownBy(() -> KbCreatePublishMojo.refuseExisting(withGit)).isInstanceOf(MojoException.class);
    }
}
