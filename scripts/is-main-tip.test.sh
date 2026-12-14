#!/usr/bin/env bash
# Tests for is-main-tip.sh, the check that keeps an older CI run from moving the
# image's `latest` tag after a newer commit has landed on main (2026-12-13: the
# web build of 61ada7b finished after f50cc05's and published older code as latest).
# NEVER makes network calls: git is a stub chosen through GIT_BIN.

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd -- "$SCRIPT_DIR/.." && pwd)"
WORKFLOW="$REPO_ROOT/.github/workflows/ci.yml"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

PASS=0
FAIL=0
SHA_A=1111111111111111111111111111111111111111
SHA_B=2222222222222222222222222222222222222222

# A git stub whose `ls-remote` answers with the given tip, or fails when the tip is "FAIL".
make_git_stub() {
  cat > "$TMP/git" <<STUB
#!/usr/bin/env bash
[ "\$1" = ls-remote ] || { echo "unexpected git \$*" >&2; exit 2; }
[ "$1" = FAIL ] && { echo "fatal: unable to access" >&2; exit 128; }
[ -n "$1" ] && printf '%s\trefs/heads/main\n' "$1"
exit 0
STUB
  chmod +x "$TMP/git"
}

check() {
  local desc="$1" tip="$2" sha="$3" want="$4" got rc
  make_git_stub "$tip"
  got="$(GIT_BIN="$TMP/git" bash "$SCRIPT_DIR/is-main-tip.sh" "$sha" 2>/dev/null)"
  rc=$?
  if [ $rc -eq 0 ] && [ "$got" = "$want" ]; then
    echo "PASS: $desc"; PASS=$((PASS + 1))
  else
    echo "FAIL: $desc (rc=$rc, got='$got', want='$want')"; FAIL=$((FAIL + 1))
  fi
}

check_workflow() {
  local desc="$1" pattern="$2"
  if grep -Eq -- "$pattern" "$WORKFLOW"; then
    echo "PASS: $desc"; PASS=$((PASS + 1))
  else
    echo "FAIL: $desc (no line matching /$pattern/ in $WORKFLOW)"; FAIL=$((FAIL + 1))
  fi
}

# --- The script ---
check "this commit is main's tip -> true"            "$SHA_A" "$SHA_A" true
check "main has moved on -> false"                   "$SHA_B" "$SHA_A" false
check "GitHub unreachable -> false (latest untouched)" FAIL    "$SHA_A" false
check "main missing from ls-remote -> false"         ""       "$SHA_A" false

if out="$(GIT_BIN="$TMP/git" bash "$SCRIPT_DIR/is-main-tip.sh" 2>&1)"; then
  echo "FAIL: no SHA argument should exit non-zero (got rc=0, '$out')"; FAIL=$((FAIL + 1))
else
  echo "PASS: no SHA argument exits non-zero"; PASS=$((PASS + 1))
fi

# --- The workflow uses it ---
check_workflow "publish job runs one at a time"       '^ +group: publish-docker-main$'
check_workflow "queued publishes are not cancelled"   '^ +cancel-in-progress: false$'
check_workflow "tip step calls the script"            'scripts/is-main-tip\.sh "\$GITHUB_SHA"'
check_workflow "latest is pushed only from the tip"   "type=raw,value=latest,enable=\\$\\{\\{ steps\\.tip\\.outputs\\.is_tip == 'true' \\}\\}"

echo "--- $PASS passed, $FAIL failed"
[ "$FAIL" -eq 0 ]
