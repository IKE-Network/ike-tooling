# IKE Assembly Document Conventions

## Purpose

An assembly document composes topic fragments into a coherent deliverable. Assemblies contain
structural scaffolding — headings, `include::` directives, and document-level configuration —
but no substantive content of their own. All substantive content lives in topic fragments
authored per `IKE-ASCIIDOC-FRAGMENT.md`.

This separation ensures that content is authored once in a topic and reused across multiple
assemblies without duplication.

## Assembly Types

### Compendium

The master assembly that includes every published topic. It is the validation target: if a
topic is not in the compendium, it is effectively orphaned. The compendium is organized by
domain and serves as a comprehensive reference, not a linear read.

### Targeted Guide

A focused assembly that selects a subset of topics for a specific audience or purpose (e.g.,
"Versioning Guide," "Safety Analysis Report," "API Reference"). Targeted guides may include
brief transitional prose between included topics to provide narrative flow.

### Dialog Collection

A collection assembly that gathers all dialog topics into a single document. Dialogs are
Socratic or dramatic dialogues that explore domain questions through conversational structure.
Each dialog is included as a single topic (dialogs are never decomposed). The collection
provides minimal scaffolding — a preface explaining the dialog form, then one `include::`
per dialog. New dialogs are added to this assembly as they are ingested.

### Module Documentation

A per-module assembly that documents a single Maven module's functionality. Typically lives
within the module itself and includes topics from both the local source tree and the unpacked
topic library.

## Assembly File Structure

### Compendium

```asciidoc
= IKE Network Compendium
:doctype: book
:toc: left
:toclevels: 3
:sectnums:
:sectnumlevels: 3
:source-highlighter: rouge
:icons: font

// Document attributes for conditional includes
:compendium:

[preface]
== About This Document

This compendium contains the complete set of published IKE Network documentation,
organized by domain. It serves as the master reference and is not intended for
sequential reading.

// ============================================================
// Architecture
// ============================================================

== Architecture

include::{adoc}/network.ike.lab/arch/overview.adoc[leveloffset=+1]

include::{adoc}/network.ike.lab/arch/coord-versioning.adoc[leveloffset=+1]

include::{adoc}/network.ike.lab/arch/module-coordinates.adoc[leveloffset=+1]

// ============================================================
// Terminology Management
// ============================================================

== Terminology Management

include::{adoc}/network.ike.lab/term/snomed-concept-model.adoc[leveloffset=+1]

include::{adoc}/network.ike.lab/term/snomed-description-logic-axioms.adoc[leveloffset=+1]

// ... remaining domains

// ============================================================
// Index (generated from indexterm macros in topic fragments)
// ============================================================

[index]
== Index
```

### Targeted Guide

```asciidoc
= Versioning Guide
:doctype: article
:toc: left
:toclevels: 2
:sectnums:
:source-highlighter: rouge
:icons: font

== Introduction

This guide covers the coordinate-based versioning system used across IKE Network
projects. It is intended for developers and architects who need to understand how
component versions are identified, managed, and resolved.

== Core Concepts

include::{adoc}/network.ike.lab/arch/coord-versioning.adoc[leveloffset=+1]

include::{adoc}/network.ike.lab/arch/module-coordinates.adoc[leveloffset=+1]

== Procedures

// Transitional prose is permitted in assemblies to connect topics:
The following procedures assume you have completed the namespace registration
described in the Core Concepts section above.

include::{adoc}/network.ike.lab/ops/version-migration.adoc[leveloffset=+1]

include::{adoc}/network.ike.lab/ops/version-conflict-resolution.adoc[leveloffset=+1]

== Reference

include::{adoc}/network.ike.lab/arch/coordinate-field-definitions.adoc[leveloffset=+1]

// Index is optional for targeted guides. Include for guides with 30+ topics.
// [index]
// == Index
```

## Include Directive Conventions

### Path Resolution

All `include::` paths use the `{adoc}` attribute followed by the topic's package path,
`<group>/<domain>/<topic>.adoc`:

```asciidoc
include::{adoc}/network.ike.lab/arch/coord-versioning.adoc[leveloffset=+1]
```

`ike-parent` sets `{adoc}` to the union `ike:adoc-union` builds from every topic library the
module declares, so the path after the attribute is the same in the library's source tree, in
its ZIP and in the union. See `IKE-DOC.md` § "Include Path Resolution" and § "AsciiDoc
packages". `{topicsdir}` is not set by anything; replace it with `{adoc}` and the package path.

