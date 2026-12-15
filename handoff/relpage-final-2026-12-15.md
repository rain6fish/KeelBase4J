# Release pages, final verification: all six pages match the drafts — 发布页最终核验：六页与草案一致

Date: 2026-12-15. Read-only verification plus this handoff file. No release was edited, no tag was
touched, nothing was pushed or committed. Drafts: `handoff/p1-02-release-pages-2026-12-15.md`;
creation and first read-back: `handoff/gitee-v0123-verify-2026-12-15.md`.

日期：2026-12-15。只读核验加本交接件。未编辑任何发行版、未动 tag、未推送或提交。草案见
`handoff/p1-02-release-pages-2026-12-15.md`；补建与首次回读见
`handoff/gitee-v0123-verify-2026-12-15.md`。

## English

### 1. Six pages, live state

Bodies were compared programmatically against the `<!-- body:… -->` blocks in the draft file.
`rstrip` equality means the only difference is trailing newlines.

| Version | GitHub title | GitHub body | Gitee title | Gitee body | Gitee page (browser UA) |
|---|---|---|---|---|---|
| v0.1.21 | exact match | matches draft (1 trailing `\n`) | exact match | matches draft (1 trailing `\n`) | 200 |
| v0.1.22 | exact match | matches draft (1 trailing `\n`); corrected wording present | exact match | matches draft (1 trailing `\n`) | 200 |
| v0.1.23 | exact match | matches draft (2 trailing `\n`) | exact match | matches draft (2 trailing `\n`) | 200 |

- GitHub and Gitee bodies are **byte-identical to each other** for each version (exact string
  equality, trailing newlines included).
- v0.1.22 carries the corrected line "The reactor opened at `0.1.22-SNAPSHOT` ahead of this release"
  on both hosts; the earlier "after this release" wording is gone.
- No U+FFFD in any of the six bodies.
- Gitee releases: `1455409` v0.1.21 → `e8e9cad1…`, `1455411` v0.1.22 → `8e6591fb…`, `1455412`
  v0.1.23 → `dba3a562…`; all `prerelease=false`.
- GitHub releases: all three `isDraft=false`, `isPrerelease=false`; published
  2026-12-14T12:19:08Z (v0.1.21), 12:18:59Z (v0.1.22), 12:10:22Z (v0.1.23). Their `createdAt`
  values are 2026-11-26 / 2026-11-30 / 2026-12-14 — they sat as drafts until 2026-12-14.
- `https://gitee.com/rain6fish/KeelBase4J/releases/latest` → 302 → `/releases/tag/v0.1.23`.

### 2. W44 stage-3 drain guard

