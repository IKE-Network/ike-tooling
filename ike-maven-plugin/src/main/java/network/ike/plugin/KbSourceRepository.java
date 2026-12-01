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

import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The repository a knowledge base's knowledge sources are read from: the one they were pinned
 * against when the project was created (IKE-Network/ike-issues#1413). The created POM names it, so
 * the build finds its knowledge sources whether or not a person's Maven settings add that
 * repository. Without it the draft pinned a knowledge source the build then could not find, on
 * every machine whose settings named no such repository.
 *
 * <p>A mirror in a person's settings can still take the repository's place, and a mirror that
 * serves other content will not have the knowledge sources. Which mirror Maven chooses is decided
 * here by Maven's own rules for {@code mirrorOf} (Guide to Mirror Settings): a mirror of exactly
 * this id first, then the first whose list matches; {@code *} matches every repository,
 * {@code external:*} every one not on localhost and not a file, {@code external:http:*} those of
 * them read over plain HTTP, and {@code !id} leaves a repository out.
 *
 * @param id     its id, which is also the {@code settings.xml} server whose login reaches it
 * @param url    its URL
 * @param mirror the mirror of the person's Maven settings that takes its place, as
 *               {@code id (url)}, or {@code null} when none does
 */
record KbSourceRepository(String id, String url, String mirror) {

    /**
     * The repository, with the mirror a person's settings put in its place, when they do.
     *
     * @param id      the repository's id
     * @param url     the repository's URL
     * @param mirrors the mirrors of the person's Maven settings, in the order they are declared
     * @return the repository
     */
    static KbSourceRepository of(String id, String url, List<Mirror> mirrors) {
        return new KbSourceRepository(id, url, mirror(id, url, mirrors)
                .map(mirror -> mirror.getId() + " (" + mirror.getUrl() + ")").orElse(null));
    }

    /**
     * The mirror Maven reads in place of a repository. A mirror at the repository's own URL is the
     * same place and is not reported.
     *
     * @param id      the repository's id
     * @param url     the repository's URL
     * @param mirrors the mirrors of the person's Maven settings, in the order they are declared
     * @return the mirror, or empty when the repository is read directly
     */
    static Optional<Mirror> mirror(String id, String url, List<Mirror> mirrors) {
        Optional<Mirror> chosen = mirrors.stream().filter(mirror -> id.equals(mirror.getMirrorOf())).findFirst()
                .or(() -> mirrors.stream().filter(mirror -> matches(id, url, mirror.getMirrorOf())).findFirst());
        return chosen.filter(mirror -> !samePlace(url, mirror.getUrl()));
    }

    /**
     * Whether a {@code mirrorOf} list takes a repository in.
     *
     * @param id       the repository's id
     * @param url      the repository's URL
     * @param mirrorOf the mirror's {@code mirrorOf}, or {@code null}
     * @return whether the mirror stands in for the repository
     */
    static boolean matches(String id, String url, String mirrorOf) {
        if (mirrorOf == null) {
            return false;
        }
        boolean matched = false;
        for (String entry : mirrorOf.split(",")) {
            String pattern = entry.strip();
            if (pattern.length() > 1 && pattern.startsWith("!")) {
                if (pattern.substring(1).equals(id)) {
                    return false;
                }
            } else if (pattern.equals(id)) {
                return true;
            } else if (pattern.equals("*")
                    || pattern.equals("external:*") && external(url)
                    || pattern.equals("external:http:*") && external(url) && scheme(url).equals("http")) {
                matched = true;
            }
        }
        return matched;
    }

    /**
     * What to tell the person when a mirror takes the repository's place.
     *
     * @return the note, or empty when the repository is read directly
     */
    Optional<String> mirrorNote() {
        return Optional.ofNullable(mirror).map(named -> "Your Maven settings read " + named + " in place of " + id
                + ". If the build cannot find a knowledge source, leave " + id + " out of that mirror: add !" + id
                + " to its mirrorOf.");
    }

    private static boolean external(String url) {
        try {
            URI uri = URI.create(url);
            String host = uri.getHost();
            return !"file".equals(scheme(url)) && !"localhost".equals(host) && !"127.0.0.1".equals(host);
        } catch (IllegalArgumentException malformed) {
            return false;
        }
    }

    private static String scheme(String url) {
        try {
            String scheme = URI.create(url).getScheme();
            return scheme == null ? "" : scheme.toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException malformed) {
            return "";
        }
    }

    private static boolean samePlace(String url, String other) {
        return other != null && withoutSlash(url).equalsIgnoreCase(withoutSlash(other));
    }

    private static String withoutSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
