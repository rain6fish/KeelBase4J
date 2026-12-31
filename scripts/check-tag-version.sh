#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
#
# Fail when the tag name and the version the reactor builds are not the same number.
#
# Central refuses a release deployment whose version ends in `-SNAPSHOT`, and a tag cannot be taken
# back: `v0.1.28` cut on a reactor that still reads `0.1.28-SNAPSHOT` publishes nothing and leaves a
# tag behind that no re-cut can fix. The bump to the release number is its own commit and lands
# before the tag (a17af22 is the first hand-made precedent); this is the machine check that the
# commit was not forgotten.
#
# It reads the project version from the root `pom.xml` (skipping the `<parent>` block, which names
# Spring Boot's version) and the parent version of every module pom, which must agree — a bump
# applied to only part of the seven modules reaches the same failure by another route. A
# `-SNAPSHOT` version fails on its own with a message that names the bump, because that is the case
# a reader will actually meet.
#
#   bash scripts/check-tag-version.sh <tag> [--root <checkout>]
#   bash scripts/check-tag-version.sh --self-test
#
# Callers: the `publish` job in `.github/workflows/release.yml`, before anything is built.
#
# 当 tag 名与 reactor 构建的版本不是同一个号时失败。
#
# Central 拒收版本号以 `-SNAPSHOT` 结尾的发布部署，而 tag 收不回来：`v0.1.28` 打在仍读
# `0.1.28-SNAPSHOT` 的 reactor 上，什么也发不出去，却留下一个重打不了的 tag。改成发布号是单独的一笔
# 提交、在 tag 之前落地（a17af22 是第一次手工这么做的先例）；这里是「那一笔没忘」的机器检查。
#
# 它从根 `pom.xml` 读项目版本（跳过 `<parent>` 段，那里写的是 Spring Boot 的版本），并读每个模块 pom
# 的 parent 版本，两者必须一致 —— 只改了七个模块中一部分的改号，会以另一条路走到同一个失败。版本以
# `-SNAPSHOT` 结尾会单独失败，并给出指向改号的信息，因为那才是读者实际会碰到的情形。
#
#   bash scripts/check-tag-version.sh <tag> [--root <checkout>]
#   bash scripts/check-tag-version.sh --self-test
#
# 调用方：`.github/workflows/release.yml` 的 `publish` job，在任何构建之前。

set -euo pipefail

usage() {
  echo "usage: bash scripts/check-tag-version.sh <tag> [--root <checkout>]" >&2
  echo "       bash scripts/check-tag-version.sh --self-test" >&2
  exit 2
}

# The first <version> that is not inside a <parent> block.
project_version() {
  awk '
    /<parent>/ { parent = 1 }
    /<\/parent>/ { parent = 0; next }
    !parent && !v && /<version>/ {
      line = $0
      sub(/.*<version>/, "", line)
      sub(/<\/version>.*/, "", line)
      v = line
    }
    END { print v }
  ' "$1"
}

# "<artifactId>\t<version>" from the first <parent> block.
module_parent() {
  awk '
    /<parent>/ { parent = 1 }
    parent && !aid && /<artifactId>/ { line = $0; sub(/.*<artifactId>/, "", line); sub(/<\/artifactId>.*/, "", line); aid = line }
    parent && !v && /<version>/ { line = $0; sub(/.*<version>/, "", line); sub(/<\/version>.*/, "", line); v = line }
    /<\/parent>/ { exit }
    END { print aid "\t" v }
  ' "$1"
}

