# Release notes — one file per tag — 发布正文——每个 tag 一份文件

The release page (GitHub Release and the Gitee 发行版) is built from a file in this directory whose
name is the tag: `docs/releases/v0.1.24.md` for tag `v0.1.24`. The file must be **committed before the
tag is cut** — the tag cannot be re-cut, so a file added afterwards cannot reach the tagged tree, and
the pipeline falls back to the manual checklist.

发布页（GitHub Release 与 Gitee 发行版）由本目录下以 tag 命名的文件生成：tag `v0.1.24` 对应
`docs/releases/v0.1.24.md`。这个文件必须**在打 tag 之前提交**——tag 重打不了，事后补的文件进不了
tagged 树，流水线只能回退到手工清单。

## Shape — 形状

```markdown
v0.1.24 — <English title> / <中文标题>
<!-- body -->
Highlights

* <a complete English bullet>

Also

* <a complete English bullet>

Full details: [CHANGELOG.md](https://github.com/rain6fish/KeelBase4J/blob/v0.1.24/CHANGELOG.md)

亮点

* <一条完整中文 bullet>

其它

* <一条完整中文 bullet>

完整详情：[CHANGELOG.md](https://github.com/rain6fish/KeelBase4J/blob/v0.1.24/CHANGELOG.md)
<!-- /body -->
```

- Line 1 is the page title. It must start with the tag and carry both languages:
  `vX.Y.Z — <English> / <中文>`.
- Everything between `<!-- body -->` and `<!-- /body -->` is the page body, used verbatim. The two
  markers themselves are not part of it.
- English block first, Chinese block second — the same rule as the release notes themselves. The
  `Highlights` / `亮点` and `Also` / `其它` sections correspond one for one.
- Both blocks end with their own CHANGELOG link (`Full details:` / `完整详情：`).

- 第 1 行是页面标题，必须以 tag 开头并两种语言都有：`vX.Y.Z — <English> / <中文>`。
- `<!-- body -->` 与 `<!-- /body -->` 之间的全部内容是页面正文，逐字使用；两个标记本身不算正文。
- 英文块在前、中文块在后——与发布说明本身的规则一致。`Highlights` / `亮点`、`Also` / `其它` 一一对应。
- 两个块各自以 CHANGELOG 链接收尾（`Full details:` / `完整详情：`）。

## Before tagging — 打 tag 之前

```bash
bash scripts/release-pages.sh check v0.1.24
```

This checks the file without needing the tag: title shape, both block markers, block order, the two
CHANGELOG links, and U+FFFD. Fix anything it reports before the tag is pushed.

这道检查不需要 tag 已存在：标题形状、两个块标记、块顺序、两行 CHANGELOG 链接与 U+FFFD。它报什么就在
推 tag 之前修什么。

## After the tag — 打完 tag 之后

The `release-pages` job in `.github/workflows/release.yml` runs after Maven Central has accepted the
artifacts and does three things: create or edit the GitHub Release, create or edit the Gitee 发行版,
then read both pages back and compare them with this file. If it fails after Central succeeded, re-run
the failed job — the upsert edits an existing page instead of duplicating it.

`.github/workflows/release.yml` 里的 `release-pages` job 在 Maven Central 接受构件之后运行，做三件事：
建或改 GitHub Release、建或改 Gitee 发行版，然后回读两页并与本文件比对。Central 已成功而它失败时，重跑
失败的 job 即可——upsert 会改已存在的页，不会重复建。

A page is fixed by editing this file and re-running the job, or by editing the page; **never** by
re-cutting the tag.

页有问题就改本文件后重跑 job，或直接改页；**绝不**重打 tag。
