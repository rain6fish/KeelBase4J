// SPDX-License-Identifier: Apache-2.0

/**
 * Reverse-proof for scripts/check-post-release-bump.mjs (node:test, zero dependencies).
 *
 * The gate exists because v0.1.22 was released and main stayed on the tag with pom.xml still reading
 * 0.1.22. Each red below runs the real script against a real temporary git repository.
 *
 * Covered:
 *   0  no release tag yet                                      → exit 0
 *   1  still on the tag, no commit after it                    → exit 1, names "has not advanced"
 *   0  a commit after the tag, reactor 0.1.23-SNAPSHOT         → exit 0
 *   0  a commit after the tag, reactor 0.1.23                  → exit 0, names "release window"
 *   1  a commit after the tag, reactor 0.1.22                  → exit 1, names "not greater"
 *   1  a commit after the tag, reactor 0.1.22-SNAPSHOT         → exit 1, names "not greater"
 *
 * Run: node --test scripts/check-post-release-bump.test.mjs
 *
 * —— 中文 ——
 * `scripts/check-post-release-bump.mjs` 的反向证明（node:test，零依赖）。
 *
 * 门禁存在的原因是 v0.1.22 已发布而 main 停在 tag 上、pom.xml 仍写 0.1.22。下列每种红都用真实临时
 * git 仓库跑真实脚本。
 *
 * 覆盖：
 *   0  尚无发布 tag                                         → 退出 0
 *   1  仍在 tag 上、之后没有提交                             → 退出 1，点名 "has not advanced"
 *   0  tag 之后有提交，reactor 为 0.1.23-SNAPSHOT            → 退出 0
 *   0  tag 之后有提交，reactor 为 0.1.23                     → 退出 0，点名 "release window"
 *   1  tag 之后有提交，reactor 为 0.1.22                     → 退出 1，点名 "not greater"
 *   1  tag 之后有提交，reactor 为 0.1.22-SNAPSHOT            → 退出 1，点名 "not greater"
 *
 * 运行：node --test scripts/check-post-release-bump.test.mjs
 */
import { test, before, after } from 'node:test'
import assert from 'node:assert/strict'
import { spawnSync } from 'node:child_process'
import { mkdtempSync, rmSync, writeFileSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { tmpdir } from 'node:os'
import { fileURLToPath } from 'node:url'

const HERE = dirname(fileURLToPath(import.meta.url))
const SCRIPT = join(HERE, 'check-post-release-bump.mjs')

const GIT_ENV = {
  ...process.env,
  GIT_AUTHOR_NAME: 'fixture',
  GIT_AUTHOR_EMAIL: 'fixture@example.test',
  GIT_COMMITTER_NAME: 'fixture',
  GIT_COMMITTER_EMAIL: 'fixture@example.test',
}

let workDir
let repo
let noTagRepo

const git = (args) => {
  const r = spawnSync('git', args, { encoding: 'utf8', env: GIT_ENV })
  assert.equal(r.status, 0, `git ${args.join(' ')} failed: ${r.stderr}`)
  return r.stdout.trim()
}

const pom = (version) =>
  `<project><modelVersion>4.0.0</modelVersion><groupId>cn.com.keelbase</groupId>` +
  `<artifactId>keelbase4j</artifactId><version>${version}</version></project>\n`

const writePom = (root, version) => writeFileSync(join(root, 'pom.xml'), pom(version), 'utf8')

const commitPom = (root, version, message) => {
  writePom(root, version)
  git(['-C', root, 'add', '--', 'pom.xml'])
  git(['-C', root, 'commit', '-q', '-m', message])
}

before(() => {
  workDir = mkdtempSync(join(tmpdir(), 'kb-post-release-'))

  repo = join(workDir, 'repo')
  git(['init', '-q', '-b', 'main', repo])
  commitPom(repo, '0.1.22', 'released line')
  git(['-C', repo, 'tag', 'v0.1.22'])

  noTagRepo = join(workDir, 'no-tag')
  git(['init', '-q', '-b', 'main', noTagRepo])
  commitPom(noTagRepo, '0.1.22', 'no tag yet')
})

after(() => {
  if (workDir) rmSync(workDir, { recursive: true, force: true })
})

const runGate = (root) => spawnSync(process.execPath, [SCRIPT, '--root', root], { encoding: 'utf8' })

test('no release tag yet is green — 尚无发布 tag 时判绿', () => {
  const r = runGate(noTagRepo)
  assert.equal(r.status, 0, `${r.stdout}\n${r.stderr}`)
  assert.match(r.stderr, /no release tag/)
})

test('main still on the tag is red — main 仍在 tag 上，判红', () => {
  const r = runGate(repo)
  assert.equal(r.status, 1, `${r.stdout}\n${r.stderr}`)
  assert.match(r.stderr, /has not advanced past v0\.1\.22/)
})

test('a commit after the tag with a greater SNAPSHOT is green — tag 之后有更高的 SNAPSHOT，判绿', () => {
  commitPom(repo, '0.1.23-SNAPSHOT', 'open the next line')
  const r = runGate(repo)
  assert.equal(r.status, 0, `${r.stdout}\n${r.stderr}`)
  assert.match(r.stderr, /reactor is 0\.1\.23-SNAPSHOT/)
})

test('a commit after the tag with a greater release version is the release window — tag 之后是更高的发布版本，判绿', () => {
  commitPom(repo, '0.1.23', 'the release commit')
  const r = runGate(repo)
  assert.equal(r.status, 0, `${r.stdout}\n${r.stderr}`)
  assert.match(r.stderr, /release window: reactor is 0\.1\.23/)
})

test('a release version equal to the tag is red — 发布版本等于 tag，仍是停在已发布线上，判红', () => {
  commitPom(repo, '0.1.22', 'still the released version')
  const r = runGate(repo)
  assert.equal(r.status, 1, `${r.stdout}\n${r.stderr}`)
  assert.match(r.stderr, /not greater than the released 0\.1\.22/)
})

test('a SNAPSHOT equal to the released version is red — SNAPSHOT 不高于发布版本，判红', () => {
  commitPom(repo, '0.1.22-SNAPSHOT', 'did not move past the tag')
  const r = runGate(repo)
  assert.equal(r.status, 1, `${r.stdout}\n${r.stderr}`)
  assert.match(r.stderr, /not greater than the released 0\.1\.22/)
})
