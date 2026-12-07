# IKE Documentation Project Standards

## Parent Selection

All IKE projects inherit from `ike-parent` (the standard parent POM
in `network.ike.platform`). It provides Java 25 build conventions,
GPG signing via Bouncy Castle, JaCoCo, the AsciiDoc documentation
pipeline, and dependency version management for the IKE ecosystem.
There is no separate `java-parent`.

## Module shapes

`ike-parent`'s `doc-pipeline` profile auto-activates on
`<file><exists>src/docs/asciidoc</exists></file>`. The activation
is path-conditional, *not* packaging-conditional, so the same
mechanism handles three coherent module shapes:

| Module type | Packaging | Primary artifact | `adoc` classifier | Render classifiers |
|---|---|---|---|---|
| Doc-only (assembly, brief, topics) | `pom` | none | yes | yes (when renderers active) |
| Hybrid (Java + reference docs)     | `jar` | jar  | yes | yes (when renderers active) |
| Pure code (no `src/docs/asciidoc/`) | `jar` | jar  | no  | no |

The `adoc` classifier is the canonical *source* payload: a zip that
mirrors `src/docs/asciidoc/`, laid out as packages, with the generated
`META-INF/ike/<group>/<artifact>/` area beside them, attached via
`maven-assembly-plugin`. See "AsciiDoc packages" below. The
renderer classifiers (`prince`, `fop`, `xep`, `pdf-default`,
`html-single`, etc.) are the canonical *rendered* payloads. Consumers
depend on whichever shape they need.

## Packaging

For **doc-only** modules use `<packaging>pom</packaging>`. The
`adoc` classifier is the deliverable; there is no primary artifact
to ship.

```xml
<packaging>pom</packaging>
```

For **hybrid** modules (Java module that also ships reference docs)
keep `<packaging>jar</packaging>`. The jar is the primary; the
`adoc` classifier attaches on top.

```xml
<packaging>jar</packaging>
```

Do **not** use `<packaging>jar</packaging>` for doc-only modules —
it produces an empty primary jar alongside the classifier, which is
the kind of inconsistent shape we deliberately avoid.

Do **not** use `<packaging>ike-doc</packaging>` — this custom
packaging type was retired in `IKE-Network/ike-issues#321`. It
forced `ike-doc-maven-plugin` and `ike-maven-plugin` to be loaded as
build extensions (`<extensions>true</extensions>`), which in turn
forced their `<version>` to be a literal everywhere they were
declared, which broke property-based version maintenance across the
release cascade. It also produced a primary `.zip` that no consumer
actually referenced — every dependency in the workspace was on the
`adoc` (formerly `asciidoc`) classifier attachment.

## Required Directory Structure

Minimum for a documentation project:

```
my-project/
├── pom.xml
└── src/
    └── docs/
        └── asciidoc/
            └── index.adoc
```

Optional additions:

```
src/docs/asciidoc/
├── index.adoc              # Master document
├── chapters/               # Modular chapter includes
│   ├── intro.adoc
│   └── architecture.adoc
└── .mermaid-config.json    # Mermaid diagram config (legacy; prefer PlantUML/GraphViz)
```

## Document Attributes

Standard attributes for the master document (`index.adoc`):

```asciidoc
= Document Title
:author: IKE Network
:revnumber: {project-version}
:revdate: {docdate}
:doctype: book
:toc: left
:toclevels: 3
:sectnums:
:icons: font
:source-highlighter: coderay
:experimental:
```

## Diagram Conventions

All diagrams are rendered server-side via Kroki. No local CLI tools needed.

- **PlantUML** (preferred): Standard `@startuml`/`@enduml` syntax. Clean SVG across all renderers.
- **GraphViz** (preferred): Standard `digraph`/`graph` syntax. Clean SVG across all renderers.
- **Mermaid** (discouraged): SVG uses `<foreignObject>`, which breaks in Prawn, WeasyPrint,
  and partially in FOP. Use only for HTML-only output or diagram types without PlantUML
  equivalents (Gantt, pie). If used, set `htmlLabels: false` in `.mermaid-config.json`.
- **Kroki server**: Default `https://kroki.komet.sh`, override with `-Dkroki.server.url=...`

For editorial guidance on **when** to include a diagram, **which engine** to
choose, style conventions, and renderer compatibility details, see `IKE-DIAGRAMS.md`.

## Koncept Macro Usage

