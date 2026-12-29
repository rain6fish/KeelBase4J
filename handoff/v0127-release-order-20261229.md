# v0.1.27 晚间发布顺序（2026-12-29）

> 状态：**已备好、未推、未打 tag**。用户 2026-12-29 裁定「0.1.27 这套留着，今晚发」；本节只写顺序与停点，
> 今晚由发布会话统一推 main + 打 tag + 推 tag。
>
> 时点读数（写本行时）：HEAD `a17af22`（版本线）→ 本文件提交后 HEAD 再前移一笔（docs-only）；
> tag 目标 = 打 tag 前的现场 HEAD，**不钉死 SHA**，执行时 `git rev-parse HEAD` 现取。

## 0. 已备好哪些件

| 件 | 位置 | 状态 |
|---|---|---|
| SM2 子进程超时（代码 + 测试 + 夹具） | `Sm2Verifier.java` · `Sm2VerifierTest.java` · `Sm2VerifierHangFixture.java` | 本地提交 `804343d` |
| 版本线 0.1.26 → 0.1.27 | 8 个 `pom.xml` | 本地提交 `a17af22` |
| CHANGELOG `[0.1.27] - 2026-12-29` | `CHANGELOG.md`（英文块 → 中文块） | 同上 |
| 发布页草案 | `docs/releases/v0.1.27.md` | 同上 |
| v0.1.27 检查单 | `handoff/v0127-checklist-20261229.md` | 本地提交 `804343d` |
| 本顺序件 | `handoff/v0127-release-order-20261229.md` | 随本文档提交 |

## 1. 门前置（19:00 后）

- **守卫窗口**：05:00–19:00 内不动 docker / 推送 / tag；D2 与 PG_ENV 也放 19:00 后。
- **树干净**：`git status --short` 为空（本文件提交后）；**HEAD 稳定**：打 tag 前不再有并发提交。
- **推送闸**：`D:/Rain6fish/push-holds/KeelBase4J.hold` 当前**不存在**（12-28 已清），无需再清。
  夜间 19:05 的 `push-all-repos.sh` 会自动推 `main:main`；若它先跑，直接进第 2 步等 CI，不必手动重推。
- **D2 / PG_ENV**：沿用 v0.1.26 的口径（C3：D2 与 PG_ENV 全绿 + 推送后 CI 绿 + 无新阻断项，三条同时成立才打 tag）。
  本次只动 protocol 模块、无 schema / 迁移，风险低但**不豁免规则**：
  - PG_ENV：`bash scripts/demo-generated-app-pg.sh`（需 Docker，19:00 后）；要全量可 `PG_ENV=1 bash scripts/release-gate.sh`。
  - D2：`bash scripts/release-pages.sh check v0.1.27` —— 需 tag 与 Release 页已存在，放在第 5–6 步之后。
- **读数口径**：本机门禁里 9 个 skip（缺 `KEELBASE_PG_URL`）照旧；SM2 两条用例在无 `openssl` 的机器上会 skip ——
  发布读数必须写出 skip 数，**跳过 ≠ 验过**（`handoff/v0127-checklist-20261229.md` §3）。

## 2. 本地门禁读数（已跑，2026-12-29 上午）

- `bash scripts/release-gate.sh` → **`Release Gate: PASS（17 pass / 0 fail）`**，`GATE_EXIT=0`；日志 `_run/v0127-20261229/gate.log`。
- Conformance / Drift(@ v1.31.0) / Comments / Generated(生成·变更·迁移) / Local debug / Release(发布集合·pin·公钥) / Security / Host 全 PASS；
  LLM_ENV / PG_ENV / HOST_ENV 三段照旧 `↷` 未核。
- jar 清单断言：`all 6 jar(s) declare KeelBase-Contract-Version: v1.31.0`（含 target 里残留的 0.1.26 jar）。
- 读数跑在「0.1.27 未提交工作树」上；提交与 tag 不改变文件内容，读数成立。**模块级 ≠ 全门**，本读数已是全门。

