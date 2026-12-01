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

import org.apache.maven.api.settings.Mirror;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Which mirror of a person's Maven settings is read in place of the repository a knowledge base's
 * knowledge sources are in, by Maven's rules for {@code mirrorOf}, on real settings mirrors.
 */
class KbSourceRepositoryTest {

    private static final String ID = "ike-restricted";

    private static final String URL = "https://nexus.example/repository/ike-restricted/";

    private static Mirror mirror(String id, String url, String mirrorOf) {
        return Mirror.newBuilder().id(id).url(url).mirrorOf(mirrorOf).build();
    }

    @Test
    @DisplayName("mirrorOf: *, external:*, external:http:*, an id, and !id that leaves a repository out")
    void mirrorOfRules() {
        assertThat(KbSourceRepository.matches(ID, URL, "*")).isTrue();
        assertThat(KbSourceRepository.matches(ID, URL, ID)).isTrue();
        assertThat(KbSourceRepository.matches(ID, URL, "central, " + ID)).isTrue();
        assertThat(KbSourceRepository.matches(ID, URL, "central,other")).isFalse();
        assertThat(KbSourceRepository.matches(ID, URL, null)).isFalse();

        assertThat(KbSourceRepository.matches(ID, URL, "external:*")).isTrue();
        assertThat(KbSourceRepository.matches(ID, "http://localhost:8081/repository/ike-restricted/", "external:*")).isFalse();
        assertThat(KbSourceRepository.matches(ID, "http://127.0.0.1:8081/repository/ike-restricted/", "external:*")).isFalse();
        assertThat(KbSourceRepository.matches(ID, "file:///repositories/ike-restricted/", "external:*")).isFalse();

        assertThat(KbSourceRepository.matches(ID, URL, "external:http:*")).as("read over HTTPS").isFalse();
        assertThat(KbSourceRepository.matches(ID, "http://nexus.example/repository/ike-restricted/", "external:http:*")).isTrue();

        assertThat(KbSourceRepository.matches(ID, URL, "external:*,!private-assets,!" + ID)).isFalse();
        assertThat(KbSourceRepository.matches(ID, URL, "!" + ID + ",*")).as("left out wherever it is listed").isFalse();
        assertThat(KbSourceRepository.matches(ID, URL, "external:*,!private-assets")).isTrue();
    }

    @Test
    @DisplayName("Maven reads a mirror of exactly this id first, then the first whose list takes the repository in")
    void whichMirror() {
        Mirror all = mirror("nexus-all", "https://nexus.example/repository/ike-public/", "external:*,!private-assets");
        Mirror own = mirror("restricted-copy", "https://copy.example/ike-restricted/", ID);
        Mirror later = mirror("later", "https://later.example/", "*");

        assertThat(KbSourceRepository.mirror(ID, URL, List.of(all, later))).containsSame(all);
        assertThat(KbSourceRepository.mirror(ID, URL, List.of(later, all))).containsSame(later);
        assertThat(KbSourceRepository.mirror(ID, URL, List.of(all, own))).as("its own mirror wins").containsSame(own);
        assertThat(KbSourceRepository.mirror(ID, URL, List.of())).isEmpty();
        assertThat(KbSourceRepository.mirror(ID, URL,
                List.of(mirror("nexus-all", "https://nexus.example/repository/ike-public/", "external:*,!private-assets,!" + ID))))
                .as("the settings that leave it out").isEmpty();
    }

    @Test
    @DisplayName("A mirror at the repository's own address is the same place, and is not reported")
    void mirrorAtTheSameAddress() {
        Mirror same = mirror("same", "https://nexus.example/repository/ike-restricted", "*");

        assertThat(KbSourceRepository.mirror(ID, URL, List.of(same))).isEmpty();
        assertThat(KbSourceRepository.of(ID, URL, List.of(same)).mirrorNote()).isEmpty();
    }

    @Test
    @DisplayName("The repository says which mirror is read in its place, and what to change")
    void note() {
        Mirror all = mirror("nexus-all", "https://nexus.example/repository/ike-public/", "external:*,!private-assets");

        KbSourceRepository mirrored = KbSourceRepository.of(ID, URL, List.of(all));
        assertThat(mirrored).isEqualTo(new KbSourceRepository(ID, URL, "nexus-all (https://nexus.example/repository/ike-public/)"));
        assertThat(mirrored.mirrorNote()).contains("Your Maven settings read nexus-all"
                + " (https://nexus.example/repository/ike-public/) in place of ike-restricted."
                + " If the build cannot find a knowledge source, leave ike-restricted out of that mirror:"
                + " add !ike-restricted to its mirrorOf.");

        KbSourceRepository direct = KbSourceRepository.of(ID, URL, List.of());
        assertThat(direct).isEqualTo(new KbSourceRepository(ID, URL, null));
        assertThat(direct.mirrorNote()).isEmpty();
    }
}
