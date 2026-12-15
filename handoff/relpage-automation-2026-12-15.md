# Release-page automation: design for GitHub and Gitee pages created by the tag pipeline — 发布页自动化：由 tag 流水线创建 GitHub 与 Gitee 发行版的设计

Date: 2026-12-15. Design first; later the same day, on the user's instruction, it was implemented — see
§9 for what changed and what is still open. **Nothing was pushed, no tag was cut, no release was
created or edited by this session.**

日期：2026-12-15。先做设计；同日稍后按用户指示实施——改了什么、还差什么见 §9。**本会话未推送、
未打 tag、未创建或编辑任何发行版。**

## English

### 0. What is true today (read from the files, not from memory)

- `.github/workflows/release.yml` triggers on `push: tags: ['v*']` (lines 23–26) and has one job,
  `publish` (line 47), on `ubuntu-latest`. Its only terminal action is `Deploy to Maven Central
  Portal` (lines 324–331). **It creates no GitHub Release and never calls Gitee.**
- Top-level `permissions: contents: read, actions: read` (lines 28–30). The Central deploy runs last;
  every earlier step is a gate (tag-on-main, pin parity, `mvn verify`, contract/scenario checkouts,
  drift, manifest, key publish, reactor count).
- Required secrets today (lines 12–17): `CENTRAL_TOKEN_USERNAME`, `CENTRAL_TOKEN_PASSWORD`,
  `GPG_SECRET_KEY`, `GPG_KEY_ID`, `GPG_PASSPHRASE`. **No Gitee secret exists.**
- Tag annotations already carry the frozen title shape: `git tag -l -n` shows
  `v0.1.23 — … / 写键不再依赖参数顺序，第 2 档 outbox 落地`, followed by one English paragraph and one
  Chinese paragraph. The tag body is prose, **not** the Highlights/Also format.
- The version's `CHANGELOG.md` entry is bilingual (English block, then `**中文**` block) but uses
  Added/Changed/Fixed headings, also not the release format.
- The release bodies that actually shipped (P1-02) were hand-composed from `git log` + CHANGELOG and
  carry `Highlights` / `亮点`, `Also` / `其它`, and both `Full details:` and `完整详情：` lines.
- Gitee API, measured 2026-12-15 (`handoff/gitee-v0123-verify-2026-12-15.md`):
  `GET /api/v5/repos/{owner}/{repo}/releases/tags/{tag}` → **HTTP 200 with body `null`** when absent
  (and the object when present); `POST …/releases` → 201 with `id`; `PATCH …/releases/{id}` → 200.
  All three calls are proven on the live repository; the manual run created ids 1455409/1455411/1455412.

### 1. Ordering: Central first, pages second

The page must never exist while the package does not. So page creation lives in a **second job**,
`release-pages`, with `needs: publish`. `needs` is success-gated by default, so a failed or timed-out
publish never reaches the page steps. This also keeps the publish job's permissions at `contents:
read`: the job that holds the GPG key and the Central token never gets a writable repository token.

Corollary — **do not add an early "notes file exists" gate to `publish`**. The notes file must be
inside the tagged commit, and a tag cannot be re-cut; a pre-flight gate would turn a forgotten file
into a permanently unpublishable tag. The absence is handled where it is recoverable: the page job
fails loudly and names the manual checklist, while Central stands.

### 2. Option A — the GitHub Release step

Needs: job-level `permissions: contents: write`; `GH_TOKEN: ${{ github.token }}`; `gh` is preinstalled
on `ubuntu-latest`. No extra secret.

Idempotent upsert, with the absence test being a **literal 404 only**:

```bash
tag="$1"
if gh api --silent "repos/$GITHUB_REPOSITORY/releases/tags/$tag" 2>/tmp/err; then
  gh release edit "$tag" --title "$title" --notes-file "$body"      # exist → edit
else
  grep -q 'HTTP 404' /tmp/err || { echo "GitHub API failed, not absent"; exit 1; }
  gh release create "$tag" --verify-tag --title "$title" --notes-file "$body"
