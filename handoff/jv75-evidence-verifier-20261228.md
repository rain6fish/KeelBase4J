# JV-75 证据包只读验证器 — 读数与证据（2026-12-28）

> 结论：**完成（E3）**。4J 提交 `8fa4e9f`；私库收口提交 `ebd7ffd5`。推送：未推（白天窗口）。
> 判据来源：4J `roadmap.md:10`（2026-12-22 用户裁）；周计划 Q-12。

## 1. 交付物

| 文件 | 作用 | 关键行 |
|---|---|---|
| `keelbase4j-protocol/.../EvidenceVerifier.java` | 只读验证器：包 `/1`–`/9`（含 `/10`）、证据根 `/3 /4 /6 /7` | `verify` :86/:99；`packageCanonical` :145；`rootCanonical` :179；`verifyPackage` :233；`checkRowRoles` :287；`verifyRoot` :333；`checkCoverage` :423；`signatureFindings` :480 |
| `keelbase4j-protocol/.../Sm2Verifier.java` | SM2-with-SM3 验签，委托宿主 `openssl`（`dgst -sm3 -verify` + `distid`） | `verify` :42 |
| `keelbase4j-protocol/src/test/.../EvidenceSignatureVectorTest.java` | `evidence-signature` 向量逐字节重放（含 HMAC 重算与两个 `JSON.stringify` 摘要） | — |
| `keelbase4j-protocol/src/test/.../EvidenceVerifierTest.java` | `/9`、`/10` 样例；缺行/重复/多行/换序四型；HMAC 往返与篡改；错钥 | — |
| `keelbase4j-protocol/src/test/.../Sm2VerifierTest.java` | openssl 现生成密钥 → 真验签；篡改破签；换钥破签；无信任公钥 = 未核 | — |

## 2. 读数（实测）

- `mvn -o -pl keelbase4j-protocol test` → **Tests run: 100, Failures: 0, Errors: 0, Skipped: 0**；`BUILD SUCCESS`。
- `EvidenceSignatureVectorTest`：包 `/1`、`/8`、`/10` 与证据根 `/3`、`/7` 的 `canonicalBytes` 与 `hmac` 全部相等；`root-digest-stringify`、`side-effect-anchor-stringify` 两个 `sha256` 相等。
- `EvidenceVerifierTest`：`/9` 样例结构 PASS；四种 `rowRoles` 变形各自 FAIL（`rowRoles.count` / `rowRoles.unique` / `rowRoles.order`）；HMAC 字符串签名往返 PASS、改 `exportedAt` FAIL；错钥 → `chain.recompute` FAIL；`/10` 样例 PASS，删 `coverage` → FAIL。
- `Sm2VerifierTest`：2 个用例**实际执行**（OpenSSL 3.5.6 本机可用，0 skipped）。
- `bash scripts/check-bilingual-comments.sh --strict` → 0 违规。
- `node scripts/check-claim-closure.mjs`（私库）→ exit 0。

## 3. 未覆盖 / 边界

1. **未做跨运行时对照**：未用主仓 `scripts/verify-evidence.mjs` 对同一包跑一遍比对结论（会向主仓写文件，白天窗口不做）。向量重放已提供跨语言钉住。
2. `/10` 是判据之外的顺带支持（字节规则与 `/9` 同 + 入签 `coverage`）；`coverage` 段做「必填 + verdict/gaps 自洽」，不做 `scope/sources` 取值闭集校验。
3. `maven-javadoc-plugin` 离线不可用，doclint 未在本机跑；注释已按 `--strict` 双语闸与 doclint 常见项自查。
4. 工作树仅余 `handoff/bl92-redecide-20261225.md`（2026-12-25 起就在的未跟踪件，非本会话产物）。

## 4. 复核后补充（2026-12-28，V1 读码复核 E1）

- **`Report.valid()` 只排除 `FAIL`**（`EvidenceVerifier:53-55`），`NOT_CHECKED` 不计失败。实测（`jshell` 直调主类）：`/9` 样例 = **PASS 8 / NOT_CHECKED 2 / FAIL 0**，`/10` = **9 / 2 / 0**，两者 `valid()` 都是 `true`。引用时写三个数，**不写「valid=true 即验通过」**；两个 `NOT_CHECKED` 是 `chain.recompute`（无密钥）与 `signature`（null）。
- **下个版本待办**：`Sm2Verifier.java:78` 的 `waitFor()` 无超时；建议加 `fullyChecked()`；SM2 用例缺 `openssl` 时 skip，**跳过 ≠ 验过**，发布读数要写 skip 数。
- 复核件：`D:/Rain6fish/handoff/jv75-review-20261228.md`。