Reference formally identified terminology with `k:Name[]`:

```asciidoc
The Koncept k:DiabetesMellitus[] is a metabolic disorder.
```

Koncept definitions are provided via YAML files in the
`koncept-asciidoc-extension` module.

## Theme Customization

The default IKE theme is provided by `ike-doc-resources` and unpacked
automatically. To override:

1. Create `src/theme/ike-default-theme.yml` in your project
2. Add to `<properties>` in your POM:

```xml
<asciidoc.theme.directory>${project.basedir}/src/theme</asciidoc.theme.directory>
```

## Build Commands

`ike-parent` turns three renderers on by default: HTML, self-contained
HTML and the Prince PDF, plus the `pdf-default` copy of the Prince PDF
(`ike.skip.html`, `ike.skip.html-single`, `ike.skip.prince` and
`ike.skip.pdf-default` are `false`; `ike.pdf.default` is `prince`). The
other PDF renderers are off until asked for. A default build therefore
needs Prince installed: the `prince` executable on `PATH`, or
`-Dprince.executable=/path/to/prince`. Where it is missing the build
fails with `Renderer executable not found: prince`.

```bash
# Default: HTML, self-contained HTML and the Prince PDF (needs Prince):
mvn clean verify

# HTML only, on a machine without Prince:
mvn clean verify -Dike.skip.prince=true -Dike.skip.pdf-default=true

# Add a PDF renderer:
mvn clean verify -Dike.pdf.prawn
mvn clean verify -Dike.pdf.fop
mvn clean verify -Dike.pdf.ah
mvn clean verify -Dike.pdf.weasyprint
mvn clean verify -Dike.pdf.xep

# Several renderers:
mvn clean verify -Dike.pdf.prawn -Dike.pdf.fop
```

A project whose collaborators may lack Prince can make the switch
automatic: a root-POM profile activated by
`<file><missing>/usr/local/bin/prince</missing></file>` that sets the
two skip properties renders HTML only on those machines and leaves a
machine with Prince unchanged (ike-lab-unlv/ike-lab-proposals does this).

### Renderer Prerequisites

| Renderer | Runs | Needs on the machine |
|----------|------|----------------------|
| HTML, HTML-Single | in the JVM (AsciidoctorJ) | nothing |
| Prawn | in the JVM (asciidoctorj-pdf) | Ghostscript. The pipeline sets `optimize`, and asciidoctor-pdf's optimizer looks for `gs` at `$GS`, then at `/usr/local/bin/gs` on macOS, never on `PATH`. Homebrew on Apple Silicon: `brew install ghostscript` and `export GS=/opt/homebrew/bin/gs`. |
| FOP | in the JVM (dependency added by the `pdf-fop` profile) | nothing |
| Prince | external | `prince` (`prince.executable`); commercial license |
| AH | external | `AHFCmd` (`antennahouse.executable`); commercial license |
| WeasyPrint | external | `weasyprint` |
| XEP | external | XEP under `xep.home` (default `/Library/Java/xep`); commercial license |

## Output Locations

| Format | Directory |
|--------|-----------|
| HTML | `target/generated-docs/html/` |
| Self-contained HTML | `target/generated-docs/html-single/` |
| Prawn PDF | `target/generated-docs/pdf-prawn/` |
| FOP PDF | `target/generated-docs/pdf-fop/` |
| Prince PDF | `target/generated-docs/pdf-prince/` |
| AH PDF | `target/generated-docs/pdf-ah/` |
| WeasyPrint PDF | `target/generated-docs/pdf-weasyprint/` |
| XEP PDF | `target/generated-docs/pdf-xep/` |
| Default PDF copy | `target/generated-docs/pdf/` |

## Renderer Capabilities

The pipeline supports 6 PDF renderers and 2 HTML outputs. Each uses a
different Asciidoctor backend and rendering pipeline, which determines
what features are available.

### Renderer Overview

| Renderer | Backend | Pipeline | License |
|----------|---------|----------|---------|
| HTML | html5 | AsciiDoc → HTML | Free |
| HTML-Single | html5 | AsciiDoc → HTML (data-URI) | Free |
| Prawn | pdf | AsciiDoc → PDF (direct) | Free |
| FOP | docbook5 | AsciiDoc → DocBook → XSL-FO → PDF | Free |
| Prince | html5 | AsciiDoc → HTML → PDF | Commercial |
| AH | html5 | AsciiDoc → HTML → PDF | Commercial |
| WeasyPrint | html5 | AsciiDoc → HTML → PDF | Free |
| XEP | docbook5 | AsciiDoc → DocBook → XSL-FO → PDF | Commercial |

