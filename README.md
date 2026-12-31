# KeelBase4J

**The Java/Spring carrier for the KeelBase AI Governance Protocol** — so a Java or Spring
application can run AI operations inside the same governance boundary as every other KeelBase
implementation, and prove it by reproducing the same frozen, language-neutral vectors.

<p align="center">
  <a href="https://github.com/rain6fish/KeelBase4J/actions/workflows/ci.yml"><img src="https://github.com/rain6fish/KeelBase4J/actions/workflows/ci.yml/badge.svg" alt="CI"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-Apache_2.0-blue.svg" alt="License: Apache-2.0"></a>
  <img src="https://img.shields.io/badge/Java-17-informational" alt="Java 17">
  <img src="https://img.shields.io/badge/Spring_Boot-4.1.1-informational" alt="Spring Boot 4.1.1">
</p>

**The design rule — implement the frozen contract, do not translate the reference.**
The KeelBase protocol is the source of truth, not the TypeScript code that happens to implement it
first. Compatibility is proven by reproducing the language-neutral vectors that live in the main
repository — the same files any other implementation would use.

---

**Articles** — the long-form essays behind these decisions, on AI execution governance and AI audit evidence: [keelbase.hashnode.dev](https://keelbase.hashnode.dev/).

<!-- BEGIN keelbase-family:en sha256:ca57c28188c40a9374acfd016aadea0193f5429af13d620cd5a59757eb5bdf3b -->
## 🧬 The KeelBase family

<p align="center">
  <img src="https://raw.githubusercontent.com/rain6fish/KeelBase/main/docs/branding/keelbase-family-en.svg" alt="The KeelBase family — a delivery kit, a host adapter, two runtimes that are peers, the bridge, and the contract all of them consume" width="880">
</p>

> KeelBase is **one protocol with several implementations and hosts** — not a set of competing
> products. The contract is the source of truth; runtimes and hosts consume it, and none of them
> owns it. On top of them sits the private delivery kit that carries the same protocol into
> customer projects. Every public repository here is **Apache-2.0**.

```text
  delivery kit    KeelBase-Delivery-Kit (KDK, private)
                  └ AI-agent-driven engineering and delivery toolchain — Business Spec in, gated project out

  host adapters   KeelBase-Vue-Pro
                  └ governance added to a mature enterprise platform (yudao)

  runtimes        KeelBase (TypeScript)   ·   KeelBase4J (Java / Spring)
                  └ two carriers of the same protocol — peers, not translations

  bridge          KeelBase-java-starter
                  └ wire an existing Java/Spring system in as governed AI tools

  contract        keelbase-contract
                  └ wire schemas + conformance vectors + the version line they share
```

| Repository | Role | Stack | Status |
|---|---|---|---|
| [`KeelBase`](https://github.com/rain6fish/KeelBase) | Reference implementation · product documentation · demo | TypeScript · NestJS · Vue · Flutter | active |
| [`KeelBase4J`](https://github.com/rain6fish/KeelBase4J) | The Java carrier of the same protocol | Java 17 · Spring Boot | active |
| [`KeelBase-java-starter`](https://github.com/rain6fish/KeelBase-java-starter) | Wire an existing Java/Spring system in as governed AI tools | Maven · Gradle | v0.2.0 |
| [`KeelBase-Vue-Pro`](https://github.com/rain6fish/KeelBase-Vue-Pro) | Host adapter — the governance layer on a yudao platform | Java · Vue 3 | active |
| [`keelbase-contract`](https://github.com/rain6fish/keelbase-contract) | The protocol itself — schemas, vectors, the version line | JSON Schema | v1.x |
| `KeelBase-Delivery-Kit` (KDK) | AI-agent-driven engineering and delivery toolchain — private | Node.js · Vue 3 · Electron | v0.1 |

**Where to start** — see it run: [`KeelBase`](https://github.com/rain6fish/KeelBase) (60-second
Docker) · make an existing Java system AI-capable:
[`KeelBase-java-starter`](https://github.com/rain6fish/KeelBase-java-starter) · you already run yudao:
[`KeelBase-Vue-Pro`](https://github.com/rain6fish/KeelBase-Vue-Pro) · implement the protocol:
[`keelbase-contract`](https://github.com/rain6fish/keelbase-contract).

**Read the series** — the long-form essays behind these decisions, on AI execution governance and
AI audit evidence: [keelbase.hashnode.dev](https://keelbase.hashnode.dev/).

Which contract version each runtime answers for is maintained **once**, in the main repository — see
[Compatibility](https://github.com/rain6fish/KeelBase#-compatibility). It is not duplicated here.
<!-- END keelbase-family:en -->

## What this is

KeelBase (the reference implementation is TypeScript, `rain6fish/KeelBase`) defines a
language-neutral AI governance protocol: an audit hash chain, a delegation token, tool risk levels,
a confirmation lifecycle, and the permission/authorization wire contracts.

This repository is the **Java side** of that protocol. It holds two things:

- **a runtime** — a Spring Boot application whose AI operations run only inside the trust loop
  (Identity → Permission → Governance → Confirmation → Audit → Revoke);
- **a generator** — business request → Business Spec → real, standalone, editable Spring Boot source.

KeelBase4J is a **carrier**, not a second product: it exists so the same governance semantics are
available to Java/Spring teams, and so the claim "the protocol is language-neutral" has a second
implementation standing behind it.

---

## 30 seconds

Requires JDK 17+ and Maven.

```bash
mvn test
```

**The suite is green** — `mvn test` covers the protocol library, the runtime, the generator and the
adapter, and the CI badge above is where the live state lives rather than a number written here. Then
watch each claim in the next section actually happen — seven scripts, no model required for the first five:

```bash
bash scripts/demo-generated-app.sh    # generate → build → run → walk the trust loop
bash scripts/demo-changeability.sh    # change → regenerate → hand edit survives → new rule enforced
bash scripts/demo-migration.sh        # change → additive migration → existing rows carry over
bash scripts/demo-pm-reference.sh     # the PM reference project's whole governance loop
bash scripts/demo-local-debug.sh      # the provider-bearing deployment, offline: no key, same loop

export DEEPSEEK_API_KEY=...           # the demo module also builds with -Popenai or -Pollama
bash scripts/demo-springai.sh         # a real model on the planner seam
bash scripts/demo-springai-task.sh    # a real model driving the framework's own multi-step loop
```

Every script exits non-zero if an expected outcome is missing. None of them is a smoke test: each
one is the evidence for a specific claim below.

`demo-local-debug.sh` starts the *provider-bearing* deployment with no key:
`keelbase.local-debug.enabled=true` turns every Spring AI chat auto-configuration off and takes the
deterministic seams, so the confirmation gate and the audit chain can be exercised locally. A
free-form question is refused as unsupported, in as many words, rather than answered with invented
content. The switch is off by default; with it off, that deployment still demands its provider's key.

---

## The trust loop

```text
request (identity) ─► tool selected ─► gate(risk level)
        │                                   │
        │            ALLOW ────────────────►├─► execute ─► side effect ─► audit
        │            CONFIRM ──► token ──► pending (nothing written)
        │                                   │        └─ approve ─► execute ─► side effect ─► audit
        │            BLOCK ────────────────►└─► denied (never executed)
        ▼
   revoke ─► local compensation (soft delete) ─► effect status revoked
   verify ─► recompute the audit hash chain
```

The runtime — not a prompt — enforces each step. Three consequences are worth stating plainly,
because they are where this differs from wrapping a model with instructions:

- **Authentication happens at the request entry, and only there.** Spring Security answers *who is
  this request*; KeelBase answers *may this AI behaviour happen*. There is deliberately no
  `hasRole`, no `@PreAuthorize` and no URL-to-role rule in that configuration — a second answer to
  the same question is a second answer that silently diverges.
- **A delegation token proves a subject and nothing else.** It carries no role, because delegation
  never escalates privilege. The runtime maps the verified subject to a local user and role. The
  adapter that used to read `X-User-Id` / `X-User-Role` off the request is gone — those headers are
  ignored, and a request carrying only them is a 401.
- **A planner proposes; the runtime disposes.** Deciding *what to call* is a replaceable seam
  (`ToolCallPlanner`). Its output is a tool name and its arguments — and nothing else. Risk level,
  confirmation, audit and revoke are read from the tool's own declaration and applied downstream,
  unconditionally. Governance metadata is never sent to the model.

Access to a row is two questions kept apart: the capability gate (*may this action on this subject
happen at all*) and the row range (*which rows* — `own`, `org`, `own_dept`, `own_dept_and_below`,
`custom_dept`, `all`). Rows are ranged by a **typed predicate, never a SQL string**, and missing
facts **tighten** a range rather than widen it.

Design rationale and the full component map: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

---

## What is verified

Everything in this table is checked by a test or a script that ships in this repository. The middle
column is where to look; the last column is the honest boundary of the claim.

| Claim | Evidence | Boundary |
|---|---|---|
| The frozen protocol vectors reproduce | 8 vendored vectors → `CanonicalJsonTest` · `AuditChainTest` · `DelegationTokenTest` · `RiskLevelTest` · `GovernanceBindingTest` · `ConfirmationLifecycleTest` | the snapshot must match the main repo; CI `vector-drift` enforces it |
| Failure dispositions follow the vector | `FailureSemanticsTest` | every outcome is reproduced or declared; destination binding is declared, not implemented |
| A caller cannot state who it is or what it may do | `AuthenticationTest` | identity is a thin SPI; the default adapter maps a subject to declared local facts |
| Capability decision and row range stay separate | `PermissionWireTest` · `AuthorizationMappingTest` · `ScopeFilterTest` | rules are declared in code (delivery tier A) |
| A write is not executed until a human approves | `TrustLoopTest` | — |
| The same trust loop runs over a second domain (PM) | `PmReferenceLoopTest` · `demo-pm-reference.sh` | R1 auto / R3 confirm / R4 second-person approval / R5 blocked / local revoke; milestones and members are not in this reference yet |
| One confirmation token executes the tool exactly once | `ConfirmationConcurrencyTest` (written red first) · the eight-at-once check in `demo-generated-app.sh` | — |
| The audit chain is tamper-evident and appended under a row lock | `AuditChainConcurrencyTest` · `GET /audit/verify` | the spike's datastore is in-memory, so it is per-process |
| The generated application runs standalone | `demo-generated-app.sh` | the generator handles the CRM-shaped request it was built for |
| A change carries the data already in the database | `demo-migration.sh` | Flyway owns the schema; `ddl-auto=validate` |
| Regeneration merges the developer's edits | `demo-changeability.sh` | a **line-level** merge: it merges text, not meaning |
| A real model routes, and the runtime still holds the write | `demo-springai.sh` (DeepSeek, real key) | needs a key; it is a human-run demo, not a CI gate |
| A real model drives several governed steps, and a proposed write still waits | `demo-springai-task.sh` (DeepSeek, real key) | the model calls the tools, the framework's own loop sequences them, and every step passes the gate; human-run, not a CI gate |
| The frontend's own modules drive this runtime | `demo-golden-path.sh` | the console's API modules against a live instance; the browser UI itself is the main repo's |

Every claim above is measured on this checkout — `mvn test` plus the no-key demos, each of which
prints its own checks as it runs.

### What a green CI badge means — and does not

Green is a statement about **this checkout's build and gates**, not about the runtime's behaviour on
a real stack. The jobs in [`.github/workflows/ci.yml`](.github/workflows/ci.yml) build and test the
tree on JDK 17 and 25, reproduce the frozen vectors, diff the snapshot against the versions it is
pinned to, check the comment and commit shape, build the release set, and scan the declared
dependencies. The external service any job starts is a PostgreSQL 17 container, and two jobs use it:
`postgres-dialect` applies and validates the core's migrations in it, and `postgres-guarded` runs the
two other guarded classes — one of them boots the runtime in two child JVMs that share one database
and calls the release service directly.

The runtime's own tests do boot it on a random port and call its endpoints through a test client, but
no job runs it as a deployment: nothing outlives the test JVM, no real model or identity provider is
attached, and no generated app is deployed. `postgres-guarded` goes one step further and runs it in
two separate OS processes, though those calls are direct rather than over HTTP. Those paths are
covered, when they are covered, by the human-run demos in the table above — and the
demos that need a model key stay out of CI on purpose. Two consequences worth stating plainly: a
green badge never means a runtime behaviour was verified on a real stack, and a job only measures
what its own assertions name — a test that skips itself leaves the build green, which is why
`postgres-dialect` and `postgres-guarded` assert that their tests **ran**, not merely that the build
passed.

### Reading `Tests run … / Skipped …` and the skipped gates

A green release gate can still say `Skipped 9` or `6 道门未验`. Those are not passes and not failures
— they are dimensions this run did not measure, and
[docs/verification-and-skipped-tests.md](docs/verification-and-skipped-tests.md) says what each count
holds: which gates skip for a missing credential and which for a missing condition, which classes
skip without a PostgreSQL or without `openssl`, and how to make them run locally.


A real-stack leg is a design, not a claim, and none exists here: a long-lived runner (or a compose
stack per run), a seeded database, the generated app started on a port, and criteria asserted over
observed runtime facts — a write held until a human approves, one confirmation executed exactly once,
the audit chain verifying over rows written through HTTP, and a refused path that writes no row.
Until such a job exists and runs, this repository claims build-and-gate green, nothing more.

---

## What this is not

Read this section before quoting anything above.

1. **Not a product.** There is no Docker image, no hosted demo and no user interface of its own.
   The KeelBase frontends live in the main repository and their own API modules run against this
   runtime (`scripts/demo-golden-path.sh`), but nothing here is packaged for a browser.
2. **Not a finished generator.** `BusinessSpecParser` is a deterministic router over the request
   shapes it recognises — the CRM-shaped request, and the incremental changes that edit its spec. It does not turn
   arbitrary natural language into modules, and it does not call a model.
3. **Not an agent framework.** No RAG, no embeddings, no memory, no sub-agents, no proactive AI.
   These are explicit non-goals (ADR-0004); unfreezing any of them requires a new ADR.
4. **Not a bridge for existing systems.** No MCP or OpenAPI ingestion here. The Java-side bridge
   that adds governance to an existing system is a separate repository
   (`rain6fish/KeelBase-java-starter`).
5. **Not a replacement for the main repository.** This repository only *consumes* the protocol.
   Protocol changes land in the contract repository first (vectors → implementation); a divergence is
   caught by CI, not tolerated.
6. **Not production-tier data or identity.** The runtime's datastore is in-memory H2, its
   authorization rules are declared in code, and there is no IdP, no `roles`/`permissions` table and
   no multi-tenancy. A real directory or IdP is an adapter behind the same seam — not built here.
7. **Its positioning is not decided here.** Whether and how this line becomes a product is settled
   in internal decision records, not in this repository. What this repository holds is the Java
   carrier and the evidence that it reproduces the protocol.
8. **Not an evidence-package exporter.** The runtime keeps a tamper-evident audit chain and answers
   `GET /audit/verify`, which recomputes and verifies that chain over its own rows. It does **not**
   export an evidence package or an evidence root: there is no such endpoint here, and none is
   planned on this line. Under a Java host deployment, evidence packages are obtained from the
   TypeScript governance console, not from this runtime. A coverage statement that accompanies such
   a package must also carry one more fact (`D28 ④`): where the runtime is embedded in a host that
   owns the business write, that write and its audit row are not written in one transaction, so a
   crash between them leaves an executed write unaudited.
9. **Not silent about its coverage.** `GET /audit/coverage` answers what a window was read from and
   what reading it cannot show, in the same shape the TypeScript console renders. Every gap comes
   from the vendored registry, so adding one there makes it appear here with no code change. The
   deployment declares its own facts under `keelbase.coverage.*` — a standalone runtime answers "no
   host", and an embedded host that owns the business write (or runs an AI path of its own) gets the
   corresponding gap. The statement is a read for administrators and audit readers, like the rest of
   the audit chain.
10. **Not an audit-chain anchor — but it can say where its chain ends.** The contract's
    `audit-chain-anchor` (v1.22.0) is vendored here, and the runtime still neither signs nor verifies
    one: only the AI audit chain is hashed (the operation audit is a table, not a second chain), so
    `operationAudit` could only ever be `null`; neither JDK this line builds on carries SM2/SM3; and
    by decision the private key never enters a container that serves requests. What it does provide is
    the two halves that need neither — `ChainAnchorService` reads the chained tail (`rows` / `lastId`
    / `lastHash`) and compares the chain against a tail read elsewhere (`ok` / `grew` /
    `tail-missing` / `last-row-changed` / `tail-replaced`), and
    `-Dkeelbase.anchor.command=payload` prints the record's **signable subset** — five keys, with
    `publishedAt` and `sm2` to be added at publication per the schema — for a deployer to sign and
    publish. An unsigned payload is not evidence: `GET /audit/coverage` keeps reporting
    the `chain-tail-deletion` gap, which stays applicable until a deployer publishes a signed anchor
    outside the trust domain and declares it under
    `keelbase.coverage.package-has-external-anchor` — a declaration the runtime records, not one it
    verifies.

---

## Modules

Seven Maven modules with a **one-way** dependency edge, and every edge points at the core or the
protocol: `core` → `protocol`, `runtime` → `core`, `generator` → `protocol`, `springai` → `core`,
`mcp` → `core`, `demo` → `runtime` + `springai`. Nothing points back.

| Module | What | Depends on |
|---|---|---|
| `keelbase4j-protocol` | The frozen protocol — canonical JSON, audit hash chain, delegation token, risk levels, governance binding, confirmation lifecycle, and the permission/authorization wire contracts | **nothing** (JDK only) |
| `keelbase4j-core` | The embeddable core — the trust loop, the governance surface and the security chain, assembled by one auto-configuration so a host can carry it | `protocol` |
| `keelbase4j-runtime` | The governed runtime — AI operations run inside the trust loop | `core`, Spring Boot |
| `keelbase4j-generator` | Business request → Business Spec → standalone Spring Boot source | `protocol` |
| `keelbase4j-springai` | Adapter — implements the runtime's **two** AI seams with Spring AI (`ToolCallPlanner`, one plan per message; `TaskRunner`, the framework's own multi-step loop); inert unless a model is configured | `core` |
| `keelbase4j-mcp` | Adapter — the tools an MCP server advertises, governed exactly like the ones compiled in | `core` |
| `keelbase4j-demo` | Runnable deployment — runtime + adapter + **one** provider, chosen by Maven profile (`deepseek` default, `openai`, `ollama`) | `runtime`, `springai` |

`keelbase4j-protocol` is the artifact a **generated application depends on**, which is why it is
kept free of third-party dependencies: while it shared one artifact with the runtime, that library
silently carried Spring Security, and a generated app inheriting its auto-configuration locked down
every endpoint. An adapter — a model provider, an identity provider — belongs **outside** the
runtime and depends on it.

The runtime serves sixteen routes, all mounted under the reference's `/api/v1` prefix
(`server.servlet.context-path`), so a runtime-neutral frontend keeps one base URL and no
per-runtime branch:

| Method | Path | Purpose |
|---|---|---|
| POST | `/ai/chat` | planner → governed tool call |
| POST | `/ai/chat/stream` · `/admin/ai/chat/stream` | the same turn over SSE; the `/admin` path requires the admin role |
| POST | `/ai/task` | the same message as a task the framework may take several governed steps to finish; answers `available: false` where no orchestration adapter is deployed |
| POST | `/ai/confirmations/{token}` | `approve` (executes) or `decline` (writes nothing) |
| GET | `/ai/tool-effects` | recorded side effects |
| DELETE | `/ai/tool-effects/{id}` | revoke → local compensation (soft delete) |
| POST | `/ai/tool-effects/claims/{id}/release` | close a stranded write hold as unknown and put one `claim_release` row on the chain; the key stays occupied — **administrators or anyone with `update` on `ToolEffect`**, and only for holds inside their row range |
| GET | `/audit/verify` | recompute and verify the audit hash chain |
| GET | `/auth/me` | who the caller is, as this deployment knows them |
| GET | `/auth/me/permissions` | the caller's capability list, in the frozen contract shape |
| GET | `/auth/oauth/providers` | the federated providers offered here — none, and that is the answer |
| POST | `/auth/login-stats` | the login page's visit ping, answered `ok: false` on purpose: there is no sink to record it |
| GET | `/customers` | row-scoped by the caller's range |
| GET | `/app/capabilities` · `/app/provenance` | what this deployment declares about itself |
| GET | `/keelbase/status` | integration health in four dimensions — registered tools, the effective R3/R4 gate, audit rows, delegation — **administrators or a read-only audit reader** (`read` on `IntegrationStatus`); a dimension that cannot be measured reports `unknown` / `not_applicable` rather than green |

Component-by-component detail: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

---

## The generator

```text
Business description
   → BusinessSpecParser → BusinessSpec        (entities, fields, ownership rule, AI tools + risk)
   → JavaGenerator      → Spring Boot project  (real .java sources + pom.xml + README)
```

The output is **normal, editable source** — a Maven project that builds on its own, with its own
governance wiring, depending only on the frozen protocol *library* and never on a KeelBase4J
runtime service. A generated application carries the identity seam, the contract-derived
authorization (`GET /auth/me/permissions`, same path and shape as the runtime), Flyway-owned
schema, and the confirmation store — so it makes the same governance decisions the protocol
defines, without this repository in the loop. It can also be **signed into**: `POST /auth/login`
and `GET /auth/me` let the runtime-neutral console reach its workbench against a generated
application, and the session that login mints is the same delegation token the application already
verifies. That surface is off unless `KEELBASE_DEMO_PASSWORD` is injected — an application nobody
told to have a login does not get one.

Regeneration is a **three-way merge** against what the generator produced last time
(`.keelbase/baseline/`), so a hand edit survives anywhere in a file; a file the generator never
produced is left untouched and reported, and a genuine conflict is reported rather than guessed at.

```bash
bash scripts/demo-generated-app.sh    # generate → build → run → trust loop, on the artifact
bash scripts/demo-migration.sh        # the change carries existing rows
bash scripts/demo-changeability.sh    # the hand edit survives the change
```

See [What this is not](#what-this-is-not) items 2 and 3 for the boundary of this section.

---

## Portability: the second carrier

This repository is the first proof that a KeelBase implementation can be written in another
language and still be the *same* protocol, rather than a similar-looking one:

- **8 frozen vectors** are vendored under `conformance/vectors/` and reproduced assertion by
  assertion — canonical JSON (byte-faithful `JSON.stringify` sorted-key semantics, including
  UTF-16 key order and JavaScript number formatting), the audit hash chain, the delegation token,
  risk levels, governance binding, the confirmation lifecycle, and failure semantics.
- **The wire contracts are reproduced, not reinvented.** `permission-capability-list` is served in
  the frozen shape (`GET /api/v1/auth/me/permissions`); `permission-decision`,
  `org-membership-scope` and `authorization` are carried in `cn.com.keelbase.protocol` — the first
  is computed and has no endpoint of its own, and the other two travel in the runtime's stored
  identity and audit payloads rather than as endpoints. See [Contract
  coverage](#contract-coverage) and [docs/wire-object-endpoints.md](docs/wire-object-endpoints.md).
- **The vectors are a read-only snapshot.** CI's `vector-drift` job diffs them against the copy they
  are refreshed from on every push, so the snapshot cannot silently drift. They are never hand-edited
  here; the contract repository is authoritative for what they contain.

---

## Contract coverage

The snapshot under `conformance/vectors/` corresponds to contract **v1.32.0** — the tag both the CI
and the release workflows check out, and the value every jar's manifest names. **Answering for that
version is not the same as implementing every member of it.** Each position outside the answer is a
declared one, not an unfinished one:

- `audit-chain-anchor` — no signing, no verification, no route. What is here is the chained-tail
  read and the signable subset described below; what is not is a signed anchor on the wire, or a
  verification of one.
- `evidence-package` (v9 in this contract) — no export of any shape. Under a Java host deployment
  the package is obtained from the TypeScript governance console ("What this is not" item 8).
- `permission-decision` — the frozen decision is computed (`PermissionAuthorizer.decide`) but has no
  endpoint of its own; only `permission-capability-list` is on the wire.
- `claim_settle` (a word in `audit-payload` v5) and `confirmation_audience_mismatch_rejected` (a
  failure-semantics code) — accepted or declared, never produced; the paragraphs below state each
  boundary's shape.

The **complete** list of objects this runtime does not expose is the "Not served" table in
[docs/wire-object-endpoints.md](docs/wire-object-endpoints.md); this section names the ones a reader
of "answers v1.32.0" is most likely to assume are here.

The first of those needs the longest statement. `audit-chain-anchor` is the daily chain anchor: this
runtime does not sign or publish one, and there is no route (the contract defines the record and its
semantics, not an endpoint). Since 2026-11-20 it does supply the two halves that need neither a
signing key nor SM2: `ChainAnchorService` reads the AI chain's chained tail (`rows` / `lastId` /
`lastHash`), compares it against a tail read elsewhere (`ok` / `grew` / `tail-missing` /
`last-row-changed` / `tail-replaced`), and `-Dkeelbase.anchor.command=payload` prints the record's
**signable subset** — five keys, with `publishedAt` and `sm2` to be added at publication per the
schema — for a deployer to sign and publish. An unsigned payload is not the wire object and is not
evidence.

Since 2026-12-30 it also verifies a published record **offline**:
`-Dkeelbase.anchor.verify=<path>` recomputes the record's `rootDigest` from its own payload and checks
the SM2 signature against the key the verifier holds (`-Dkeelbase.anchor.public-key=<hex>`), never the
key embedded in the record — that one sits outside the signature and can be swapped with it. Without
a trusted key, without `openssl`, or without an `sm2` block the verdict is `not-checked`, never a pass.
This is a CLI step, not a route, and it does not publish anything.

Two facts decide the shape of that gap. First, the operation audit log in this repository is **not a
hash chain**: `operation_audit_logs` carries no `hash`/`prevHash` columns and rows are written
directly, so an anchor over that chain has nothing to anchor; only the AI audit chain is a real hash
chain. Second, SM2/SM3 are **not available in the JDK** — on Temurin 17 and 25 every `SM3`/`SM2`
algorithm lookup fails with `NoSuchAlgorithmException` — so any SM2 signing or verification has to use
an external tool (the verifier here shells out to the host `openssl`) or BouncyCastle, and the
specification requires the private key to stay outside the container that serves requests. Until a
deployer publishes a signed anchor from outside the trust domain and declares it under
`keelbase.coverage.package-has-external-anchor`, `packageHasExternalAnchor` stays `false` — and the
`chain-tail-deletion` gap stays applicable — and this runtime is a consumer of the protocol rather
than an implementation of the anchor member. Verification is not publication: the CLI can say a
record was signed, and clearing the gap takes the deployer's declaration that it published outside
the domain, which the runtime records without checking.

**`claim_settle` is accepted as a word, not produced as a row.** Contract v1.25.0's `audit-payload`
v5 adds `claim_settle`, so a settle decision and its refusal can be recorded under their own action
instead of under `claim_release`. `AuditAction` carries the word, and `AuditActionTest` pins that
list to the vendored v5 enum, but no production path here writes it: the runtime settles a write
claim by moving the ledger row to `settled` (`GovernedExecutionEngine` → `WriteClaimService.settle`),
and `claim_release` is written only for a release (`WriteClaimReleaseService`, `WriteClaimService`).
The TypeScript reference records two `claim_settle` rows — a settle decision and a settle refusal —
in its target-status reconciliation (`write-claim-decision.service.ts`), a path this runtime does not
have: under the 2026-12-07 A + amended D boundary it takes no external write. The word therefore
never appears on this runtime's chain; that absence is the declared boundary, not an unclassified
row. If this repository ever takes an external write, or the first project requires the action, the
change is two row writes (the settle and its refusal) plus one behaviour vector — not a new product
line.

**`confirmation_audience_mismatch_rejected` is a declared boundary, not a produced behaviour.**
`FailureSemanticsTest` reproduces the artifact's binding to the tool and exact arguments; the
runtime's tools carry no destination, `confirmation_requests` records none, and the approval tail
re-resolves the tool by name and executes. A host that can re-point a tool's target between issue and
approval — a changed MCP `server-url` under the same alias, a swapped implementation under the same
name — is not protected here. Deployments must clear pending confirmations when re-pointing a tool,
or keep the destination identity in the tool name.

## 契约覆盖

`conformance/vectors/` 下的快照对应契约 **v1.32.0** —— CI 与发布两条工作流都检出的那个 tag，也是每个 jar
清单在构建时写下的值。**应答这个版本，不等于把它的每个成员都实现了。** 落在应答之外的每一项都是**声明**，
不是没做完：

- `audit-chain-anchor` —— 不签名、不验签、没有路由。这里**有**的是下面那段说的链尾读取与可签名子集；
  **没有**的是放到 wire 上的已签名锚，或对它的验签。
- `evidence-package`（本版契约的 v9）—— 任何形态的导出都没有。Java 宿主部署下的证据包从 TypeScript
  治理控制台取得（见「What this is not」第 8 条）。
- `permission-decision` —— 冻结的决定是算出来的（`PermissionAuthorizer.decide`），但没有自己的端点；
  wire 上只有 `permission-capability-list`。
- `claim_settle`（`audit-payload` v5 里的一个词）与 `confirmation_audience_mismatch_rejected`
  （一个失败语义码）—— 前者被接纳、后者被声明，都不产出；两段边界各自的形状，下面写了。

本运行时**不**暴露的对象，**完整**清单在 [docs/wire-object-endpoints.md](docs/wire-object-endpoints.md)
的「Not served」表；本节只点出读「应答 v1.32.0」的人最容易默认为「这里有」的那几项。

第一项要写的最多。`audit-chain-anchor` 即每日链锚：本运行时既不签名也不验签，也没有路由（契约定义的是
记录与语义，不是端点）。自 2026-11-20 起，它提供不需要签名密钥、也不需要 SM2 的那两半：
`ChainAnchorService` 读 AI 审计链的已入链链尾（`rows` / `lastId` / `lastHash`），把它与一份从别处读来的
链尾对照（`ok` / `grew` / `tail-missing` / `last-row-changed` / `tail-replaced`），
`-Dkeelbase.anchor.command=payload` 打印记录的**可签名子集** —— 五个键，`publishedAt` 与 `sm2` 仍要在
发布时按 schema 补上 —— 供部署方签名并发布。未签名载荷不是 wire 对象，也不是证据。

这个缺口由两个事实决定其形状。其一，本仓的操作审计日志**不是哈希链**：`operation_audit_logs` 没有
`hash`/`prevHash` 列，行是直接写入的，故对那条链做锚没有可锚之物；只有 AI 审计链是真哈希链。其二，
JDK 内**没有 SM2/SM3** —— Temurin 17 与 25 上所有 `SM3`/`SM2` 算法查找都抛
`NoSuchAlgorithmException` —— 任何 SM2 签名或验签都必须借助外部工具或 BouncyCastle，而规格要求
私钥不得进入处理请求的容器。在信任域之外有人发布签名过的锚、并在
`keelbase.coverage.package-has-external-anchor` 下声明之前，`packageHasExternalAnchor`
保持 `false`、`chain-tail-deletion` 缺口继续适用；本运行时是该协议的消费方，而不是锚成员的实现方。
声明只被记录，不被核实。

**`claim_settle` 是已接纳的词，不是本仓产出的行。** 契约 v1.25.0 的 `audit-payload` v5 新增
`claim_settle`，使落定决定及其拒绝能记在自己的动作下，而不是挂在 `claim_release` 下。`AuditAction`
带着这个词，`AuditActionTest` 把词表钉在 vendored 的 v5 枚举上；但本仓没有任何生产写路径写它：运行时
落定一份写占位的方式是把账上行移到 `settled`（`GovernedExecutionEngine` → `WriteClaimService.settle`），
而 `claim_release` 只在释放时写（`WriteClaimReleaseService`、`WriteClaimService`）。TypeScript 参照实现
在目标状态对账里记两类 `claim_settle` 行 —— 落定决定与落定拒绝（`write-claim-decision.service.ts`），
而本仓没有这条路径：按 2026-12-07 的 A + 修订 D 边界，本仓不承接外部写。故这个词永远不会出现在本运行时
的链上；**这个缺席就是声明边界，不是一行没归类的记录**。若本仓将来承接外部写、或首个项目要求该动作，
改动是两次行写入（落定与其拒绝）加一条行为向量 —— 不是新开产品线。

**`confirmation_audience_mismatch_rejected` 是声明边界，不是本仓产出的行为。** `FailureSemanticsTest`
复现的是工件对工具与精确参数的绑定；本运行时的工具不带目的地，`confirmation_requests` 不记，批准尾段
按名字重新解析工具并执行。若宿主能在签发与批准之间改指工具目标 —— 同一别名换 MCP `server-url`、同一
名字换实现 —— 这里不提供保护。部署方改指工具时必须清空待决确认，或把目的地身份保留在工具名里。

---

## Protocol sources

The authoritative protocol lives in its own repository —
[`rain6fish/keelbase-contract`](https://github.com/rain6fish/keelbase-contract): the language-neutral
vectors, the wire-object schemas, and the single version line they share. Both runtimes consume it;
neither owns it.

- the contract repository — the vectors and schemas that decide conformance;
- `docs/protocols/ai-governance-protocol.md` in the main repository — the protocol in prose
  (§2 chain · §3 token · §4 risk levels);
- §5.1 — how an implementation self-certifies against those vectors.

The copy under `conformance/vectors/` is a snapshot; see
[conformance/vectors/README.md](conformance/vectors/README.md) for how it is refreshed.

## Repositories

Every repository in the family, with its role and status, is listed in the **KeelBase family** section
at the top of this file.

## Compatibility

The version line itself is maintained **once**, in the main repository — see its
[Compatibility table](https://github.com/rain6fish/KeelBase#-compatibility). What follows is about the
conformance snapshot, not about the version line.

The snapshot under `conformance/vectors/` has two sources, and CI checks both: the **protocol half**
comes straight from the contract repository — at the version this repository answers for, not through a
repository that consumes it — and the **scenario packs** come from the main repository, which is where
they live. The chain that once made this a **copy of a copy** is therefore gone for the protocol: the
drift gate compares the snapshot against the contract itself, so the main repository falling behind the
contract can no longer hide here either.

One action in that snapshot's closed vocabulary has no producer here: `claim_settle` is accepted as a
word but never written by this runtime. That boundary, and what would change it, is stated in
**Contract coverage** above.

## Documentation

- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) — subsystems, component versions, the trust loop, and
  the authorization/identity decisions
- [CLAUDE.md](CLAUDE.md) — the frozen rules this repository is built to (dependency direction, the
  protocol as source of truth, generated output being real source)
- [conformance/vectors/README.md](conformance/vectors/README.md) — the vendored snapshot

## License

Apache-2.0.
