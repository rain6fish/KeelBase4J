#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
#
# Fail when a guarded test class was skipped rather than run.
#
# A class under `@EnabledIfEnvironmentVariable` reports every method as skipped when the variable is
# absent, and a skip exits 0 — so a green build is exactly what "measured nothing" looks like. The
# only evidence that separates the two is the surefire report, so this reads it back: the class must
# have produced a report, run at least one test, and have zero skipped, failed and errored cases.
#
# It prints the four counts on stdout and, when `GITHUB_STEP_SUMMARY` is set, the same line under a
# heading, so a run names the state instead of leaving the counts to be opened by hand. The error
# message names the report and the class, because the failure a reader will meet is "the file is not
# there" as often as "it says skipped".
#
#   bash scripts/check-surefire-ran.sh <report.xml> <fully.qualified.Class> [<summary heading>]
#
# Callers: the `postgres-dialect` and `postgres-guarded` jobs in `.github/workflows/ci.yml`.
#
# 一个受守卫的测试类若被跳过而不是真的跑了，这里失败。
#
# `@EnabledIfEnvironmentVariable` 之下的类在变量缺席时把每个方法都报成 skipped，而跳过以 0 退出 —— 于是
# 绿色构建正好就是「什么都没量到」的样子。区分这两者的唯一证据是 surefire 报告，故这里把它读回来：该类必须
# 产出过报告、至少跑了一条测试，且 skipped / failures / errors 全为 0。
#
# 四个计数打印到 stdout；设了 `GITHUB_STEP_SUMMARY` 时同一行也写进一个标题之下，让一次运行自己说出状态，
# 而不是把计数留给人事后翻。错误信息点名报告与类，因为读者最常碰到的失败是「文件不在」，与「它写着 skipped」
# 一样常见。
#
#   bash scripts/check-surefire-ran.sh <report.xml> <fully.qualified.Class> [<summary heading>]
#
# 调用方：`.github/workflows/ci.yml` 的 `postgres-dialect` 与 `postgres-guarded` 两个 job。

set -euo pipefail

if [ "$#" -lt 2 ] || [ "$#" -gt 3 ]; then
  echo "usage: bash scripts/check-surefire-ran.sh <report.xml> <fully.qualified.Class> [<heading>]" >&2
  exit 2
fi

report=$1
class=$2
heading=${3:-$class}

if [ ! -f "$report" ]; then
  echo "::error::$class did not run: $report is absent" >&2
  exit 1
fi

read_attr() {
  grep -oE "$1=\"[0-9]+\"" "$report" | head -n1 | tr -dc '0-9' || true
}

for name in tests skipped failures errors; do
  value=$(read_attr "$name")
  case "$value" in
    ''|*[!0-9]*)
      echo "::error::could not read $name from $report" >&2
      exit 1
      ;;
  esac
  printf -v "$name" '%s' "$value"
done

counts="tests=$tests skipped=$skipped failures=$failures errors=$errors"
echo "$class: $counts"

if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then
  {
    echo "### $heading"
    echo ''
    echo '```'
    echo "$counts"
    echo '```'
  } >> "$GITHUB_STEP_SUMMARY"
fi

if [ "$tests" -lt 1 ] || [ "$skipped" -ne 0 ] || [ "$failures" -ne 0 ] || [ "$errors" -ne 0 ]; then
  echo "::error::$class was skipped or did not pass ($counts) — a skipped class exits 0, so the report is read back" >&2
  exit 1
fi
