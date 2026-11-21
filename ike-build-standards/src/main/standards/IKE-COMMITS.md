# IKE Commit Message Standard

Every commit in an IKE repository follows this standard. It applies to
direct commits to `main`, feature branches, and workspace cascades
alike. `ws:commit-publish` and `ike:release-publish` both rely on the trailer
format defined below for issue↔commit linkage.

## Subject and body

- **Subject line**: imperative mood, fewer than 72 characters, no
  trailing period. Examples:
  - `Bump ike-parent to 58 across komet workspace`
  - `Fix stamp persistence on pattern inactivation`
  - `Add scaffold rule for shared site-theme CSS`
- **Blank line**, then a body explaining the *why* and any non-obvious
  trade-offs. Wrap at ~72 characters.
- Note user-visible behavior changes in the body so release notes can
  pick them up.

## Issue association

**Every commit MUST reference at least one tracked issue.** If no issue
exists for the change, file one first. This includes:

- Bug fixes and feature work.
- Refactors, dependency bumps, documentation edits, scaffolding
  changes, and other "chores."
- Release cascades and workspace alignment commits.

The only commits exempt from this rule are those produced
mechanically by tooling (e.g., the `ike:release-publish` version-bump
commit) — and those tooling pipelines still cite the milestone or
release tag.

### Trailer format

References go in **commit trailers**, one per line, separated from the
body by a blank line:

    Bump ike-parent to 58 across komet workspace

    Picks up the in-place sha rewrite from the workspace plugin so
    workspace.yaml stops accumulating duplicate keys on checkpoint.

    Fixes: IKE-Network/ike-issues#387
    Refs: ikmdev/komet-desktop#12

### Use the full `<owner>/<repo>#N` form

Always write the full `<owner>/<repo>#N` reference, even when the issue
lives in the commit's own repo. Reasons:

- Cross-org references are common (IKE-Network commits resolving
  `ikmdev/komet-desktop` issues, and vice versa) and ambiguous short
  `#N` resolves to the commit's own repo only.
- Mirrored or migrated repos retain the link.
- `git log --grep` queries become unambiguous.

### Verb choice