### Level Offset

The `leveloffset` attribute shifts all headings in the included fragment. Since fragments
always start at level 1 (`=`), the offset determines the rendered depth:

| Assembly context         | `leveloffset` | Fragment `=` renders as |
|--------------------------|---------------|------------------------|
| Under a level-1 heading  | `+1`          | `==` (level 2)         |
| Under a level-2 heading  | `+2`          | `===` (level 3)        |
| At document root         | `+0`          | `=` (level 1)          |

**Standard practice**: Most compendium includes use `leveloffset=+1` because topics appear
under domain-level `==` headings. Targeted guides may vary.

### Blank Lines

Always place a blank line before and after each `include::` directive. AsciiDoc requires
this for correct block boundary detection:

```asciidoc
== Architecture

include::{adoc}/network.ike.lab/arch/overview.adoc[leveloffset=+1]

include::{adoc}/network.ike.lab/arch/coord-versioning.adoc[leveloffset=+1]

== Terminology
```

### Section Comments

Use AsciiDoc comment blocks to visually separate domain sections in the compendium. This aids
human navigation of the assembly file:

```asciidoc
// ============================================================
// Architecture
// ============================================================
```

## Document-Level Attributes

Assemblies own all document-level rendering configuration. The following attributes should be
set in assemblies and never in fragments:

| Attribute               | Compendium       | Targeted Guide   | Notes                    |
|-------------------------|------------------|------------------|--------------------------|
| `:doctype:`             | `book`           | `article`        | Books get parts/chapters |
| `:toc:`                 | `left`           | `left`           | Or `macro` for custom    |
| `:toclevels:`           | `3`              | `2`              | Deeper for compendium    |
| `:sectnums:`            | set              | set              | Enable section numbering |
| `:sectnumlevels:`       | `3`              | `2`              | Match toclevels          |
| `:imagesdir:`           | not set          | not set          | Images are beside their topics, as `{adoc}/<package>/images/…` |
| `:source-highlighter:`  | `rouge`          | `rouge`          | Or `coderay`/`highlight.js` |
| `:icons:`               | `font`           | `font`           | Font-based admonition icons |

## Conditional Content

Assemblies can define attributes that fragments use for conditional cross-references:

```asciidoc
// In the compendium assembly:
:compendium:

// In a fragment:
ifdef::compendium[]
See xref:term-snomed-concept-model[SNOMED CT Concept Model] for details.
endif::[]
```

This allows fragments to include richer cross-references in the compendium while gracefully
degrading in targeted guides that may not include the referenced topic.

**Rule**: Conditional attributes should be named after the assembly (`compendium`,
`versioning-guide`, etc.) and should only control cross-reference behavior, never substantive
content. If content varies by audience, create separate topics.

## Index Generation

Topic fragments contain `indexterm` macros and inline `((...))` index terms authored per
`IKE-INDEX.md`. Assemblies control whether those terms are collected into a rendered index.

### Compendium: Index Required

The compendium must include a generated index. Place the index block as the final section
of the document:

```asciidoc
// after all domain sections

[index]
== Index
```

The `[index]` block macro instructs the AsciiDoc processor to collect all `indexterm` and
`((...))` entries from the included fragments and render them as a sorted, linked index at
this location.

### Targeted Guides: Index Optional

Targeted guides should include an index when they contain 30 or more topics. For shorter
guides, the TOC is typically sufficient navigation. When including an index in a targeted
guide, use the same syntax as the compendium.

For guides that omit the index, add a commented placeholder so future maintainers know it
was an intentional choice:

```asciidoc
// Index omitted — guide has fewer than 30 topics.
// Uncomment if the guide grows:
// [index]
// == Index
```

### Backend Requirements

Index generation support varies by backend:

| Backend              | Index Support | Notes                                    |
|----------------------|---------------|------------------------------------------|
| DocBook              | Full          | Native index generation                  |
| `asciidoctor-pdf`    | Full          | Generates back-of-book index             |
| HTML5 (default)      | Partial       | Renders index term anchors but does not generate a collected index page without an extension |
| HTML5 + Asciidoctor.js | Partial    | Same limitation as default HTML5         |

