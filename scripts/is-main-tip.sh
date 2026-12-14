#!/usr/bin/env bash
# is-main-tip.sh SHA
#
# Prints "true" when SHA is the current tip of main on the CI's `origin`, else "false".
#
# Why: every push to main runs its own CI, and the runs overlap. Whichever run
# publishes last used to own the image's `latest` tag, so a slow run of an OLDER
# commit could replace newer code (2026-12-13: 61ada7b's web build finished after
# f50cc05's, and a deploy shipped the older image). The publish job tags `latest`
# only when this prints "true"; the commit-SHA tag is always pushed.
#
# Fails safe: if origin cannot be read, it prints "false", so `latest` stays where
# it was rather than risk moving backwards. Exits non-zero only on a missing SHA.
# GIT_BIN overrides git, for tests.

set -u

sha="${1:-}"
if [ -z "$sha" ]; then
  echo "usage: is-main-tip.sh SHA" >&2
  exit 2
fi

git_bin="${GIT_BIN:-git}"
tip="$("$git_bin" ls-remote origin refs/heads/main 2>/dev/null | cut -f1)"

if [ -n "$tip" ] && [ "$tip" = "$sha" ]; then
  echo true
else
  echo "main is at '${tip:-unknown}', not $sha: leaving the latest tag alone" >&2
  echo false
fi