- **`Fixes`** / **`Closes`** — the commit completes the issue. GitHub
  closes the issue when the commit reaches the default branch, and it
  does so across repositories and organizations, so the tracker issue
  closes at the push, not at the release
  (IKE-Network/ike-issues#1176). GitHub makes the close as the account
  that pushed, which must have push access to the tracker repository.
  `ike:release-publish` closes any referenced issue that is still open
  when the release ships (IKE-Network/ike-issues#799), which covers a
  push from an account without that access. There is no manual close
  step.
- **`Refs`** — partial progress, follow-up commits, or related work.
  A `Refs` trailer links the commit to the issue and never closes it,
  at the push or at the release.

A closing trailer takes effect at the push, so use `Fixes` only on the
commit that completes the issue. Every commit before it, and any
follow-up after the issue has closed, carries `Refs`.

One trailer per line. Multiple trailers are allowed when one commit
spans multiple issues.

## Trailers at release

When a release ships, `ike:release-publish`:

1. **Closes** every issue referenced by a closing trailer in the
   release range (full `<owner>/<repo>#N`, cross-repo included) if it
   is still open, posting an audit comment that links the release
   (IKE-Network/ike-issues#799). An issue that is already closed is
   skipped, with no comment. That is the usual case: GitHub closed it
   at the push (see "Verb choice"), and this step is the backstop for
   a push that did not.
2. Closes the matching milestone.

There is no manual close step — the closing trailer is the whole
contract.

See [IKE-RELEASE.md](IKE-RELEASE.md) for the full release workflow.

## Checkpoint and Release Reporting

Checkpoints and releases differ in their relationship to issues:

**Checkpoints** report what's accumulated since the last release tag.
They:

- Walk commits in `<previous-v-tag>..HEAD` per subproject.
- Parse `Fixes`/`Closes`/`Resolves` trailers and include the issue
  list in the checkpoint coordinate YAML (under each subproject's
  `issues-since-last-release:` array) and the checkpoint markdown
  report.
- **Do not close any issues.**

A checkpoint is a snapshot for testing or internal consumption — it
does not claim that any issue is "released." Its issue list is the
record of what is fixed and still waiting for a release.

**Releases** report what shipped and close it. They:

- Generate release notes from the GitHub milestone when one matches.
- Close that milestone automatically.
- Close every issue referenced by closing trailers in the release
  range that is still open (IKE-Network/ike-issues#799).
- Use `Fixes`/`Closes`/`Resolves` trailers as the authoritative
  record of what shipped.

The distinction matters: a `Fixes: IKE-Network/ike-issues#123` trailer
that lands in a commit between releases gets:

1. **At the push** — the issue closes when the commit reaches the
   default branch (GitHub behavior; see "Verb choice").
2. **At checkpoint time** — reported in the per-subproject
   "issues since last release" list. Nothing is closed.
3. **At release time** — the trailer is the record that the fix
   shipped in this release. The issue is closed if it is still open.

## Documentation Impact

Every issue that introduces a new convention, renames or removes a
goal, changes a plugin groupId or artifact name, or otherwise alters
how users or agents interact with the project, must include a
**Documentation Impact** section in the issue body before
implementation begins. The section enumerates every documentation
surface the change will touch, with a checklist that is part of the
issue's close criteria.

Documentation surfaces to consider:

- `IKE-*.md` standards in `ike-build-standards/src/main/standards/`
- `ike-workspace-conventions.adoc` and related `src/main/docs/*.adoc`
- `README.md` files (every affected repo)
- `CLAUDE.md` and `CLAUDE-<name>.md` files (every affected repo)
- `src/site/asciidoc/index.adoc` (and friends) where applicable
- `docs/design/*.md` design notes referencing the changed surface
- Deployed Maven sites at `ike.network/<repo>/`
- The `ike-network-site` landing page
- Inline Javadoc (`@see`, `{@link}`, class-level summaries)
- `workspace.yaml` bootstrap comments in example workspaces

Mark each surface as **affected** (the doc edit lands in the same
commit or PR as the code change) or **not affected** (verified no
references exist). Each affected surface gets a checklist item that
must be checked off before the issue is closed.

**The doc edit is never deferred.** It lands in the same change as
the code it documents — so every release is self-consistent: the
docs in release N describe the code in release N. The only thing
that legitimately defers is *deployment* — a site's published copy
at `ike.network/<repo>/` refreshes when that repo next releases.
But the edit to the `.adoc`/`.md` source is always part of the
change itself.

Site `.adoc` and standards `.md` files do **not** update
automatically; a human commits the edit. Marking a doc surface
"deferred" and landing the edit in a later sweep produces a release
whose docs contradict its own code — exactly the stale-docs failure
this rule exists to prevent. IKE-Network/ike-issues#398 did this
(shipped the `ike:site-*` convergence code in v175, deferred the
site docs to a later sweep, leaving v175's site documenting deleted
goals); IKE-Network/ike-issues#401 closed the loophole. Do not
defer doc edits.

If the documentation impact is genuinely zero — a rare case for pure
internal refactors with no surface change — state that explicitly
with a one-sentence justification.

This rule applies to all standards-changing issues, including the
issue that introduces this rule. Reviewers should reject (or request
amendment to) issues missing the section.

## AI attribution

Do not add any AI-attribution trailer — no `Assisted-by`, no
`Co-Authored-By`, no `Generated-with`. Normal trailers that would exist
independent of AI tooling (`Signed-off-by`, `Reviewed-by`, issue refs)
remain appropriate. Who wrote a commit is said by git's author and
committer, never by a trailer, and which of them names an assistant
depends on the kind of repository.

### Code repositories

The developer is the sole author. Java, POMs, scripts, build and CI
configuration are code wherever they are, beside documents included.

### Document repositories

A document repository holds documents Komet reads with their stamps
from git: AsciiDoc whose lines Komet attributes to the author of the
commit that wrote them. Among them are `ike-lab-documents`, the
kompendium repositories, Komet's document library (`~/komet/adoc`) and
annotation repositories. In these, each commit names who wrote the
change (IKE-Network/ike-issues#1399, settled by KEC on 2026-11-21):

- **The assistant's own work** — what a Claude session wrote — has the
  assistant as git author and the person who directs it as committer.
  The person is responsible for it and pushes it with their own account.
- **The person's own work** has the person as author and committer,
  even when a session runs the commit.
- **One author per commit.** Split a change that mixes the two.

The person's address in a document repository is their identity
address under `komet.ike.network`, not the address in git's
configuration. Commits under the earlier address stay an author of
their own, which mixes the person's work with the assistant's; the
identity address names the person alone from its first commit.

The two identities are in `~/.ike/authors.properties`, the IKE
Dashboard's file of authors (`DashboardCommand authors` prints them):
`person.name` and `person.email`, `assistant.name` and
`assistant.email`. Give them to git through its own variables, so no
configuration changes, and check the commit afterwards:

```bash
authors=~/.ike/authors.properties
value() { sed -n "s/^$1=//p" "$authors"; }
GIT_AUTHOR_NAME="$(value assistant.name)" GIT_AUTHOR_EMAIL="$(value assistant.email)" \
GIT_COMMITTER_NAME="$(value person.name)" GIT_COMMITTER_EMAIL="$(value person.email)" \
git commit -F message.txt
git log -1 --format='%an <%ae> | %cn <%ce>'
```

For the person's own work, set the author variables to the person as
well. Without the file, or without an assistant in it, commit as in a
code repository.

An assistant's address is on no GitHub account, so GitHub shows it as a
name of its own, apart from the person. An assistant's commit is to be
signed with the assistant's own key once signing keys are in use
(IKE-Network/ike-issues#1397); until then such commits are unsigned.
The trailer rules above apply unchanged.