## 3. 19:00 后的顺序（先推 main，再打 tag）

1. 复核：`git status --short`（空）、`git rev-parse HEAD`（记为 `TARGET`）。
2. 推 main 两远端（GitHub 走代理、Gitee 直连）：

   ```bash
   git -c http.proxy=http://127.0.0.1:7890 push origin main
   git push gitee main
   ```

3. **等 CI，上限 10 分钟**：run 未启动或不排队 ⇒ 停止等待，报「CI 未启动 · 额度」由用户决定，不许无限等。
   此窗口内 `post-release-bump` 会红（版本已是 0.1.27 而 tag 未出），属预期。
4. CI 绿 ⇒ 打 tag（目标 = 现场 HEAD `TARGET`，当天日期与 CHANGELOG 段头 `2026-12-29` 一致）：

   ```bash
   git tag -a v0.1.27 -F .git/V0127_TAG_MSG.txt
   ```

5. **三处核对**（对 `git log --oneline v0.1.26..v0.1.27` 的实际内容逐条比）：
   ① tag 正文；② `CHANGELOG.md` 的 `[0.1.27]` 条目；③ `docs/releases/v0.1.27.md`。
   三处都只描述 tag 实际带的东西（本批 = SM2 超时 + 版本线 / 发布页 / 检查单文档）。
6. 推 tag 两远端（`push-all-repos.sh` 只推分支，**不推 tag**）：

   ```bash
   git -c http.proxy=http://127.0.0.1:7890 push origin v0.1.27
   git push gitee v0.1.27
   ```

7. 核对两远端 tag 解引用提交与本地一致：

   ```bash
   git ls-remote origin refs/tags/v0.1.27 refs/tags/v0.1.27^{}
   git ls-remote gitee  refs/tags/v0.1.27 refs/tags/v0.1.27^{}
   git rev-parse v0.1.27^{commit}
   ```

8. 记 Release run 逐 job：`gh run view <run-id> --json jobs` **枚举全部 job**（网页 JOBS 表只列前 12 个）。
9. 收尾：D2 `bash scripts/release-pages.sh check v0.1.27`；Central 四件 artifact 到齐后核 jar 清单自述 pin。

## 4. 停点（等人，不自行越过）

- **CI 红或起不来** ⇒ 停在**打 tag 之前**，把逐 job 归因报用户；tag 只打在已推且 CI 绿的提交上。
- **三处核对不符** ⇒ 停在**推 tag 之前**，先改文档、出新提交再重核（此时 tag 尚未存在，可安全改）。
- **推 tag 一侧失败** ⇒ 另一侧照推，报告缺哪一侧；不 force-push、不重打 tag（已发布 tag 不可重打）。
- **本地门禁或 pin 断言转红** ⇒ 停，不推 main。

## 5. tag 正文（与 `.git/V0127_TAG_MSG.txt` 同）

```
v0.1.27 — a hung SM2 verifier no longer hangs the caller / 卡住的 SM2 验签不再挂住调用方

The SM2 verifier ran the host openssl and waited on it with no limit, so a hung verifier blocked the
caller forever, and one that eventually exited zero could be read as a pass. The wait now stops at a
10-second default (overridable through a package-private overload); past it the child is destroyed and
the outcome is NOT_CHECKED — a timeout is neither a pass nor a signature failure. Nothing else from
v0.1.26 changes. Release notes: docs/releases/v0.1.27.md. Details: CHANGELOG.md.

SM2 验签此前调用宿主 openssl 后无限期等待：验签进程挂住就把调用方一起挂住，而最终零退出还可能被读成
「通过」。现在等待默认止于 10 秒（可经同包重载覆盖）；超过即销毁子进程并判 NOT_CHECKED——超时既不是通过，
也不是签名错误。v0.1.26 的其余内容不变。发布说明见 docs/releases/v0.1.27.md，详情见 CHANGELOG.md。

Signed-off-by: Rain <128766028+rain6fish@users.noreply.github.com>
```