fi
```

Why the 404 test is explicit: `gh release view` exits non-zero for "not found" *and* for transport
errors. Treating any non-zero as "absent" turns a network blip into a duplicate-create attempt.

`--verify-tag` refuses to invent a tag. No `--target` is passed: the release follows the pushed tag,
so the tagged commit is not touched. No draft, no asset uploads (Central is the distribution channel).
A release created by `GITHUB_TOKEN` does not start other workflows; this repository has none keyed on
`release`, so nothing cascades.

### 3. Option B — the Gitee release step

Needs: one new repository secret `GITEE_TOKEN` (personal access token, scope `projects`; owner or
admin of `rain6fish/KeelBase4J`). The token the manual run used lives at `~/.gitee-release-token` on
the developer machine and still authenticates; the user would paste it into the GitHub secret. It is
**not** in the repository today.

Upsert, using the proven "200 + null means absent" shape:

```bash
tag="$1"; peeled=$(git rev-parse "$tag^{commit}")
res=$(curl -fsS --retry 5 --retry-delay 5 --retry-all-errors --max-time 30 \
      "https://gitee.com/api/v5/repos/$GITEE_REPO/releases/tags/$tag")   # GET is safe to retry
id=$(printf '%s' "$res" | jq -r 'if . == null then empty else .id end')
if [ -n "$id" ]; then
  curl -fsS --retry 5 --retry-delay 5 --retry-all-errors --max-time 30 -X PATCH \
    "https://gitee.com/api/v5/repos/$GITEE_REPO/releases/$id" \
    --data-urlencode "access_token=$GITEE_TOKEN" \
    --data-urlencode "name=$title" --data-urlencode "body@$body"
else
  curl -fsS --max-time 30 -X POST "https://gitee.com/api/v5/repos/$GITEE_REPO/releases" \
    --data-urlencode "access_token=$GITEE_TOKEN" \
    --data-urlencode "tag_name=$tag" --data-urlencode "name=$title" \
    --data-urlencode "body@$body" --data-urlencode "target_commitish=$peeled" \
    --data-urlencode "prerelease=false"
fi
```

- `PATCH` sends only `name`/`body`: `tag_name` and `target_commitish` are never re-sent, so the tag
  and its target cannot move. `POST` pins `target_commitish` to the tag's peeled commit — the same
  value the manual run used.
- `--data-urlencode 'body@file'` sends the file as one form field; backticks, brackets and newlines
  need no escaping (proven in P1-02).
- **POST is not retried blindly.** If a POST times out or answers 5xx, the state is unknown; re-GET by
  tag first, and only POST again when the GET still answers `null`. A blind retry is how a duplicate
  page would be created.
- `prerelease=false`. Gitee's release object is the page; there are no assets (the previous 16 pages
  have none either).

### 4. Body source and format checks

**Recommended source: a per-release notes file committed at tag time** —
`docs/releases/vX.Y.Z.md` (new `docs/releases/` directory). It is the only source that can carry the
frozen format exactly, is reviewable in the PR that cuts the tag, travels inside the tagged commit,
and is testable offline.

File shape (one file per version, UTF-8, LF):

```markdown
v0.1.24 — <English title> / <中文标题>
<!-- body -->
Highlights

* …

Also

* …