### Feature Support by Backend

Not all AsciiDoc features work identically across backends. The
Asciidoctor backend determines what is available.

| Feature | html5 | pdf (Prawn) | docbook5 |
|---------|:-----:|:-----------:|:--------:|
| `[index]` catalog | No | Yes | Yes |
| `indexterm:[]` captured | Anchors only | Full index | Full index |
| Koncept badges | SVG | Text-only | DocBook phrase |
| Glossary (Postprocessor) | Yes | No (crashes) | Yes |
| SVG diagrams (Kroki) | Full | PNG fallback | Full (with fixes) |
| Table of contents | Yes | Yes | Yes |
| Cross-references | Yes | Yes | Yes |
| Source highlighting | Rouge | Rouge | N/A (XSL-FO) |

**Renderers grouped by backend:**

- **html5**: HTML, HTML-Single, Prince, AH, WeasyPrint
- **pdf**: Prawn
- **docbook5**: FOP, XEP

### Known Limitations

**Index generation** — The `[index]` macro only produces a back-of-book
index with the `pdf` (Prawn) and `docbook5` (FOP/XEP) backends. The
`html5` backend captures `indexterm:[]` macros as hidden anchors but
does not generate the index catalog. This affects all HTML-based
renderers (HTML, Prince, AH, WeasyPrint). Use conditional inclusion
in assembly files:

```asciidoc
ifdef::backend-pdf,backend-docbook5[]
[index]
== Index
endif::[]
```

