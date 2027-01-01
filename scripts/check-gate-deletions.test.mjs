// SPDX-License-Identifier: Apache-2.0
// Regression tests for the deletion registry (`scripts/check-gate-deletions.mjs`).
// 删除登记表（`scripts/check-gate-deletions.mjs`）的回归用例。
//
// Why: the check is the control that stands in for the nightly guard's body scan on the release gate's
// sub-scripts, which the guard cannot reach. If it silently stopped noticing a new deletion, the
// boundary it protects would become a door — so each failure mode it exists for is driven here, on
// fixtures, in both directions (a deletion that is not registered, and a registration that went stale).
// 由来：发布门禁的子脚本在守卫视野之外，本检查是替代那处正文扫描的管控。它若静默漏掉一处新删除，它守的
// 那条边界就成了一扇门 —— 故这里用样本把它存在的每种失败方式都跑一遍，且两个方向都跑（未登记的删除、
// 以及陈旧的登记）。
//
// usage: node --test scripts/check-gate-deletions.test.mjs

import test, { after } from 'node:test'
import assert from 'node:assert/strict'
import fs from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import { fileURLToPath } from 'node:url'
import { audit, deletionsIn, REGISTRY } from './check-gate-deletions.mjs'

const HERE = path.dirname(fileURLToPath(import.meta.url))
const TMP = fs.mkdtempSync(path.join(os.tmpdir(), 'gate-deletions-'))
after(() => fs.rmSync(TMP, { recursive: true, force: true }))

const fixture = (name, body) => {
  const dir = path.join(TMP, name)
  fs.mkdirSync(dir, { recursive: true })
  fs.writeFileSync(path.join(dir, 'probe.sh'), body, 'utf8')
  return dir
}

test('this repository\'s own scripts/ passes', () => {
  assert.deepEqual(audit(HERE), [])
})

test('a literal path is refused even when it is registered', () => {
  const dir = fixture('literal', '#!/bin/sh\nrm -rf target/gen-demo\n')
  const registry = [{ file: 'probe.sh', target: 'target/gen-demo', kind: 'build-output', why: 'x' }]
  const problems = audit(dir, registry)
  assert.ok(problems.some((p) => /字面路径/.test(p)), problems.join('\n'))
})

test('an unregistered deletion of a variable is refused, and the message says where to register it', () => {
  const dir = fixture('unregistered', '#!/bin/sh\ntmp=$(mktemp -d)\nrm -rf "$tmp"\n')
  const problems = audit(dir, [])
  assert.equal(problems.length, 1, problems.join('\n'))
  assert.match(problems[0], /未登记的递归删除 \$tmp/)
  assert.match(problems[0], /check-gate-deletions\.mjs/)
})

test('a registration whose deletion disappeared is refused as stale', () => {
  const dir = fixture('stale', '#!/bin/sh\necho nothing to delete\n')
  const registry = [{ file: 'probe.sh', target: '$tmp', kind: 'temp', why: 'the mktemp directory' }]
  const problems = audit(dir, registry)
  assert.equal(problems.length, 1, problems.join('\n'))
  assert.match(problems[0], /清单已陈旧/)
})

test('an unknown kind or a missing reason is refused', () => {
  const dir = fixture('meta', '#!/bin/sh\ntmp=$(mktemp -d)\nrm -rf "$tmp"\n')
  const problems = audit(dir, [{ file: 'probe.sh', target: '$tmp', kind: 'whatever', why: '' }])
  assert.ok(problems.some((p) => /kind/.test(p)), problems.join('\n'))
  assert.ok(problems.some((p) => /没有写理由/.test(p)), problems.join('\n'))
})

test('a trap body is read as a command, and its signal name is not a target', () => {
  const found = deletionsIn('trap "rm -rf \'$tmp\'" EXIT\n')
  assert.deepEqual(found.map((d) => d.target), ['$tmp'])
})

test('a comment that mentions the command is prose, not a deletion', () => {
  assert.deepEqual(deletionsIn('# the guard denies `rm -r` inside a script it reads\n'), [])
})

test('`docker rm -f` removes a container, not a path', () => {
  assert.deepEqual(deletionsIn('docker rm -f keelbase-pg\n'), [])
})

test('every registered target is a variable, a known kind, and carries a reason', () => {
  for (const entry of REGISTRY) {
    assert.ok(entry.target.startsWith('$'), `${entry.file}: ${entry.target} is not a variable`)
    assert.ok(['temp', 'build-output', 'install-dir'].includes(entry.kind), `${entry.file}: ${entry.kind}`)
    assert.ok(entry.why && entry.why.length > 10, `${entry.file}: ${entry.target} has no reason`)
  }
})