For HTML5 output, consider the `asciidoctor-index` extension or generate the index via the
DocBook toolchain and convert. If HTML5 is the primary output format, the `term-index.yaml`
generated build artifact (see `IKE-INDEX.md` and `IKE-TOPIC-REGISTRY.md`) serves as the
machine-readable index regardless of rendering backend.

### Build Configuration

No attributes or build configuration are needed for index generation. The `[index]` block
macro and the `indexterm`/`((...))` markup in fragments are sufficient. The processor handles
collection and rendering.

The outputs with a full index, the Prawn PDF and the DocBook PDFs (FOP, XEP), are written by
`ike-parent`'s `idoc:asciidoc` once their renderer is switched on, for example
`mvn clean verify -Dike.pdf.prawn`. See `IKE-DOC.md` § "Build Commands".

## Transitional Prose in Assemblies

Targeted guides may include brief transitional prose between `include::` directives to provide
narrative continuity:

```asciidoc
include::{adoc}/network.ike.lab/arch/coord-versioning.adoc[leveloffset=+1]

With the coordinate model established, the next step is understanding how version
conflicts are detected and resolved during concurrent development.

include::{adoc}/network.ike.lab/ops/version-conflict-resolution.adoc[leveloffset=+1]
```

Constraints on transitional prose:

- Keep it to 1–3 sentences.
- It must not introduce new concepts or information — only connect the preceding topic to the
  following one.
- It must not duplicate content from the topics it connects.
- The compendium should contain minimal or no transitional prose, since it is not read
  sequentially.

## Assembly Registration

The generated topic registry (`idoc:topic-registry`, see `IKE-TOPIC-REGISTRY.md`) lists every
assembly automatically: any `.adoc` file with `include::` directives and no `:topic-id:`
appears under `assemblies` with its title, document attributes, and include count. There is
no registry entry to write. The assembly file itself is the record of its structure.

Check that:

1. Every `include::` path in the assembly resolves (the build reports unresolved includes)
   and names a topic listed in the generated registry.
2. Every published, non-deprecated topic appears in at least one assembly.

## Maven Build Integration

An assembly module configures no plugins. `ike-parent`'s `doc-pipeline` profile, active
wherever `src/docs/asciidoc` exists, does both steps:

- **Unpacking.** `ike:adoc-union` unpacks every `adoc`-classified topic library the module
  declares into one union and sets `{adoc}` to it.
- **Conversion.** The profile's `asciidoc` execution of `idoc:asciidoc` (ike-doc-maven-plugin)
  converts the assembly into every output that is switched on, with the Koncept extensions,
  diagrams and the glossary.

The module POM declares the libraries and, when the assembly is not `index.adoc`, names it with
`pdf.source.document`. See `IKE-DOC.md` § "Assembly Module" for the POM template, and for giving
the `asciidoc` execution attributes of the assembly's own.

### Build Order

The topic library module must build before any assembly module. Enforce this via the reactor
ordering in the parent POM's `<modules>` section, or via explicit `<dependency>` declarations
in each assembly module's POM.

```xml
<!-- In the assembly module's pom.xml -->
<dependencies>
  <dependency>
    <groupId>${project.groupId}</groupId>
    <artifactId>topics</artifactId>
    <version>${project.version}</version>
    <classifier>adoc</classifier>
    <type>zip</type>
  </dependency>
</dependencies>
```

## Creating a New Assembly

1. Create the assembly `.adoc` file in `src/docs/asciidoc/` of the assembly module.
2. Set document-level attributes per the table above.
3. Add `include::` directives for each topic, using `{adoc}` and the topic's package path,
   with the appropriate `leveloffset`.
4. Build and verify:
   - All includes resolve.
   - All cross-references resolve.
   - Heading levels render correctly.
   - TOC structure is sensible.
   - A full `idoc:topic-registry` run lists the assembly and reports `0 findings`.

## Instructing Claude for Assembly Work

When requesting assembly creation or modification:

> Create a targeted guide assembly for [subject]. Include topics: [list of topic-ids or
> descriptions]. Follow IKE-ASSEMBLY conventions. Use `{adoc}` and package paths for includes.

Claude should produce:

- The assembly `.adoc` file.
- A note if any referenced topic does not exist in the generated topic registry (indicating
  a gap that requires new topic creation).