**Koncept badges** — The `k:Name[]` inline macro renders differently
per backend:
- html5: clickable SVG pill badges linking to glossary
- pdf (Prawn): text-only `K Label` (Prawn's HTML parser cannot render SVG)
- docbook5: `<phrase role="koncept">` styled by ike-fo.xsl

**Glossary Postprocessor** — Cannot be registered via SPI because it
crashes the Prawn backend (JRuby `PostprocessorProxy` TypeError).
`idoc:asciidoc` registers it, with `EmptyParagraphPostprocessor`, in an
extension group for each output except the Prawn PDF, and unregisters
the group when that output is written.

**FOP SVG rendering** — Apache FOP uses Batik for SVG, which has
several limitations. The pipeline includes automated fixes (svgo +
antrun) for: missing `<rect>` dimensions, `orient="auto-start-reverse"`
on markers, `alignment-baseline="central"` (SVG2), and `fill:rgba()`
values. FOP also requires the `-r` (relaxed validation) flag.

**WeasyPrint SVG** — Cannot render `<foreignObject>` in SVGs, so
Mermaid diagrams use PNG format instead of SVG.

**Prawn SVG** — The `prawn-svg` library drops `<foreignObject>` from
Mermaid SVGs. Diagrams use PNG format instead of SVG.

## Creating a Standalone Doc Project

For a doc project in its own repository (outside the IKE reactor):

1. Ensure these artifacts are deployed to a shared repository:
   - `network.ike:ike-parent`
   - `network.ike:ike-doc-resources`
   - `network.ike:ike-build-standards`
   - `network.ike:minimal-fonts`
   - `network.ike:koncept-asciidoc-extension`

2. Use the POM template from `doc-example/README.md`

3. The `ike-doc-resources` JAR is unpacked automatically by `ike-parent`'s
   `maven-dependency-plugin` configuration — no `../` paths needed.

## Multi-Assembly Projects

When a project produces multiple documents (e.g., a compendium, an
architecture guide, and a developer guide), use a **topic library +
assembly module** pattern. Each assembly produces an independent PDF
artifact in one reactor build.

### Topic Library (`topics/`)

Every doc multi-module project has a module named `topics/` with
artifact ID `topics`. The group ID carries project uniqueness. See
`IKE-INGEST.md` for the full standard project structure.

- **Directory**: always `topics/`
- **ArtifactId**: always `topics`
- **Packaging**: `pom` (no primary artifact; the `adoc` classifier
  is the deliverable)
- **Source**: `src/docs/asciidoc/<group>/<domain>/<topic>.adoc`. The
  first directory under the root is the owning group written as one
  dotted segment, `network.ike.lab`, and the next is the topic's
  domain, `dev`. The all-topics preview `index.adoc` and any shared
  images are in a package the library owns for itself, of kind
  `library`, such as `network.ike.lab/lab/index.adoc`.
- **Artifact**: publishes the `adoc` classifier ZIP, which mirrors the
  source root and adds the generated `META-INF/ike/<group>/<artifact>/`
  area (auto-attached by the inherited `doc-pipeline` profile)
- Does NOT render PDF — that is the assembly module's job

### AsciiDoc packages

An include line names a piece of knowledge, never the artifact that
ships it. A library therefore lays its root out as packages, the way a
jar ships Java packages, and its Maven coordinates name the artifact
and nothing in a content path.

- **The package is the domain.** A package is `<group>/<domain>`:
  `network.ike.lab/dev/gitflow-overview.adoc` is two levels under the
  root, and the group is one dotted segment, not one directory per
  label. A topic's id already begins with its domain,
  `dev-gitflow-overview`, so the topic's directory equals the prefix of
  its id. A library whose group ends in its only domain uses the group
  directory itself as the package: the ANF kompendium's topics are
  `network.ike.kompendium.anf/determine-topic.adoc`.
- **Images are beside the topics that use them**, in an `images`
  directory inside the package, and referenced as
  `{adoc}/network.ike.lab/dev/images/flow.svg`. There is no shared
  `images` directory at the root.
- **The `library` package.** The preview index and any shared images
  are rendered content, not metadata, so they are in a package the
  library owns for itself, of kind `library`, and never under
  `META-INF`.
- **The manifest.** The build generates
  `META-INF/ike/<group>/<artifact>/manifest.yaml` from the pom and the
  tree; nobody writes it by hand. It lists the coordinates, every
  package shipped with its kind, `topics` or `library`, and the path of
  the registry. The registry and the term index are beside it. Keyed
  by coordinates, the area cannot collide in the union, a tool lists the
  libraries present by listing it, and an editor never reads it. No
  group begins with `META-INF`, so the reserved name cannot be a
  package.
- **Ownership.** A validate-phase lint requires every package a library
  ships to begin with the library's own group, unless the pom declares
  another prefix on purpose; a topic's directory to equal its id's
  domain prefix; and the root to hold nothing but group directories and
  `META-INF`.
- **Exclusivity.** `ike:adoc-union` reads every library's manifest and
  refuses to continue when two libraries ship one package, naming both
  artifacts. A package has one owner.

The legacy layout, `src/docs/asciidoc/topics/<domain>/<topic>.adoc`,
keeps building until the last consumer has migrated: a library is
built with the package layout when its pom sets
`ike.adoc.layout=packages`, and a consumer unpacks a legacy ZIP as
before only with `-Dike.adoc.legacy=true`. Design topic
`dev-adoc-packages` in `ike-lab-documents`; IKE-Network/ike-issues#1340.

**POM template** (topic library):

```xml
<project xmlns="http://maven.apache.org/POM/4.1.0" ...>
    <modelVersion>4.1.0</modelVersion>
    <parent>
        <groupId>network.ike.platform</groupId>
        <artifactId>ike-parent</artifactId>
        <version>26</version>
        <relativePath/>
    </parent>
    <groupId>com.example</groupId>
    <artifactId>topics</artifactId>
    <packaging>pom</packaging>
    <version>1.0.0-SNAPSHOT</version>

    <name>Topics</name>

    <dependencies>
        <dependency>
            <groupId>network.ike.docs</groupId>
            <artifactId>minimal-fonts</artifactId>
        </dependency>
    </dependencies>
</project>
```

The `<build>` block is empty by design — every plugin needed for
the doc pipeline is in `ike-parent`'s `<pluginManagement>` and
auto-activates via the path-conditional `doc-pipeline` profile, whose
`asciidoc` execution of `idoc:asciidoc` (ike-doc-maven-plugin) writes
every output. Re-declaring `maven-dependency-plugin` or
`ike-doc-maven-plugin` in the module POM is redundant.

A document that needs attributes of its own gives them to that
execution by its id, `asciidoc`; they join the attributes `ike-parent`
gives it:

```xml
<build>
    <plugins>
        <plugin>
            <groupId>network.ike.docs</groupId>
            <artifactId>ike-doc-maven-plugin</artifactId>
            <executions>
                <execution>
                    <id>asciidoc</id>
                    <configuration>
                        <attributes>
                            <koncept-glossary-all/>
                        </attributes>
                    </configuration>
                </execution>
            </executions>
        </plugin>
    </plugins>
</build>
```

`asciidoctor-maven-plugin` no longer runs in the profile (ike-parent
235, IKE-Network/ike-issues#1440): attributes or extensions given to it
reach no conversion.

### Assembly Module

An assembly module composes topics from one or more topic libraries
into a single document:

- **Packaging**: `pom`
- **Source**: `src/docs/asciidoc/` with the assembly `.adoc` file
- **Dependencies**: one or more topic library `adoc`-classified ZIPs
- **Unpack**: `ike-parent` runs `ike:adoc-union` at `generate-sources`,
  which unpacks every `adoc`-classified ZIP the module declares into one
  union per repository, `<reactor root>/target/generated-sources/adoc/`.
  A library that is a module of the same reactor is linked into the
  union from its source tree, not copied, so an edit reached through an
  include changes the real source.
- **Includes**: `include::{adoc}/<group>/<domain>/<topic>.adoc[]`

**POM template** (assembly module):

```xml
<project xmlns="http://maven.apache.org/POM/4.1.0" ...>
    <modelVersion>4.1.0</modelVersion>
    <parent>
        <groupId>network.ike.platform</groupId>
        <artifactId>ike-parent</artifactId>
        <version>26</version>
        <relativePath/>
    </parent>
    <groupId>com.example</groupId>
    <artifactId>my-compendium</artifactId>
    <packaging>pom</packaging>
    <version>1.0.0-SNAPSHOT</version>

    <properties>
        <pdf.source.document>compendium</pdf.source.document>
    </properties>

    <dependencies>
        <dependency>
            <groupId>com.example</groupId>
            <artifactId>topics</artifactId>
            <version>1.0.0-SNAPSHOT</version>
            <classifier>adoc</classifier>
            <type>zip</type>
        </dependency>
        <dependency>
            <groupId>network.ike.docs</groupId>
            <artifactId>minimal-fonts</artifactId>
        </dependency>
    </dependencies>
</project>
```

Hybrid modules (Java code that also ships reference docs) follow
the same dependency pattern but keep `<packaging>jar</packaging>`
and add Java sources under `src/main/java/`. The `adoc` classifier
auto-attaches whenever `src/docs/asciidoc/` exists; the jar primary
is unchanged.

### Include Path Resolution

In assembly `.adoc` files, use the `{adoc}` attribute, which `ike-parent`
sets to the union, followed by the topic's package path:

```asciidoc
== Developer Guide
include::{adoc}/network.ike.lab/dev/overview.adoc[leveloffset=+2]
```

The include is a plain Asciidoctor path under one attribute, and the
path after the attribute is the same in the source tree, in the ZIP and
in the union. The line therefore resolves to the same file in IntelliJ,
in Visual Studio Code, in the Maven build and in Komet, with nothing
added, and it stays the same when a domain moves to another library.

The `leveloffset` value depends on the containing heading level — see
`IKE-ASCIIDOC-FRAGMENT.md` for the full table. Since all IKE assemblies
use `:doctype: book` with `==` chapter headings, topic includes under a
chapter need `leveloffset=+2` (not `+1`).

`{topics}` is a deprecated alias of `{adoc}`, set to the same directory
while the last consumers migrate, and the lint reports it. An include of
the old form, `include::{topics}/topics/<domain>/<topic>.adoc[]`,
resolves only while the library still ships the legacy layout and the
module builds with `-Dike.adoc.legacy=true`. `{generated}` names the
parent of the union and is retired once nothing uses it.

A library an include needs is declared by the module, as a
`<dependency>` with classifier `adoc` and type `zip`. When an include
names a path no declared library ships, `ike:adoc-union` fails the
build and prints the exact `<dependency>` block to add, found from the
manifests already in the union and then from the local repository by
the group prefix of the path. Nothing is fetched: the path names a
package and never a version, and the build does not guess one.

### IDE Preview with `.asciidoctorconfig`

One `.asciidoctorconfig` at the repository root points the attribute at
the union, so IntelliJ and VS Code resolve includes in every module of
the repository without a Maven build after the first:

```
:adoc: {asciidoctorconfigdir}/target/generated-sources/adoc
:topics: {asciidoctorconfigdir}/target/generated-sources/adoc
```

The union is three levels under the root on purpose. IntelliJ registers
every immediate subfolder of `target/generated-sources` as a generated
source root, which is what indexes the unpacked copy for anchor
resolution and navigation into an included file. A union at
`target/adoc` would build and preview and would silently lose both.

After one `mvn generate-sources`, the IDE resolves all includes, shows
previews, and provides file completion. The per-module
`.asciidoctorconfig` setting `:generated:` is the legacy form and goes
when the module migrates.

### Aggregator POM

The top-level POM uses `pom` packaging and lists subprojects:

```xml
<project xmlns="http://maven.apache.org/POM/4.1.0" ...>
    <modelVersion>4.1.0</modelVersion>
    <groupId>com.example</groupId>
    <artifactId>my-documents</artifactId>
    <version>1.0.0-SNAPSHOT</version>
    <packaging>pom</packaging>

    <subprojects>
        <subproject>topics</subproject>
        <subproject>my-compendium</subproject>
        <subproject>my-guide</subproject>
    </subprojects>
</project>
```

### Build Commands

```bash
# IDE setup (unpack dependencies for preview):
mvn generate-sources

# All assemblies: HTML, self-contained HTML and the Prince PDF (needs Prince):
mvn clean verify

# All assemblies, HTML only (no Prince):
mvn clean verify -Dike.skip.prince=true -Dike.skip.pdf-default=true

# All assemblies with the Prawn PDF as well:
mvn clean verify -Dike.pdf.prawn

# Single assembly with the Prawn PDF:
mvn clean verify -pl my-compendium -am -Dike.pdf.prawn
```

On a fresh clone `mvn generate-sources` is enough for the IDE: a topic
library that is a module of the same reactor is linked into the union
from its source tree, so the assembly modules do not wait for its ZIP.
A library from another repository is resolved from the repository as
any dependency is.

### Cross-Project Composition

An assembly pulls from any number of topic libraries across
repositories with the one attribute, because no two libraries ship one
package:

```asciidoc
include::{adoc}/network.ike.lab/arch/design-lineage.adoc[leveloffset=+1]
include::{adoc}/network.ike.clinical/clinical/workflow.adoc[leveloffset=+1]
```

Each library is one `<dependency>` with classifier `adoc` and type
`zip`. Nothing in an include line names the library, so a domain can
move from one library to another and every include line stays the same.

## Doc-Diff Review Packets (`idoc:diff`)

`mvn idoc:diff` generates and renders a review packet: every changed AsciiDoc
fragment between two refs (or a ref and the working tree), marked inline with
`[.diff-ins]`/`[.diff-del]` roles and composed into a book with a cover
summary, Record of Changes, Change Glossary, Change Index, registry delta, and
assembly scaffolding diffs. Both sides render through the *current* toolchain —
the diff is of knowledge, never of the renderer.

### Subproject granularity

The goal works at the Maven subproject level and adapts to the module it runs
in:

- **Topics-library module** (its source root holds `topics/`): the corpus
  packet — every changed fragment, the full registry delta including each
  assembly's membership changes. The registry on each side is generated from
  the `:topic-*:` headers on that side, as `idoc:topic-registry` would; no
  hand-kept registry file is read.
- **Assembly module**: the *projection* of the corpus diff onto this assembly —
  changed topics intersected with the topics its `include::` lines name
  (assembly id defaults to the artifactId; override with
  `-Dike.diff.assemblyId`), plus the module's own master-file scaffolding diff
  and a membership delta for just this assembly. Topics deleted in range are
  reported by the membership delta rather than projected.
- **Aggregator**: fans out — a packet for every subproject able to generate
  one; modules with no doc source skip silently.

### Invocations

```bash
mvn idoc:diff                                    # HEAD vs working tree
mvn idoc:diff -Dike.diff.from=v1.2.3             # tag vs working tree
mvn idoc:diff -Dike.diff.from=A -Dike.diff.to=B  # any two commits
```

`ike.diff.to` accepts the `WORKTREE` pseudo-ref (the default). Useful
switches:

| Property | Default | Purpose |
|---|---|---|
| `ike.diff.topics` | *(unset)* | Comma-separated topic ids — restrict the packet to a share-scoped excerpt. For a scope you reuse, register a small assembly instead and let the projection do it permanently. |
| `ike.diff.title` | `Documentation Review Packet` | Title of the generated packet document. |
| `ike.diff.stamps` | `true` | Stamp each change boundary with its provenance coordinate as a reusable endnote; auto-suppressed when the whole packet carries a single stamp, which is then stated on the cover. |
| `ike.diff.render` | `true` | `false` generates packet sources without the HTML/PDF renders. |

Outputs land under `target/doc-diff/`: `asciidoc/` (the generated packet
sources), `html/`, and `pdf/`.

### Authoring `changes.yaml`

A change is a named, first-class entity: id, title, one-line description,
issue refs, and the files it touches. The manifest is looked up beside the
module POM first, then at the repository work-tree root; an authored file
always wins over derivation.

```yaml
changes:
  - id: chg-asg-sweep
    title: "ASG, not AST"
    description: >
      One reviewable sentence or two.
    refs: [IKE-Network/ike-issues#648]
    files:
      - topics/src/docs/asciidoc/topics/arch/asg-substrate.adoc
```

For commit-to-commit comparisons without a manifest, change entities are
derived by grouping the range's commits on their `Refs:`/`Fixes:` trailers —
commits without a trailer become singleton changes named by their subject. A
working-tree comparison without a manifest gets a single synthetic
"uncommitted changes" entity. Share docs should author one narrative change
entity rather than ship derived range noise.

### Theme tiers

After a pipeline build the PDF renders branded: the unpacked
`ike-doc-resources` theme (which carries the diff roles) and the unpacked
fonts under `target/fonts`. A bare run without those directories falls back to
the bundled defaults — legible, unbranded. Diagram blocks inside marked topics
render as source listings in this goal's output; full diagram fidelity comes
from the regular pipeline render of a packet wired as a doc module.

### IntelliJ

The goal appears under each doc module's Maven Plugins node once the parent
manages docs ≥ 74.

## Design rationale — why classifier, not custom packaging

The shape above (path-conditional activation, `pom` packaging for
doc-only modules, `adoc` classifier as canonical source coordinate)
is the result of a deliberate architectural decision documented in
`IKE-Network/ike-issues#321` and the `dev-classifier-canonical-doc-shape`
topic in `ike-lab-documents/topics/`. Brief summary, since the issue
will eventually close and this standard is what surviving teams
will land on:

**Why not `<packaging>ike-doc</packaging>`?** The custom packaging
type required `ike-doc-maven-plugin` to be loaded as a build
extension (`<extensions>true</extensions>`). Maven resolves
extensions at project-load time, before property interpolation,
which forces the plugin's `<version>` to be a literal string
everywhere it's declared. Across our cross-repo cascade
(`ike-tooling` -> `ike-docs` -> `ike-platform` -> consumers) this
defeated `ws:align-publish` and routine version-property
maintenance, surfaced as repeated stale-literal failures
(`#236`), and required a duplicate primary artifact that no
consumer actually referenced (every dependency was on the
classifier attachment, not the primary `.zip`).

**Why not Spring's gh-pages model?** Examined point-by-point, the
Spring rationale (continuous publication, search-driven discovery,
contributor friction, CDN economics) all have Maven-snapshot-plus-
post-deploy-rsync solutions. The genuinely Spring-specific
arguments — Antora as a turnkey product, ASF organizational policy,
path dependency from a 2003-04 codebase — do not apply to our
context. Our standing commitment to artifact uniformity (every
output goes through one pipeline, with consistent signing,
distribution, build lifecycle, and version control), combined with
a cross-repo doc-dependency graph and an existing rendering
pipeline, makes the all-Maven model the rigorous choice. Classifier-
canonical *is* all-Maven — the artifacts deploy to Nexus, signed
and versioned, just like every other output of the project. We do
not want one class of artifact (documentation) operating under
different rules than another (code).

**Why not custom packaging for doc-only and classifier for
hybrids?** That introduces two coordinate formats for the same
conceptual artifact (`<type>ike-doc</type>` vs.
`<classifier>adoc</classifier>`), forcing consumers to know which
form to use depending on what kind of module produced it. One
mechanism that handles both is structurally simpler.

**Why classifier name `adoc`?** Aligns with the `.adoc` file
extension (the AsciiDoc community's chosen short form), avoids the
overloaded `doc` (could mean rendered HTML, PDF, asciidoc source,
DocBook, Markdown, plain text), and reads cleanly alongside the
renderer classifiers (`prince`, `fop`, `pdf-default`, etc.).