| Version | GitHub body | Gitee body | v0.1.23 tag message |
|---|---|---|---|
| v0.1.21 | 0 hits (not this release's content) | 0 hits | — |
| v0.1.22 | 0 hits (not this release's content) | 0 hits | — |
| v0.1.23 | 1× `drain guards`, 1× `排空守卫` | 1× `drain guards`, 1× `排空守卫` | 0 hits |

The guard is present in both v0.1.23 release bodies, in both language blocks. The live Gitee page
renders both hits (checked in the HTML). The tag message does not mention it — expected: the tag is
frozen and must not be re-cut. Only release bodies carry the correction.

### 3. Remaining differences

**None that warrant an edit.** The only textual-adjacent difference is trailing newlines: the draft
blocks end without a final newline, while the stored bodies end with one (v0.1.21, v0.1.22) or two
(v0.1.23). That is a paste artefact, not a content difference; it renders identically.

No `gh release edit` and no Gitee `PATCH` is needed. Command shapes, for a future drift only (**not
executed here**):

```bash
# GitHub body repair
awk '/^<!-- body:v0.1.22 -->$/{f=1;next}/^<!-- \/body -->$/{f=0}f' \
  handoff/p1-02-release-pages-2026-12-15.md > /tmp/body-v0.1.22.md
gh release edit v0.1.22 --notes-file /tmp/body-v0.1.22.md

# Gitee body repair (id 1455411 = v0.1.22); token from ~/.gitee-release-token, never inline
curl -sS -X PATCH 'https://gitee.com/api/v5/repos/rain6fish/KeelBase4J/releases/1455411' \
  --data-urlencode "access_token=$GITEE_TOKEN" \
  --data-urlencode 'body@/tmp/body-v0.1.22.md'
```

### 4. Tags unchanged

Local, Gitee `ls-remote` and GitHub tag refs agree:

| Version | tag object | peels to |
|---|---|---|
| v0.1.21 | `edb27b14875d93ab27985c62e1af44ab593b13bf` | `e8e9cad1596c6319f25a4abc200253ed20d8ae7f` |
| v0.1.22 | `4c5e5d18a567b33a5beba81c2b0b7bc51a46419f` | `8e6591fbd2d248d8e848c91976fe39f970a3c5fd` |
| v0.1.23 | `9f47dec019316812ab772e8550ad0e7cab1fdc56` | `dba3a5627ff15d5bc56eab036bd5bc993206c9b0` |

### 5. Verified / not verified

Verified: three GitHub release bodies, titles, draft/prerelease flags and published timestamps via
`gh`; three Gitee release objects via `/api/v5/.../releases/tags/<tag>` (HTTP 200 each), including
ids, `target_commitish`, `prerelease` and bodies; cross-host body equality; W44 guard hits; Gitee
page HTML for v0.1.23; Gitee page codes for all three and the `latest` redirect; tag SHAs on Gitee
and GitHub plus local tag objects.

Not verified in the synchronous run: **GitHub HTML page HTTP codes** — direct `github.com:443` was
unreachable from this host then (connect timeout; `api.github.com` answers 200 and `gh` works). A
background probe later the same day reached GitHub intermittently: `/releases/tag/v0.1.23` answered
**200**, while v0.1.21 and v0.1.22 ended in `Connection was reset` (curl exit 56, code `000`). So the
v0.1.23 page is confirmed as rendered; the v0.1.21 / v0.1.22 HTML pages remain unconfirmed in this
run, though their release objects answer 200. The sibling handoff recorded all three GitHub pages at
200 on 2026-12-15. Also not re-checked: Gitee blob link status (405 to scripted clients, known from
the draft handoff) and the exact Gitee UI labels.

## 中文

### 1. 六页实时状态

正文用程序对照草案文件里的 `<!-- body:… -->` 块。`rstrip` 相等表示唯一差别是行尾换行。

| 版本 | GitHub 标题 | GitHub 正文 | Gitee 标题 | Gitee 正文 | Gitee 页面（浏览器 UA） |
|---|---|---|---|---|---|
| v0.1.21 | 逐字一致 | 与草案一致（1 个行尾 `\n`） | 逐字一致 | 与草案一致（1 个行尾 `\n`） | 200 |
| v0.1.22 | 逐字一致 | 与草案一致（1 个行尾 `\n`），更正后的措辞在 | 逐字一致 | 与草案一致（1 个行尾 `\n`） | 200 |
| v0.1.23 | 逐字一致 | 与草案一致（2 个行尾 `\n`） | 逐字一致 | 与草案一致（2 个行尾 `\n`） | 200 |

- 每版的 GitHub 与 Gitee 正文**彼此逐字节相同**（含行尾换行，精确字符串相等）。
- v0.1.22 在两个宿主上都是更正后的「The reactor opened at `0.1.22-SNAPSHOT` ahead of this
  release」；早前「after this release」的写法已不在。
- 六份正文均无 U+FFFD。
- Gitee 发行版：`1455409` v0.1.21 → `e8e9cad1…`、`1455411` v0.1.22 → `8e6591fb…`、`1455412`
  v0.1.23 → `dba3a562…`；均 `prerelease=false`。
- GitHub 发行版：三版均 `isDraft=false`、`isPrerelease=false`；发布时间
  2026-12-14T12:19:08Z（v0.1.21）、12:18:59Z（v0.1.22）、12:10:22Z（v0.1.23）。它们的 `createdAt`
  分别是 2026-11-26 / 2026-11-30 / 2026-12-14 —— 在 2026-12-14 之前一直是草稿。
- `https://gitee.com/rain6fish/KeelBase4J/releases/latest` → 302 → `/releases/tag/v0.1.23`。

### 2. W44 第 3 档排空守卫

| 版本 | GitHub 正文 | Gitee 正文 | v0.1.23 tag 正文 |
|---|---|---|---|
| v0.1.21 | 0 命中（不属该版内容） | 0 命中 | — |
| v0.1.22 | 0 命中（不属该版内容） | 0 命中 | — |
| v0.1.23 | `drain guards` 1 次、`排空守卫` 1 次 | `drain guards` 1 次、`排空守卫` 1 次 | 0 命中 |

守卫在两版 v0.1.23 发布正文的中英两块里都在。Gitee 页面 HTML 实测两处都渲染出来。tag 正文没有它
——符合预期：tag 冻结、不得重打；只有发布正文承载这处补充。

### 3. 仍存在的差异

**没有需要编辑的差异。** 唯一接近差异的是行尾换行：草案块末尾没有换行，而线上正文末尾有一个
（v0.1.21、v0.1.22）或两个（v0.1.23）。这是粘贴产物，不是内容差异，渲染无区别。

不需要 `gh release edit`，也不需要 Gitee `PATCH`。命令形状仅备将来真出现漂移时使用（**本次未执行**），
见英文块 §3。

### 4. tag 未变

本地、Gitee `ls-remote` 与 GitHub tag ref 三者一致，SHA 见英文块 §4 的表。

### 5. 核过与未核

核过：三版 GitHub 正文、标题、草稿/预发布标志与发布时间（经 `gh`）；三版 Gitee 发行版对象
（`/api/v5/.../releases/tags/<tag>` 每个 HTTP 200），含 id、`target_commitish`、`prerelease` 与正文；
跨宿主正文相等；W44 守卫命中；Gitee v0.1.23 页面 HTML；Gitee 三版页面码与 `latest` 跳转；Gitee 与
GitHub 的 tag SHA 及本地 tag 对象。

同步核验时未核：**GitHub 页面的 HTML HTTP 码**——当时本机直连 `github.com:443` 不可达（连接超时；
`api.github.com` 回 200、`gh` 可用）。同日后台探测显示 GitHub 是间歇可达的：`/releases/tag/v0.1.23`
回 **200**，v0.1.21 与 v0.1.22 以 `Connection was reset` 结束（curl 退出码 56、状态码 `000`）。故
v0.1.23 页面已确认渲染；v0.1.21 / v0.1.22 的 HTML 页本次仍未确认，但它们的发行版对象回 200。同组
交接件在 2026-12-15 记录过三个 GitHub 页面均 200。另未复测：Gitee blob 链接状态（脚本客户端 405，
草案交接件已记）与 Gitee 网页按钮文案。
