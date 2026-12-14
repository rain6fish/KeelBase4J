#!/usr/bin/env node
// SPDX-License-Identifier: Apache-2.0
/**
 * After a release, the development line must move past the tag and reopen as a SNAPSHOT.
 *
 * v0.1.22 was tagged on 2026-11-30 and `main` stayed on that commit with `pom.xml` still reading
 * `0.1.22`: the next change would have been committed on the released line, and the next release
 * would have had to invent its number. This gate reads the newest reachable release tag and fails
 * when `main` has not advanced past it, or when the reactor version is not greater than the released
 * one.
 *
 * A non-SNAPSHOT version *greater* than the latest tag is the release window, not a violation: it is
 * the commit the release tag will point at, and it has to pass CI before the tag can be cut. The gate
 * still fails a non-SNAPSHOT version equal to the tag — that is `main` staying on the released line —
 * and the post-release bump restores a greater SNAPSHOT right after the tag.
 *
 *   node scripts/check-post-release-bump.mjs [--root DIR]
 *
 * Exit codes
 *   0  main is past the newest release tag and the reactor is a greater SNAPSHOT, a greater release
 *      version (the release window), or there is no tag yet
 *   1  main is still on the tag, or the version is not greater than the tag
 *   2  the check cannot read its inputs (no git, no pom, no version)
 *
 * —— 中文 ——
 * 发布之后，开发线必须越过 tag 并重新开成 SNAPSHOT。
 *
 * v0.1.22 于 2026-11-30 打 tag，而 `main` 停在该提交、`pom.xml` 仍写 `0.1.22`：下一笔改动会落在已发布
 * 的线上，下一次发布还得临时想版本号。本门禁读最新可达的发布 tag，在 `main` 未领先它、或 reactor 版本
 * 不高于发布版本时判红。
 *
 * **高于**最新 tag 的非 SNAPSHOT 版本是发布窗口，不是违规：它正是 tag 将要指向的那个提交，而它必须先过
 * CI 才能打 tag。门禁仍会判红「非 SNAPSHOT 且等于 tag」——那才是 `main` 停在已发布线上；发布后的 bump
 * 会在 tag 之后立刻恢复更高的 SNAPSHOT。
 *
 *   node scripts/check-post-release-bump.mjs [--root DIR]
 *
 * 退出码
 *   0  main 已越过最新发布 tag，且 reactor 是更高的 SNAPSHOT、更高的发布版本（发布窗口），或尚无 tag
 *   1  main 仍在 tag 上，或版本不高于该 tag
 *   2  输入读不出（无 git、无 pom、无版本）
 */
import { execFileSync } from 'node:child_process'
import fs from 'node:fs'
import path from 'node:path'

function value(name, fallback) {
  const i = process.argv.indexOf(name)
  return i >= 0 && process.argv[i + 1] ? process.argv[i + 1] : fallback
}

function run(command, args) {
  return execFileSync(command, args, { encoding: 'utf8' }).trim()
}

function stop(code, message) {
  const label = code === 0 ? 'OK' : code === 1 ? 'FAIL' : 'UNKNOWN'
  console.error(`${label} ${message}`)
  process.exit(code)
}

function compareSemver(a, b) {
  const pa = a.split('.').map(Number)
  const pb = b.split('.').map(Number)
  for (let i = 0; i < 3; i += 1) {
    if (pa[i] !== pb[i]) return pa[i] > pb[i] ? 1 : -1
  }
  return 0
}

if (process.argv.includes('--help') || process.argv.includes('-h')) {
  console.log('usage: node scripts/check-post-release-bump.mjs [--root DIR]')
  process.exit(0)
}

const root = value('--root', process.cwd())

let raw
try {
  raw = run('git', ['-C', root, 'tag', '--merged', 'HEAD', '--list', 'v[0-9]*', '--sort=-v:refname'])
} catch (error) {
  stop(2, `cannot list tags: ${error.message} / 列不出 tag：${error.message}`)
}

const tags = raw.split('\n').filter((t) => /^v\d+\.\d+\.\d+$/.test(t))
if (tags.length === 0) {
  stop(0, 'no release tag is reachable from HEAD; nothing to compare / HEAD 上没有任何发布 tag，无需比较')
}

const tag = tags[0]
const released = tag.slice(1)

let ahead
try {
  ahead = Number(run('git', ['-C', root, 'rev-list', '--count', `${tag}..HEAD`]))
} catch (error) {
  stop(2, `cannot count commits after ${tag}: ${error.message} / 数不出 ${tag} 之后的提交`)
}
if (!Number.isInteger(ahead)) stop(2, `unreadable commit count after ${tag} / ${tag} 之后的提交数读不出`)

if (ahead === 0) {
  stop(
    1,
    `main has not advanced past ${tag} — bump the line after the release / ` +
      `main 未领先 ${tag}：发布后先 bump 版本线`,
  )
}

let pom
try {
  pom = fs.readFileSync(path.join(root, 'pom.xml'), 'utf8')
} catch (error) {
  stop(2, `cannot read pom.xml: ${error.message} / 读不出 pom.xml`)
}

const m = pom.match(
  /<artifactId>\s*keelbase4j\s*<\/artifactId>\s*<version>\s*([^<]+?)\s*<\/version>/,
)
if (!m) stop(2, 'cannot read the reactor version from pom.xml / 读不出 pom.xml 的 reactor 版本')

const version = m[1]
const isSnapshot = version.endsWith('-SNAPSHOT')
const base = isSnapshot ? version.slice(0, -'-SNAPSHOT'.length) : version
if (!/^\d+\.\d+\.\d+$/.test(base)) {
  stop(2, `reactor version ${version} does not carry a numeric base / ${version} 没有数字版本号`)
}

if (compareSemver(base, released) <= 0) {
  stop(
    1,
    `reactor version ${version} is not greater than the released ${released} — bump past the tag / ` +
      `reactor 版本 ${version} 不高于已发布的 ${released}：要 bump 到 tag 之后`,
  )
}

if (!isSnapshot) {
  stop(
    0,
    `release window: reactor is ${version}, greater than the released ${released}; ` +
      `tag it and reopen the next line as a SNAPSHOT / ` +
      `发布窗口：reactor 是 ${version}，高于已发布的 ${released}；给它打 tag，随即把下一条线开成 SNAPSHOT`,
  )
}

stop(0, `main is ${ahead} commit(s) past ${tag}; reactor is ${version}`)