Full details: [CHANGELOG.md](https://github.com/rain6fish/KeelBase4J/blob/v0.1.24/CHANGELOG.md)

亮点

* …

其它

* …

完整详情：[CHANGELOG.md](https://github.com/rain6fish/KeelBase4J/blob/v0.1.24/CHANGELOG.md)
<!-- /body -->
```

Why not the tag annotation: it is prose (one English paragraph + one Chinese paragraph) and v0.1.23's
annotation predates the W44 stage-3 line that the CHANGELOG and both pages now carry. Why not raw
CHANGELOG: its Added/Changed headings are not the frozen Highlights/Also 版式. A reader can compare
the notes file with the CHANGELOG entry; the pipeline cannot.

Checks run by the script **before any page is created** (failure stops the page job, never Central):

1. The file exists in the tagged tree; if not, exit 78 with `::error::` and the manual checklist
   (recoverable: create the page by hand; do not re-cut the tag).
2. Line 1 matches `^v<X.Y.Z> — .+ / .+$`; the tag's first annotation line, when present, is compared
   and any difference is a warning, not a failure (the notes file is authoritative for the page).
3. Body contains `^Highlights$`, `^亮点$`, one `Full details:` line and one `完整详情：` line, and
   `Highlights` precedes `亮点` (English block first, Chinese block second).
4. `grep -c $'\xEF\xBF\xBD'` on title and body is 0 (U+FFFD).
5. `git rev-parse "$tag^{commit}"` resolves; the tag exists locally (checkout with `fetch-depth: 0`).

### 5. Failure handling, partial success, retry, rollback

| Situation | Behaviour |
|---|---|
| Central deploy fails | `release-pages` never runs (`needs`); nothing to clean up |
| GitHub page fails (API/5xx) | Bounded retries on GET; explicit-404 absence test; job red, Gitee step does not run |
| GitHub page ok, Gitee fails | Job red; re-run **only the failed jobs** — the upsert edits the existing GitHub page instead of duplicating it |
| Gitee token missing or expired | Step fails with `::error::` naming the manual checklist; Central and the GitHub page stand |
| Ambiguous POST outcome | Re-GET by tag before retrying POST |
| Body wrong but page exists | Fix the notes file and re-run the page job, or edit the page; **never re-cut the tag** |
| Page created wrongly | Edit it; delete only on explicit user instruction (`gh release delete` / Gitee `DELETE /releases/{id}`), since pages are visible and shared |
| Re-running the whole workflow | Avoids nothing and risks Central rejecting a duplicate deployment; re-run the failed job instead |

The verify step (same job, after both creates) re-reads both pages: body equals the notes file after
stripping trailing blank lines (P1-02 saw two extra trailing newlines on Gitee), GitHub
`target_commitish` and Gitee `target_commitish` equal `git rev-parse "$tag^{commit}"`, U+FFFD count 0.

### 6. Minimal diff shape (not applied)

`.github/workflows/release.yml` — one comment line in the secrets header, one new job; nothing inside
`publish` changes:

```yaml
# Required repository secrets (…): add
#   GITEE_TOKEN — Gitee personal access token, scope `projects`

  release-pages:
    name: Create the release pages (GitHub, Gitee)
    needs: publish
    runs-on: ubuntu-latest
    permissions:
      contents: write
    timeout-minutes: 10
    steps:
      - uses: actions/checkout@v5
        with:
          fetch-depth: 0
      - name: GitHub release page — create, or edit the body it already has
        env:
          GH_TOKEN: ${{ github.token }}
        run: bash scripts/release-pages.sh github "$GITHUB_REF_NAME"
      - name: Gitee release page — create, or edit the body it already has
        env:
          GITEE_TOKEN: ${{ secrets.GITEE_TOKEN }}
        run: bash scripts/release-pages.sh gitee "$GITHUB_REF_NAME"
      - name: Both pages carry the notes file, verbatim
        env:
          GH_TOKEN: ${{ github.token }}
          GITEE_TOKEN: ${{ secrets.GITEE_TOKEN }}
        run: bash scripts/release-pages.sh verify "$GITHUB_REF_NAME"
```

One new script `scripts/release-pages.sh` with four subcommands — `check`, `github`, `gitee`, `verify`
— and a `--self-test` for the title/body extraction and the U+FFFD test, following the repository's
gate convention (`publish-signing-key.sh --self-test`, `check-jdk-build.sh --self-test`). The script
makes no `git tag` / `git push` call at all.

### 7. Stop conditions and open items

Stop conditions (per the task): **the user has not added `GITEE_TOKEN`** — true today — or **Gitee's
POST on an existing tag turns out not to be safely refused** (unverified; an existing page is reached
through GET first, but the duplicate-creation semantics of POST are not proven). Either one ⇒ ship
the manual checklist only, which is the current P1-02 path and still works.

Open items for the user:

1. Add `GITEE_TOKEN` to the repository secrets?
2. Accept the new `docs/releases/vX.Y.Z.md` convention (one notes file committed before the tag)?
3. Should the Gitee page's `Full details` link stay on the GitHub blob (P1-02's draft) or switch host
   to Gitee (the Gitee blob route was not verified as 200 for scripted clients)?
4. Verify once, before enabling, that `POST /releases` with a tag that already has a page is refused
   rather than duplicating — this is the only idempotency assumption not backed by a reading.

### 8. Verified vs not verified

Verified: release.yml structure, permissions, secrets, trigger, deploy position; tag annotation shape
for v0.1.21–v0.1.23; CHANGELOG entry shape; Gitee GET-null / POST-201 / PATCH-200 readings and the
manual creation ids; current absence of any Gitee secret in the workflow header.

Not verified: Gitee POST against an existing tag; Gitee API rate limits; whether `gh api --silent`
prints `HTTP 404` in the exact form the script greps (the implementation must confirm it before
relying on it); `docs/releases/` has no precedent in this repository.

### 9. Implementation (2026-12-15, after the user said "按方案实施")

Changed, all uncommitted:

- `.github/workflows/release.yml` — `GITEE_TOKEN` added to the secrets header (English list mirrored in
  Chinese), and a new `release-pages` job after `publish`: `needs: publish`, `permissions: contents:
  write`, three steps calling the script. Nothing inside `publish` changed.
- `scripts/release-pages.sh` (new) — `check`, `github`, `gitee`, `verify`, `--self-test`; exit codes
  0/1/2/78; no `git tag`/`git push` anywhere.
- `docs/releases/README.md` (new) — the per-tag notes convention and template.

Verified: `--self-test` 10/10; `bash -n`; `release.yml` parses as YAML; `check-pin-lag.sh
--pins-only --strict` still passes; the `release-gate` assertions on `release.yml` (bounded keyserver
step, no bare `--send-keys`) still hold. `verify v0.1.23` was run against the live pages with the body
from P1-02: both pages matched the file and the tag still points at `9f47dec0…`. That run found and
fixed two portability traps: a Windows `python3` that is the Store stub (now the first interpreter that
actually runs is used) and Windows Python's code-page stdout (now pinned to UTF-8).

Not verified: `github create/edit` and `gitee create` were not executed — they would write to the live
pages and a tag was not being cut. `gh release edit` and the Gitee PATCH are untested code paths.

Open: `GITEE_TOKEN` is still not a repository secret (`gh secret list` shows only the five Central/GPG
ones), so the first release after this change will show `release-pages` red until it is added or the
page is created by hand. Nothing was committed or pushed.

## 中文

### 0. 现状（读自文件，不凭记忆）

- `.github/workflows/release.yml` 由 `push: tags: ['v*']` 触发（23–26 行），只有一个 job `publish`
  （47 行），跑在 `ubuntu-latest`；唯一的终态动作是 `Deploy to Maven Central Portal`（324–331 行）。
  **它不创建 GitHub Release，也从不调用 Gitee。**
- 顶层权限是 `contents: read, actions: read`（28–30 行）。Central 部署在最后；此前每一步都是门禁
  （tag 在 main、pin 一致、`mvn verify`、契约/场景仓检出、漂移、清单、公钥发布、reactor 计数）。
- 现行必需的 secrets（12–17 行）：`CENTRAL_TOKEN_USERNAME`、`CENTRAL_TOKEN_PASSWORD`、
  `GPG_SECRET_KEY`、`GPG_KEY_ID`、`GPG_PASSPHRASE`。**没有任何 Gitee secret。**
- tag 注解已经带着定稿的标题形状：`git tag -l -n` 显示
  `v0.1.23 — … / 写键不再依赖参数顺序，第 2 档 outbox 落地`，后接一整段英文和一整段中文。tag 正文是
  散文，**不是** Highlights/Also 版式。
- 该版本的 `CHANGELOG.md` 条目是双语的（英文块、再 `**中文**` 块），但用小节标题 Added/Changed/Fixed，
  同样不是发布版式。
- 实际发出去的发布正文（P1-02）是照 `git log` + CHANGELOG 手编的，带 `Highlights` / `亮点`、
  `Also` / `其它`，以及 `Full details:` 与 `完整详情：` 两行。
- Gitee API，2026-12-15 实测（`handoff/gitee-v0123-verify-2026-12-15.md`）：
  `GET /api/v5/repos/{owner}/{repo}/releases/tags/{tag}` 查无时返回 **HTTP 200 + 正文 `null`**（存在时返回
  对象）；`POST …/releases` → 201 带 `id`；`PATCH …/releases/{id}` → 200。三个调用都在真仓上验过；
  手工那次建出 1455409/1455411/1455412。

### 1. 顺序：先 Central，后建页

页不该先于包存在。所以建页放在**第二个 job** `release-pages`，`needs: publish`。`needs` 默认只在成功时
放行，发布失败或超时都到不了建页步骤。这同时也让 publish job 的权限保持 `contents: read`——握着 GPG
私钥与 Central 凭据的那个 job，拿不到可写的仓库令牌。

推论——**不要在 `publish` 里加「notes 文件存在」的前置门禁**。notes 文件必须在那次 tag 的提交里，而 tag
重打不了；前置门禁会把「忘了写文件」变成「这个 tag 永远发不出去」。缺席要在可恢复的地方处理：建页 job
红着失败并点名手工清单，Central 已经发布的不受影响。

### 2. 方案 A —— GitHub Release 步骤

需要：job 级 `permissions: contents: write`；`GH_TOKEN: ${{ github.token }}`；`ubuntu-latest` 自带 `gh`。
不需要新 secret。

幂等 upsert，「查无」只认**字面 404**：

```bash
tag="$1"
if gh api --silent "repos/$GITHUB_REPOSITORY/releases/tags/$tag" 2>/tmp/err; then
  gh release edit "$tag" --title "$title" --notes-file "$body"      # 已存在 → 改正文
else
  grep -q 'HTTP 404' /tmp/err || { echo "GitHub API failed, not absent"; exit 1; }
  gh release create "$tag" --verify-tag --title "$title" --notes-file "$body"
fi
```

为什么 404 要显式判：`gh release view` 对「查无」和「网络错误」都非零退出。把任何非零当成「查无」，
等于把一次网络抖动变成一次重复创建。

`--verify-tag` 拒绝凭空造 tag。不传 `--target`：发行版跟随已推送的 tag，tagged 提交不会被碰。不设 draft、
不传附件（分发渠道是 Central）。`GITHUB_TOKEN` 建出的发行版不会触发其它 workflow；本仓没有 `release`
触发的 workflow，不会连锁。

### 3. 方案 B —— Gitee 发行版步骤

需要：一个新的仓库 secret `GITEE_TOKEN`（私人令牌，scope `projects`；须是 `rain6fish/KeelBase4J` 的
所有者或管理员）。手工那次用的令牌在开发机 `~/.gitee-release-token`，2026-12-15 仍能认证，由用户粘进
GitHub secret。**它今天不在仓库里。**

upsert，用已实测的「200 + null 即查无」形状：

```bash
tag="$1"; peeled=$(git rev-parse "$tag^{commit}")
res=$(curl -fsS --retry 5 --retry-delay 5 --retry-all-errors --max-time 30 \
      "https://gitee.com/api/v5/repos/$GITEE_REPO/releases/tags/$tag")   # GET 可放心重试
id=$(printf '%s' "$res" | jq -r 'if . == null then empty else .id end')
if [ -n "$id" ]; then
  curl -fsS --retry 5 --retry-delay 5 --retry-all-errors --max-time 30 -X PATCH \
    "https://gitee.com/api/v5/repos/$GITEE_REPO/releases/$id" \
    --data-urlencode "access_token=$GITEE_TOKEN" \
    --data-urlencode "name=$title" --data-urlencode "body@$body"
else
  curl -fsS --max-time 30 -X POST "https://gitee.com/api/v5/repos/$GITEE_REPO/releases" \
    --data-urlencode "access_token=$GITEE_TOKEN" \
    --data-urlencode "tag_name=$tag" --data-urlencode "name=$title" \
    --data-urlencode "body@$body" --data-urlencode "target_commitish=$peeled" \
    --data-urlencode "prerelease=false"
fi
```

- `PATCH` 只送 `name`/`body`：`tag_name` 与 `target_commitish` 从不重发，tag 与其 target 动不了。`POST`
  把 `target_commitish` 钉在 tag 的 peel 提交上——与手工那次取值相同。
- `--data-urlencode 'body@file'` 把文件当一个表单字段发；反引号、方括号、换行都不用转义（P1-02 已验）。
- **POST 不盲目重试。** 超时或 5xx 时状态未知；先按 tag 重 GET，仍为 `null` 才再 POST。盲目重试正是造出
  重复页的路子。
- `prerelease=false`。Gitee 的 release 对象就是那个页面；不传附件（此前 16 页也都没有）。

### 4. 正文来源与格式检查

**推荐来源：tag 时刻提交进仓的每版 notes 文件**——`docs/releases/vX.Y.Z.md`（新建 `docs/releases/`）。
它是唯一能逐字承载定稿版式的来源，能在那笔切 tag 的 PR 里被审，跟着 tag 提交走，且可离线测试。

文件形状（一版一个，UTF-8，LF）：

```markdown
v0.1.24 — <English title> / <中文标题>
<!-- body -->
Highlights

* …

Also

* …

Full details: [CHANGELOG.md](https://github.com/rain6fish/KeelBase4J/blob/v0.1.24/CHANGELOG.md)

亮点

* …

其它

* …

完整详情：[CHANGELOG.md](https://github.com/rain6fish/KeelBase4J/blob/v0.1.24/CHANGELOG.md)
<!-- /body -->
```

为什么不用 tag 注解：它是散文（一整段英文 + 一整段中文），而 v0.1.23 的注解早于 CHANGELOG 与两个页面
现在都带着的 W44 第 3 档那一条。为什么不用 CHANGELOG 原文：它的 Added/Changed 小节标题不是定稿的
Highlights/Also 版式。人能拿 notes 文件与 CHANGELOG 条目对照；流水线不能。

脚本在**建任何页之前**做这些检查（失败只让建页 job 停，永远不影响 Central）：

1. 文件在那次 tag 的树里；不在则以 `::error::` 退出 78 并给出手工清单（可恢复：手工建页；别重打 tag）。
2. 第 1 行匹配 `^v<X.Y.Z> — .+ / .+$`；当 tag 注解首行存在时与之比对，差异只作警告不作失败（页以
   notes 文件为准）。
3. 正文含 `^Highlights$`、`^亮点$`、一行 `Full details:`、一行 `完整详情：`，且 `Highlights` 在 `亮点`
   之前（英文块在前、中文块在后）。
4. 标题与正文上 `grep -c $'\xEF\xBF\xBD'` 为 0（U+FFFD）。
5. `git rev-parse "$tag^{commit}"` 能解析；tag 在本地（检出用 `fetch-depth: 0`）。

### 5. 失败处理、部分成功、重试、回滚

| 情形 | 行为 |
|---|---|
| Central 部署失败 | `release-pages` 根本不跑（`needs`）；无需清理 |
| GitHub 建页失败（API/5xx） | GET 有界重试；查无只认显式 404；job 红，Gitee 步骤不跑 |
| GitHub 成了、Gitee 失败 | job 红；**只重跑失败的 job** —— upsert 会改已存在的 GitHub 页而不是再造一个 |
| Gitee 令牌缺失或过期 | 步骤以 `::error::` 失败并点名手工清单；Central 与 GitHub 页保持 |
| POST 结果未知 | 先按 tag 重 GET，再决定是否重 POST |
| 正文有误但页已存在 | 改 notes 文件后重跑建页 job，或直接改页；**绝不重打 tag** |
| 页建错了 | 改；只有用户明确指示才删（`gh release delete` / Gitee `DELETE /releases/{id}`），页是公开共享状态 |
| 重跑整个 workflow | 什么也省不掉，还会让 Central 面对重复部署；应当重跑失败的 job |

verify 步骤（同 job，两个创建之后）回读两页：正文去掉行尾空行后与 notes 文件逐字相等（P1-02 见过
Gitee 多两个行尾换行）；GitHub 与 Gitee 的 `target_commitish` 都等于 `git rev-parse "$tag^{commit}"`；
U+FFFD 计数 0。

### 6. 最小 diff 形状（未施加）

`.github/workflows/release.yml` —— 注释里加一行 secret、加一个新 job；`publish` 内**一个字不改**：

```yaml
# Required repository secrets (…): add
#   GITEE_TOKEN — Gitee personal access token, scope `projects`

  release-pages:
    name: Create the release pages (GitHub, Gitee)
    needs: publish
    runs-on: ubuntu-latest
    permissions:
      contents: write
    timeout-minutes: 10
    steps:
      - uses: actions/checkout@v5
        with:
          fetch-depth: 0
      - name: GitHub release page — create, or edit the body it already has
        env:
          GH_TOKEN: ${{ github.token }}
        run: bash scripts/release-pages.sh github "$GITHUB_REF_NAME"
      - name: Gitee release page — create, or edit the body it already has
        env:
          GITEE_TOKEN: ${{ secrets.GITEE_TOKEN }}
        run: bash scripts/release-pages.sh gitee "$GITHUB_REF_NAME"
      - name: Both pages carry the notes file, verbatim
        env:
          GH_TOKEN: ${{ github.token }}
          GITEE_TOKEN: ${{ secrets.GITEE_TOKEN }}
        run: bash scripts/release-pages.sh verify "$GITHUB_REF_NAME"
```

新增一个脚本 `scripts/release-pages.sh`，四个子命令——`check`、`github`、`gitee`、`verify`——外加一个
`--self-test` 覆盖标题/正文抽取与 U+FFFD 检查，沿用本仓门禁的惯例（`publish-signing-key.sh --self-test`、
`check-jdk-build.sh --self-test`）。脚本里不出现任何 `git tag` / `git push`。

### 7. 停止条件与未决项

停止条件（按任务）：**用户尚未添加 `GITEE_TOKEN`**——今天就是如此——或**Gitee 对已存在 tag 的 POST
确认不了是安全拒绝**（未验证；已有页会先经 GET 到达，但 POST 的重复创建语义没有读数）。任一成立 ⇒
只出手工清单，也就是 P1-02 现在那条路，仍然可用。

需用户决定：

1. 是否把 `GITEE_TOKEN` 加进仓库 secrets？
2. 是否接受 `docs/releases/vX.Y.Z.md` 这个新约定（切 tag 前提交一份 notes 文件）？
3. Gitee 页的 `Full details` 链接留在 GitHub blob（P1-02 草案）还是换到 Gitee 主机（Gitee blob 对
   脚本请求未确认 200）？
4. 启用前验证一次：对已有页的 tag 发 `POST /releases` 是报错拒绝而不是重复建页——这是唯一一条没有
   读数支撑的幂等假设。

### 8. 核过与未核

核过：release.yml 的结构、权限、secrets、触发、部署位置；v0.1.21–v0.1.23 的 tag 注解形状；CHANGELOG
条目形状；Gitee GET-null / POST-201 / PATCH-200 读数与手工创建的 id；workflow 头里目前没有 Gitee secret。

未核：对已存在 tag 的 Gitee POST；Gitee API 限流；`gh api --silent` 是否确实以脚本 grep 的那种形式打印
`HTTP 404`（实现时要先确认再依赖）；`docs/releases/` 在本仓没有先例。

### 9. 实施记录（2026-12-15，用户说「按方案实施」之后）

改动，全部未提交：

- `.github/workflows/release.yml` —— secrets 头里加了 `GITEE_TOKEN`（英文清单按整块镜像补了中文），
  `publish` 之后新增 `release-pages` job：`needs: publish`、`permissions: contents: write`、三步都调用
  脚本。`publish` 内一个字未改。
- `scripts/release-pages.sh`（新增）—— `check`、`github`、`gitee`、`verify`、`--self-test`；退出码
  0/1/2/78；脚本里不出现任何 `git tag` / `git push`。
- `docs/releases/README.md`（新增）—— 每 tag 一份 notes 文件的约定与模板。

核过：`--self-test` 10/10；`bash -n`；`release.yml` 能被 YAML 解析；`check-pin-lag.sh --pins-only
--strict` 仍通过；`release-gate` 对 `release.yml` 的两条断言（有界的 keyserver 步骤、没有裸
`--send-keys`）仍成立。`verify v0.1.23` 用 P1-02 的正文对线上两页真跑了一遍：两页都与文件一致，tag 仍
指向 `9f47dec0…`。这次真跑抓到并修掉两个可移植性坑：Windows 上 `python3` 是 Store 占位程序（改为取第一个
真能执行的解释器）、Windows Python 的 stdout 走代码页（改为钉死 UTF-8）。

未核：`github create/edit` 与 `gitee create` 都没真跑——它们会写线上页，而本次没有切 tag。
`gh release edit` 与 Gitee PATCH 仍是未执行的代码路径。

未决：`GITEE_TOKEN` 仍不是仓库 secret（`gh secret list` 只有 Central/GPG 那五条），所以这次改动之后的
第一次发布里 `release-pages` 会红，直到加进 secret 或手工建页。未提交、未推送。