check_tag_version() {
  local root=$1 tag=$2 version pom reactor module_pom aid mver

  version=${tag#v}
  if [ -z "$version" ]; then
    echo "::error::tag '$tag' carries no version" >&2
    return 2
  fi

  pom="$root/pom.xml"
  if [ ! -f "$pom" ]; then
    echo "::error::no pom.xml under $root" >&2
    return 2
  fi

  reactor=$(project_version "$pom")
  case "$reactor" in
    '')
      echo "::error::could not read the project version from $pom" >&2
      return 2
      ;;
    *-SNAPSHOT)
      echo "::error::the reactor builds $reactor, and a tag cannot be cut on a SNAPSHOT version:" \
        "Central refuses it and the tag cannot be re-cut. Bump the reactor and all module poms to" \
        "$version in a commit before tagging." >&2
      return 1
      ;;
  esac

  if [ "$reactor" != "$version" ]; then
    echo "::error::tag $tag names $version but the reactor builds $reactor — the tag and the pom must" \
      "name the same version" >&2
    return 1
  fi

  for module_pom in "$root"/*/pom.xml; do
    [ -f "$module_pom" ] || continue
    IFS=$'\t' read -r aid mver <<<"$(module_parent "$module_pom")"
    [ "$aid" = keelbase4j ] || continue
    if [ "$mver" != "$reactor" ]; then
      echo "::error::$module_pom inherits $mver from keelbase4j but the reactor builds $reactor —" \
        "the bump was applied to only part of the modules" >&2
      return 1
    fi
  done

  echo "tag $tag matches the reactor version $reactor"
}

write_pom() {
  cat >"$1/pom.xml" <<EOF
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0">
  <modelVersion>4.0.0</modelVersion>
  <parent>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-parent</artifactId>
    <version>4.1.1</version>
  </parent>
  <groupId>cn.com.keelbase</groupId>
  <artifactId>keelbase4j</artifactId>
  <version>$2</version>
</project>
EOF
}

write_module_pom() {
  cat >"$1/pom.xml" <<EOF
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0">
  <modelVersion>4.0.0</modelVersion>
  <parent>
    <groupId>cn.com.keelbase</groupId>
    <artifactId>keelbase4j</artifactId>
    <version>$3</version>
  </parent>
  <artifactId>$2</artifactId>
</project>
EOF
}

cleanup() {
  local dir=$1
  rm -f "$dir"/*.out "$dir"/pom.xml "$dir"/*/pom.xml 2>/dev/null || true
  rmdir "$dir"/*/ 2>/dev/null || true
  rmdir "$dir" 2>/dev/null || true
}

run_self_test() {
  local fails=0
  tmp=$(mktemp -d)
  trap 'cleanup "$tmp"' EXIT

  # <name> <root> <tag> <expected exit>
  expect() {
    local name=$1 root=$2 tag=$3 want=$4 rc=0
    check_tag_version "$root" "$tag" >"$tmp/$name.out" 2>&1 || rc=$?
    if [ "$rc" -eq "$want" ]; then
      echo "self-test ok: $name (exit $rc)"
      if [ "$want" -ne 0 ]; then
        sed -n '1p' "$tmp/$name.out" | sed 's/^/    /'
      fi
    else
      echo "self-test FAILED: $name — expected exit $want, got $rc" >&2
      sed 's/^/    /' "$tmp/$name.out" >&2
      fails=$((fails + 1))
    fi
  }

  mkdir -p "$tmp/pass-exact" "$tmp/pass-modules" "$tmp/fail-snapshot" \
    "$tmp/fail-older" "$tmp/fail-partial-bump"

  write_pom "$tmp/pass-exact" 0.1.28
  expect pass-exact "$tmp/pass-exact" v0.1.28 0

  write_pom "$tmp/pass-modules" 0.1.28
  mkdir -p "$tmp/pass-modules/mod"
  write_module_pom "$tmp/pass-modules/mod" mod 0.1.28
  expect pass-modules "$tmp/pass-modules" v0.1.28 0

  # The case this check exists for: a release tag on a reactor that never left SNAPSHOT.
  write_pom "$tmp/fail-snapshot" 0.1.28-SNAPSHOT
  expect fail-snapshot "$tmp/fail-snapshot" v0.1.28 1

  write_pom "$tmp/fail-older" 0.1.27
  expect fail-older "$tmp/fail-older" v0.1.28 1

  write_pom "$tmp/fail-partial-bump" 0.1.28
  mkdir -p "$tmp/fail-partial-bump/mod"
  write_module_pom "$tmp/fail-partial-bump/mod" mod 0.1.28-SNAPSHOT
  expect fail-partial-bump "$tmp/fail-partial-bump" v0.1.28 1

  if [ "$fails" -ne 0 ]; then
    echo "self-test: $fails case(s) failed" >&2
    return 1
  fi
  echo "self-test: all cases behaved as expected"
}

self_test=
root=.
tag=

while [ "$#" -gt 0 ]; do
  case "$1" in
    --self-test) self_test=1; shift ;;
    --root) [ "$#" -ge 2 ] || usage; root=$2; shift 2 ;;
    --root=*) root=${1#--root=}; shift ;;
    -h|--help) usage ;;
    -*) usage ;;
    *)
      [ -z "$tag" ] || usage
      tag=$1
      shift
      ;;
  esac
done

if [ -n "$self_test" ]; then
  run_self_test
  exit 0
fi

[ -n "$tag" ] || usage
check_tag_version "$root" "$tag"
