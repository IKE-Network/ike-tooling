package network.ike.plugin;

import network.ike.plugin.support.GoalRef;
import network.ike.support.enums.ConstantBackedEnum;
import org.apache.maven.api.plugin.Mojo;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Compile-time identity for every {@code ike:*} goal in this plugin. Each
 * value wraps the bare goal name, the mojo class that implements it, and
 * a short human description. Draft/publish siblings expose each other
 * through {@link #pair()}.
 *
 * <p>Parallels {@code network.ike.plugin.ws.WsGoal} in the ws plugin.
 * Callers that invoke ike goals from Java — for subprocess exec, for
 * report identification, for javadoc examples that survive a rename —
 * should reference these enum values rather than string literals.
 *
 * <p>Implements {@link ConstantBackedEnum}: each constant is paired with
 * a {@code public static final String NAME_*} mirror, and class-load
 * verification keeps the two in lockstep. The mirror is a constant
 * expression, so the {@code @Mojo(name = IkeGoal.NAME_*)} annotation can
 * reference the enum as its single source of truth.
 *
 * <p>See issues #166 and #453.
 */
public enum IkeGoal implements GoalRef, ConstantBackedEnum {

    /** {@code ike:adoc-union} — unpack every declared topic library into one union per repository (#1342). */
    ADOC_UNION(IkeGoal.NAME_ADOC_UNION, AdocUnionMojo.class,
            "Unpack every topic library the module declares (classifier adoc, "
                    + "type zip) into one AsciiDoc union per repository at "
                    + "<root>/target/generated-sources/adoc, linking reactor members, "
                    + "refusing two libraries that ship one package, and failing "
                    + "the build for an {adoc} include nothing declared ships, with "
                    + "the dependency block to add (ike-issues#1342)."),
    /** {@code ike:build-report-ratchet-draft} — preview downward ledger tightening. */
    BUILD_REPORT_RATCHET_DRAFT(IkeGoal.NAME_BUILD_REPORT_RATCHET_DRAFT,
            BuildReportRatchetDraftMojo.class,
            "Preview tightening the build-report acceptance ledger "
                    + "(.mvn/build-report.yaml) against the latest session's "
                    + "observations sidecar. Downward only — accepting new or "
                    + "grown findings stays a human edit (ike-issues#989)."),
    /** {@code ike:build-report-ratchet-publish} — apply downward ledger tightening. */
    BUILD_REPORT_RATCHET_PUBLISH(IkeGoal.NAME_BUILD_REPORT_RATCHET_PUBLISH,
            BuildReportRatchetPublishMojo.class,
            "Tighten the build-report acceptance ledger to the latest "
                    + "session's observations and rewrite it canonically. "
                    + "Counts only move down; entries reaching 0 remain as "
                    + "documented tripwires (ike-issues#989)."),
    /** {@code ike:cascade-export} — export the release cascade topology for CI. */
    CASCADE_EXPORT(IkeGoal.NAME_CASCADE_EXPORT, IkeCascadeExportMojo.class,
            "Export the foundation release cascade topology as JSON "
                    + "or .properties so a CI meta-runner can generate "
                    + "build-chain edges from release-cascade.yaml "
                    + "instead of hand-wiring them."),
    /** {@code ike:central-stage} — finalize a Central staging dir: prune + swap generated BOMs (#966). */
    CENTRAL_STAGE(IkeGoal.NAME_CENTRAL_STAGE, CentralStageMojo.class,
            "Finalize a Maven Central staging directory: prune "
                    + "-build.pom artifacts and swap generated BOMs "
                    + "over their staged stubs, re-signing and "
                    + "verifying (#853/#966). Invoked version-pinned "
                    + "by the async Central deploy sentinel script."),
    /** {@code ike:central-status} — report async Maven Central deploy state (#484). */
    CENTRAL_STATUS(IkeGoal.NAME_CENTRAL_STATUS, CentralStatusMojo.class,
            "Report the status of asynchronous Maven Central deploys "
                    + "spawned by ike:release-publish "
                    + "-Dike.deploy.central.async=true. Walks the "
                    + "sentinel cache (~/.cache/ike-release/) and "
                    + "reports state, attempts, and log paths."),
    /** {@code ike:codesign-natives} — sign macOS native binaries in a runtime image. */
    CODESIGN_NATIVES(IkeGoal.NAME_CODESIGN_NATIVES, CodesignNativesMojo.class,
            "Sign macOS native libraries and executables inside a runtime image."),
    /** {@code ike:codesign-pkg} — sign a {@code .pkg} installer with Developer ID. */
    CODESIGN_PKG(IkeGoal.NAME_CODESIGN_PKG, CodesignPkgMojo.class,
            "Sign a .pkg installer with a Developer ID Installer certificate."),
    /** {@code ike:env} — print runtime environment / terminal diagnostics. */
    ENV(IkeGoal.NAME_ENV, IkeEnvMojo.class,
            "Print runtime environment diagnostics — terminal/console "
                    + "capability, stdin, and relevant system properties. "
                    + "Run from both IntelliJ's Maven tool window and the "
                    + "Terminal tool window to compare (ike-issues#385)."),
    /** {@code ike:generate-bom} — generate the auto-managed BOM. */
    GENERATE_BOM(IkeGoal.NAME_GENERATE_BOM, GenerateBomMojo.class,
            "Generate the auto-managed BOM from the current dependencyManagement."),
    /** {@code ike:heal-snapshot-metadata} — repair a snapshot's inconsistent metadata before deploy (#1160). */
    HEAL_SNAPSHOT_METADATA(IkeGoal.NAME_HEAL_SNAPSHOT_METADATA, HealSnapshotMetadataMojo.class,
            "Before a snapshot deploy, rewrite the checksum files Maven reads "
                    + "beside the version's maven-metadata.xml on the deploy "
                    + "target when they disagree with it, so the deploy is "
                    + "not refused (Nexus metadata-rebuild fault, "
                    + "IKE-Network/ike-issues#1107)."),
    /** {@code ike:help} — list {@code ike:*} goals from the plugin descriptor. */
    HELP(IkeGoal.NAME_HELP, IkeHelpMojo.class,
            "List ike:* goals discovered from the plugin descriptor."),
    /** {@code ike:inject-breadcrumb} — inject breadcrumbs into rendered HTML. */
    INJECT_BREADCRUMB(IkeGoal.NAME_INJECT_BREADCRUMB, InjectBreadcrumbMojo.class,
            "Inject breadcrumb navigation into rendered HTML."),
    /** {@code ike:inject-javadoc-theme} — overlay the IKE green stylesheet on generated Javadoc apidocs. */
    INJECT_JAVADOC_THEME(IkeGoal.NAME_INJECT_JAVADOC_THEME,
            InjectJavadocThemeMojo.class,
            "Overlay the IKE green stylesheet onto generated Javadoc apidocs."),
    /** {@code ike:jpackage-props} — emit jpackage properties from reactor config. */
    JPACKAGE_PROPS(IkeGoal.NAME_JPACKAGE_PROPS, JpackagePropsMojo.class,
            "Emit jpackage properties files from reactor configuration."),
    /** {@code ike:knowledge-bindings} — generate a knowledge set's bindings class. */
    KNOWLEDGE_BINDINGS(IkeGoal.NAME_KNOWLEDGE_BINDINGS, KnowledgeBindingsMojo.class,
            "Generate the bindings class for a ledger-form knowledge set: "
                    + "discovers the project's KnowledgeSetSource on its dependency "
                    + "classpath, composes it, writes the TinkarTerm-idiom "
                    + "constants class into generated-sources, and registers "
                    + "the source root (ike-issues#824)."),
    /** {@code ike:schema-import} — import an XML Schema as a ledger section, a node catalog. */
    SCHEMA_IMPORT(IkeGoal.NAME_SCHEMA_IMPORT, SchemaImportMojo.class,
            "Import an XML Schema as a ledger section, a node catalog: one concept per "
                    + "named type with the schema's documentation as its definition "
                    + "and the extension base as its is-a, one per argument position, "
                    + "schema primitive, and enumerated value, plus a type-position "
                    + "pattern; first used for HL7's ELM (ike-issues#1104)."),
    /** {@code ike:knowledge-export} — export a knowledge set as a standalone protobuf. */
    KNOWLEDGE_EXPORT(IkeGoal.NAME_KNOWLEDGE_EXPORT, KnowledgeExportMojo.class,
            "Export a ledger-form knowledge set as a full standalone protobuf "
                    + "artifact: composes the project's KnowledgeSetSource, "
                    + "replays into a fresh ephemeral store, exports the store, "
                    + "and attaches the file under a declared classifier — "
                    + "unreasoned-pb by default; changeset is reserved for "
                    + "genuine deltas (ike-issues#824, #933)."),
    /** {@code ike:knowledge-attach} — attach knowledge artifacts under another reactor GAV. */
    KNOWLEDGE_ATTACH(IkeGoal.NAME_KNOWLEDGE_ATTACH, KnowledgeAttachMojo.class,
            "Attach produced knowledge artifacts to another reactor project — "
                    + "typically the aggregator, so a set's released coordinate "
                    + "reads <aggregator>:<v>:{unreasoned-pb|reasoned-pb} even "
                    + "though a subproject produced the files; pair with "
                    + "deployAtEnd/installAtEnd so late attachments publish "
                    + "(ike-issues#933)."),
    /** {@code ike:knowledge-verify} — round-trip verify a knowledge artifact in a pristine store. */
    KNOWLEDGE_VERIFY(IkeGoal.NAME_KNOWLEDGE_VERIFY, KnowledgeVerifyMojo.class,
            "Verify a knowledge artifact in a pristine store: load it exactly "
                    + "as a consumer's import would (manifest and count-equality "
                    + "checks intact) over its declared base, optionally sweep "
                    + "every reference for resolution, and fail the build on any "
                    + "error finding (ike-issues#951)."),
    /** {@code ike:kb-assemble} — assemble a knowledge base from ordered artifacts. */
    KB_ASSEMBLE(IkeGoal.NAME_KB_ASSEMBLE, KbAssembleMojo.class,
            "Assemble a knowledge base from ordered knowledge artifacts — "
                    + "base data plus change sets into a store, classified by "
                    + "default — and optionally install it into a data-source "
                    + "directory a knowledge browser reads (ike-issues#848)."),
    /** {@code ike:changeset-inspect} — report what a change set is made of. */
    CHANGESET_INSPECT(IkeGoal.NAME_CHANGESET_INSPECT, ChangeSetInspectMojo.class,
            "Report what a change set is made of, without a store: its format "
                    + "version, its entries, its records by kind and pattern, its "
                    + "component table, and how its references are written "
                    + "(ike-issues#1275)."),
    /** {@code ike:changeset-verify} — check a change set against its format. */
    CHANGESET_VERIFY(IkeGoal.NAME_CHANGESET_VERIFY, ChangeSetVerifyMojo.class,
            "Check a change set against its format and fail the build on any "
                    + "error: the manifest, the component table, every entry's "
                    + "count and SHA-256, the ids and references of every record "
                    + "(ike-issues#1275)."),
    /** {@code ike:changeset-expand} — rewrite a format-3 change set with references by UUID. */
    CHANGESET_EXPAND(IkeGoal.NAME_CHANGESET_EXPAND, ChangeSetExpandMojo.class,
            "Rewrite a format-3 change set in the format-2 layout, every "
                    + "reference by UUID, for a reader that knows no sequences "
                    + "(ike-issues#1275)."),
    /** {@code ike:changeset-compact} — rewrite an older change set in format 3. */
    CHANGESET_COMPACT(IkeGoal.NAME_CHANGESET_COMPACT, ChangeSetCompactMojo.class,
            "Rewrite a format-1 or format-2 change set in format 3: a component "
                    + "table, one entry per pattern, references by sequence "
                    + "(ike-issues#1275)."),
    /** {@code ike:changeset-merge} — merge a directory of change sets into one. */
    CHANGESET_MERGE(IkeGoal.NAME_CHANGESET_MERGE, ChangeSetMergeMojo.class,
            "Merge a directory of change sets into one: each verified, all loaded "
                    + "together so an entity in several keeps every version, written in "
                    + "format 3 and attached as the changeset classifier (ike-issues#1293)."),
    /** {@code ike:changeset-harvest} — harvest an installed knowledge base's captured change sets. */
    CHANGESET_HARVEST(IkeGoal.NAME_CHANGESET_HARVEST, ChangeSetHarvestMojo.class,
            "Copy the change sets a browser captured in an installed knowledge base "
                    + "into the project before it is rebuilt, parking those with no "
                    + "content in the extension's modules (ike-issues#1293)."),
    /** {@code ike:starter-set-create-draft} — preview a new starter-set project. */
    STARTER_SET_CREATE_DRAFT(IkeGoal.NAME_STARTER_SET_CREATE_DRAFT, StarterSetCreateDraftMojo.class,
            "Preview the genesis of a new starter-set project: the derived name "
                    + "family, the semantic tag, the UUID posture, the file list, "
                    + "and next-step commands. Side-effect-free (ike-issues#866)."),
    /** {@code ike:starter-set-create-publish} — create a new starter-set project. */
    STARTER_SET_CREATE_PUBLISH(IkeGoal.NAME_STARTER_SET_CREATE_PUBLISH, StarterSetCreatePublishMojo.class,
            "Genesis of a new starter-set project: mint the set's permanent "
                    + "identity, materialize the five-module family from the "
                    + "standards templates, bootstrap-commit, and verify the "
                    + "generated project builds green (ike-issues#866)."),
    /** {@code ike:kb-create-draft} — preview a new knowledge-base project. */
    KB_CREATE_DRAFT(IkeGoal.NAME_KB_CREATE_DRAFT, KbCreateDraftMojo.class,
            "Preview a new knowledge-base project: its coordinates, every knowledge source "
                    + "pinned to the exact deploy it is built from, whether a Rocks "
                    + "store is built and why, the heap, and the files publish would "
                    + "write. Reads the repository; writes nothing (ike-issues#1370)."),
    /** {@code ike:kb-create-publish} — create a new knowledge-base project. */
    KB_CREATE_PUBLISH(IkeGoal.NAME_KB_CREATE_PUBLISH, KbCreatePublishMojo.class,
            "Create a new knowledge-base project: a Maven 4 project from the "
                    + "standards templates with its knowledge sources pinned, the standards "
                    + "scaffold applied, a local git repository with one commit and "
                    + "no remote, validated with ./mvnw validate (ike-issues#1370)."),
    /** {@code ike:kb-remote-draft} — preview giving a project its remote. */
    KB_REMOTE_DRAFT(IkeGoal.NAME_KB_REMOTE_DRAFT, KbRemoteDraftMojo.class,
            "Preview giving a knowledge-base project its remote: whether the remote "
                    + "answers and is empty, origin, each <scm> URL of pom.xml before "
                    + "and after, and the push. Asks the remote for its branches; "
                    + "changes nothing (ike-issues#1370)."),
    /** {@code ike:kb-remote-publish} — give a project its remote. */
    KB_REMOTE_PUBLISH(IkeGoal.NAME_KB_REMOTE_PUBLISH, KbRemotePublishMojo.class,
            "Give a knowledge-base project its remote: set origin, replace the "
                    + "file: URLs in the <scm> of pom.xml and commit it, replace "
                    + "repo: in a working set's workspace.yaml, and push the branch "
                    + "(ike-issues#1370)."),
    /** {@code ike:notarize} — submit a {@code .pkg}/{@code .app} to Apple notary. */
    NOTARIZE(IkeGoal.NAME_NOTARIZE, NotarizeMojo.class,
            "Submit a .pkg or .app to Apple notary service and staple the ticket."),
    /** {@code ike:release-draft} — preview releasing the current project. */
    RELEASE_DRAFT(IkeGoal.NAME_RELEASE_DRAFT, ReleaseDraftMojo.class,
            "Preview releasing the current project."),
    /** {@code ike:release-publish} — release the current project (tag + publish). */
    RELEASE_PUBLISH(IkeGoal.NAME_RELEASE_PUBLISH, ReleasePublishMojo.class,
            "Release the current project (tag + publish)."),
    /** {@code ike:release-cascade} — release the whole foundation cascade in order. */
    RELEASE_CASCADE(IkeGoal.NAME_RELEASE_CASCADE, IkeReleaseCascadeMojo.class,
            "Walk the decentralized release cascade assembled from "
                    + "the per-project release-cascade.yaml manifests "
                    + "and run ike:release-publish on every foundation "
                    + "repo that has unreleased changes, in topological "
                    + "order."),
    /** {@code ike:release-changelog} — render a release changelog for CI notifications (#699). */
    RELEASE_CHANGELOG(IkeGoal.NAME_RELEASE_CHANGELOG, IkeReleaseChangelogMojo.class,
            "Render a 'What's changed' changelog from the commits in a "
                    + "release range — machinery filtered, each entry "
                    + "annotated with its full owner/repo#N issue refs — "
                    + "for a CI release notification to consume."),
    /** {@code ike:rename} — rename output files to a canonical pattern. */
    RENAME(IkeGoal.NAME_RENAME, RenameMojo.class,
            "Rename output files to a canonical pattern."),
    /** {@code ike:built-with} — generate a Built With page from the SBOM and a curated supplement (#336). */
    BUILT_WITH(IkeGoal.NAME_BUILT_WITH, BuiltWithMojo.class,
            "Generate a curated Built-With page from the CycloneDX "
                    + "SBOM and an optional project-wide supplement "
                    + "YAML. Replaces the legacy 'Third-Party Notices' "
                    + "naming with a friendlier scannable label and "
                    + "supports per-module rendering by walking up "
                    + "the filesystem to find the reactor's "
                    + "supplement.yaml."),
    /** {@code ike:render-sbom-viewer} — generate dependencies.adoc from the CycloneDX SBOM (#341). */
    RENDER_SBOM_VIEWER(IkeGoal.NAME_RENDER_SBOM_VIEWER, RenderSbomViewerMojo.class,
            "Generate a Web-friendly dependencies.adoc page from "
                    + "the CycloneDX SBOM with a sortable component "
                    + "table. Maven Site renders it to "
                    + "dependencies.html, replacing the auto-"
                    + "generated dependency report."),
    /** {@code ike:render-spdx-licenses} — generate licenses.adoc from the CycloneDX SBOM (#335). */
    RENDER_SPDX_LICENSES(IkeGoal.NAME_RENDER_SPDX_LICENSES, RenderSpdxLicensesMojo.class,
            "Generate an SPDX-grouped licenses.adoc page from the "
                    + "CycloneDX SBOM. Maven Site renders it to "
                    + "licenses.html with the project skin chrome."),
    /** {@code ike:scaffold-draft} — preview ike-build-standards scaffold changes. */
    SCAFFOLD_DRAFT(IkeGoal.NAME_SCAFFOLD_DRAFT, ScaffoldDraftMojo.class,
            "Preview what ike:scaffold-publish would apply from the "
                    + "ike-build-standards scaffold."),
    /** {@code ike:scaffold-publish} — apply the scaffold to disk. */
    SCAFFOLD_PUBLISH(IkeGoal.NAME_SCAFFOLD_PUBLISH, ScaffoldPublishMojo.class,
            "Apply the ike-build-standards scaffold to disk and "
                    + "update per-project and per-user lockfiles."),
    /** {@code ike:scaffold-revert} — undo a previous scaffold-publish. */
    SCAFFOLD_REVERT(IkeGoal.NAME_SCAFFOLD_REVERT, ScaffoldRevertMojo.class,
            "Undo a previous ike:scaffold-publish, leaving "
                    + "user-edited files alone."),
    /** {@code ike:announce-draft} — preview a Zulip announcement (#1016). */
    ANNOUNCE_DRAFT(IkeGoal.NAME_ANNOUNCE_DRAFT, IkeAnnounceDraftMojo.class,
            "Preview an announcement to a Zulip stream: print the "
                    + "destination and the exact message without posting."),
    /** {@code ike:announce-publish} — post a Zulip announcement (#1016). */
    ANNOUNCE_PUBLISH(IkeGoal.NAME_ANNOUNCE_PUBLISH, IkeAnnouncePublishMojo.class,
            "Post an announcement to a Zulip stream. Credentials come "
                    + "from ZULIP_BOT_EMAIL / ZULIP_BOT_TOKEN in the "
                    + "environment, so the same goal runs locally and on CI."),
    /** {@code ike:site-draft} — report deployed-site drift (#398). */
    SITE_DRAFT(IkeGoal.NAME_SITE_DRAFT, IkeSiteDraftMojo.class,
            "Report drift in deployed-site state — version on "
                    + "server vs current project version, landing-page "
                    + "registration status — with copy-paste opt-out "
                    + "commands inline."),
    /** {@code ike:site-publish} — apply deployed-site convergence (#398). */
    SITE_PUBLISH(IkeGoal.NAME_SITE_PUBLISH, IkeSitePublishMojo.class,
            "Deploy the current version to gh-pages and update the "
                    + "IKE Network landing page registration. Flags: "
                    + "-DupdateSite=false, -DupdateRegistration=false, "
                    + "-Dsite=removed (uninstall: deregister + cleanup)."),
    /** {@code ike:unpack-zip} — unpack a zip artifact into a target directory. */
    UNPACK_ZIP(IkeGoal.NAME_UNPACK_ZIP, UnpackZipMojo.class,
            "Unpack a zip artifact into a target directory."),
    /** {@code ike:verify-release-published} — verify all post-release publication targets (#374). */
    VERIFY_RELEASE_PUBLISHED(IkeGoal.NAME_VERIFY_RELEASE_PUBLISHED,
            VerifyReleasePublishedMojo.class,
            "Verify all post-release publication targets are "
                    + "reachable for the current project + version: "
                    + "site (current/versioned/latest), org-site "
                    + "landing, Nexus artifact, GitHub release tag. "
                    + "Read-only; exits non-zero on any failure.");

    // ── Mirror constants (ConstantBackedEnum) ───────────────────
    // One public static final String per constant, named NAME_<CONSTANT>.
    // These are the constant expressions referenced by @Mojo(name = ...)
    // and by each enum constant's constructor call above (a forward
    // reference to a constant variable, permitted by JLS 8.3.3).
    // ConstantBackedEnum.verify() — run from the static initializer
    // below — fails class-load if any constant and its mirror drift.

    /** Mirror for {@link #ADOC_UNION}. */
    public static final String NAME_ADOC_UNION = "adoc-union";
    /** Mirror for {@link #BUILD_REPORT_RATCHET_DRAFT}. */
    public static final String NAME_BUILD_REPORT_RATCHET_DRAFT = "build-report-ratchet-draft";
    /** Mirror for {@link #BUILD_REPORT_RATCHET_PUBLISH}. */
    public static final String NAME_BUILD_REPORT_RATCHET_PUBLISH = "build-report-ratchet-publish";
    /** Mirror for {@link #CASCADE_EXPORT}. */
    public static final String NAME_CASCADE_EXPORT = "cascade-export";
    /** Mirror for {@link #CENTRAL_STAGE}. */
    public static final String NAME_CENTRAL_STAGE = "central-stage";
    /** Mirror for {@link #CENTRAL_STATUS}. */
    public static final String NAME_CENTRAL_STATUS = "central-status";
    /** Mirror for {@link #CODESIGN_NATIVES}. */
    public static final String NAME_CODESIGN_NATIVES = "codesign-natives";
    /** Mirror for {@link #CODESIGN_PKG}. */
    public static final String NAME_CODESIGN_PKG = "codesign-pkg";
    /** Mirror for {@link #ENV}. */
    public static final String NAME_ENV = "env";
    /** Mirror for {@link #GENERATE_BOM}. */
    public static final String NAME_GENERATE_BOM = "generate-bom";
    /** Mirror for {@link #HEAL_SNAPSHOT_METADATA}. */
    public static final String NAME_HEAL_SNAPSHOT_METADATA = "heal-snapshot-metadata";
    /** Mirror for {@link #HELP}. */
    public static final String NAME_HELP = "help";
    /** Mirror for {@link #INJECT_BREADCRUMB}. */
    public static final String NAME_INJECT_BREADCRUMB = "inject-breadcrumb";
    /** Mirror for {@link #INJECT_JAVADOC_THEME}. */
    public static final String NAME_INJECT_JAVADOC_THEME = "inject-javadoc-theme";
    /** Mirror for {@link #JPACKAGE_PROPS}. */
    public static final String NAME_JPACKAGE_PROPS = "jpackage-props";
    /** Mirror for {@link #KNOWLEDGE_BINDINGS}. */
    public static final String NAME_KNOWLEDGE_BINDINGS = "knowledge-bindings";
    /** Mirror for {@link #KNOWLEDGE_EXPORT}. */
    public static final String NAME_KNOWLEDGE_EXPORT = "knowledge-export";
    /** The goal name of {@link #SCHEMA_IMPORT}. */
    public static final String NAME_SCHEMA_IMPORT = "schema-import";

    /** The {@code knowledge-attach} goal name. */
    public static final String NAME_KNOWLEDGE_ATTACH = "knowledge-attach";

    /** The {@code knowledge-verify} goal name. */
    public static final String NAME_KNOWLEDGE_VERIFY = "knowledge-verify";

    /** Mirror for {@link #KB_ASSEMBLE}. */
    public static final String NAME_KB_ASSEMBLE = "kb-assemble";

    /** Mirror for {@link #CHANGESET_INSPECT}. */
    public static final String NAME_CHANGESET_INSPECT = "changeset-inspect";
    /** Mirror for {@link #CHANGESET_VERIFY}. */
    public static final String NAME_CHANGESET_VERIFY = "changeset-verify";
    /** Mirror for {@link #CHANGESET_EXPAND}. */
    public static final String NAME_CHANGESET_EXPAND = "changeset-expand";
    /** Mirror for {@link #CHANGESET_COMPACT}. */
    public static final String NAME_CHANGESET_COMPACT = "changeset-compact";
    /** Mirror for {@link #CHANGESET_MERGE}. */
    public static final String NAME_CHANGESET_MERGE = "changeset-merge";
    /** Mirror for {@link #CHANGESET_HARVEST}. */
    public static final String NAME_CHANGESET_HARVEST = "changeset-harvest";

    /** Mirror for {@link #STARTER_SET_CREATE_DRAFT}. */
    public static final String NAME_STARTER_SET_CREATE_DRAFT = "starter-set-create-draft";

    /** Mirror for {@link #STARTER_SET_CREATE_PUBLISH}. */
    public static final String NAME_STARTER_SET_CREATE_PUBLISH = "starter-set-create-publish";

    /** Mirror for {@link #KB_CREATE_DRAFT}. */
    public static final String NAME_KB_CREATE_DRAFT = "kb-create-draft";

    /** Mirror for {@link #KB_CREATE_PUBLISH}. */
    public static final String NAME_KB_CREATE_PUBLISH = "kb-create-publish";

    /** Mirror for {@link #KB_REMOTE_DRAFT}. */
    public static final String NAME_KB_REMOTE_DRAFT = "kb-remote-draft";

    /** Mirror for {@link #KB_REMOTE_PUBLISH}. */
    public static final String NAME_KB_REMOTE_PUBLISH = "kb-remote-publish";
    /** Mirror for {@link #NOTARIZE}. */
    public static final String NAME_NOTARIZE = "notarize";
    /** Mirror for {@link #RELEASE_DRAFT}. */
    public static final String NAME_RELEASE_DRAFT = "release-draft";
    /** Mirror for {@link #RELEASE_PUBLISH}. */
    public static final String NAME_RELEASE_PUBLISH = "release-publish";
    /** Mirror for {@link #RELEASE_CASCADE}. */
    public static final String NAME_RELEASE_CASCADE = "release-cascade";
    /** Mirror for {@link #RELEASE_CHANGELOG}. */
    public static final String NAME_RELEASE_CHANGELOG = "release-changelog";
    /** Mirror for {@link #RENAME}. */
    public static final String NAME_RENAME = "rename";
    /** Mirror for {@link #BUILT_WITH}. */
    public static final String NAME_BUILT_WITH = "built-with";
    /** Mirror for {@link #RENDER_SBOM_VIEWER}. */
    public static final String NAME_RENDER_SBOM_VIEWER = "render-sbom-viewer";
    /** Mirror for {@link #RENDER_SPDX_LICENSES}. */
    public static final String NAME_RENDER_SPDX_LICENSES = "render-spdx-licenses";
    /** Mirror for {@link #SCAFFOLD_DRAFT}. */
    public static final String NAME_SCAFFOLD_DRAFT = "scaffold-draft";
    /** Mirror for {@link #SCAFFOLD_PUBLISH}. */
    public static final String NAME_SCAFFOLD_PUBLISH = "scaffold-publish";
    /** Mirror for {@link #SCAFFOLD_REVERT}. */
    public static final String NAME_SCAFFOLD_REVERT = "scaffold-revert";
    /** Goal name for {@link #ANNOUNCE_DRAFT}. */
    public static final String NAME_ANNOUNCE_DRAFT = "announce-draft";
    /** Goal name for {@link #ANNOUNCE_PUBLISH}. */
    public static final String NAME_ANNOUNCE_PUBLISH = "announce-publish";
    /** Goal name for {@link #SITE_DRAFT}. */
/** Mirror for {@link #SITE_DRAFT}. */
    public static final String NAME_SITE_DRAFT = "site-draft";
    /** Mirror for {@link #SITE_PUBLISH}. */
    public static final String NAME_SITE_PUBLISH = "site-publish";
    /** Mirror for {@link #UNPACK_ZIP}. */
    public static final String NAME_UNPACK_ZIP = "unpack-zip";
    /** Mirror for {@link #VERIFY_RELEASE_PUBLISHED}. */
    public static final String NAME_VERIFY_RELEASE_PUBLISHED = "verify-release-published";

    /** Shared {@code ike:} prefix for all goals in this plugin. */
    public static final String PLUGIN_PREFIX = "ike";

    private static final String DRAFT_SUFFIX = "-draft";
    private static final String PUBLISH_SUFFIX = "-publish";

    /** Reverse lookup by bare goal name; also a duplicate-literal guard. */
    private static final Map<String, IkeGoal> BY_NAME;

    static {
        // Class-load guard: every constant must have a matching NAME_*
        // mirror whose value is the kebab-case form of the constant
        // name. A drift here makes IkeGoal unloadable rather than
        // letting a stale @Mojo name reach plugin.xml.
        ConstantBackedEnum.verify(IkeGoal.class,
                ConstantBackedEnum.defaultPrefix(),
                (g, v) -> v.equals(
                        g.name().toLowerCase(Locale.ROOT).replace('_', '-')));
        BY_NAME = ConstantBackedEnum.index(IkeGoal.class);
    }

    private final String goalName;
    private final Class<? extends Mojo> mojoClass;
    private final String description;

    IkeGoal(String goalName,
            Class<? extends Mojo> mojoClass,
            String description) {
        this.goalName = goalName;
        this.mojoClass = mojoClass;
        this.description = description;
    }

    /**
     * The bare goal name as it appears in {@code @Mojo(name = ...)}.
     *
     * @return the bare goal name
     */
    @Override
    public String goalName() {
        return goalName;
    }

    /**
     * The String literal carried by this constant — the bare goal name.
     * Satisfies {@link ConstantBackedEnum}.
     *
     * @return the bare goal name
     */
    @Override
    public String literalName() {
        return goalName;
    }

    /**
     * The {@code ike} plugin prefix — shared by every goal in this enum.
     *
     * @return {@link #PLUGIN_PREFIX}
     */
    @Override
    public String pluginPrefix() {
        return PLUGIN_PREFIX;
    }

    /**
     * The fully-qualified goal invocation, e.g. {@code "ike:release-publish"}.
     *
     * @return the fully-qualified goal invocation
     */
    @Override
    public String qualified() {
        return PLUGIN_PREFIX + ":" + goalName;
    }

    /**
     * The mojo class that implements this goal.
     *
     * @return the mojo class
     */
    public Class<? extends Mojo> mojoClass() {
        return mojoClass;
    }

    /**
     * One-line human description of what this goal does.
     *
     * @return the human description
     */
    @Override
    public String description() {
        return description;
    }

    /**
     * True if this is the {@code -draft} counterpart of a draft/publish pair.
     *
     * @return {@code true} when this goal is a draft variant
     */
    public boolean isDraft() {
        return goalName.endsWith(DRAFT_SUFFIX);
    }

    /**
     * True if this is the {@code -publish} counterpart of a draft/publish pair.
     *
     * @return {@code true} when this goal is a publish variant
     */
    public boolean isPublish() {
        return goalName.endsWith(PUBLISH_SUFFIX);
    }

    /**
     * The paired draft/publish sibling, if this goal belongs to a pair.
     *
     * @return the sibling goal, or empty if this goal is a singleton
     */
    public Optional<IkeGoal> pair() {
        if (isDraft()) {
            return byName(stripSuffix(goalName, DRAFT_SUFFIX) + PUBLISH_SUFFIX);
        }
        if (isPublish()) {
            return byName(stripSuffix(goalName, PUBLISH_SUFFIX) + DRAFT_SUFFIX);
        }
        return Optional.empty();
    }

    /**
     * Look up a goal by its bare name (e.g. {@code "release-publish"}).
     *
     * @param goalName the bare goal name, without the {@code ike:} prefix
     * @return the matching goal, or empty if none
     */
    public static Optional<IkeGoal> byName(String goalName) {
        return Optional.ofNullable(BY_NAME.get(goalName));
    }

    private static String stripSuffix(String s, String suffix) {
        return s.substring(0, s.length() - suffix.length());
    }
}
