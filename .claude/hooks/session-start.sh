#!/bin/bash
# Runs at the start of every Claude Code session on this repo.
# 1. Tells the new session where the last one left off (HANDOFF.md "Pick up here", TODO.md Open, latest merges).
# 2. In cloud sessions, gets the simulator (tools/sim) ready to run.
set -euo pipefail
cd "${CLAUDE_PROJECT_DIR:-.}"

# --- Simulator set-up (cloud sessions only; skipped when nothing changed) ---
if [ "${CLAUDE_CODE_REMOTE:-}" = "true" ] && [ -f tools/sim/package.json ]; then
  if [ -x /opt/pw-browsers/chromium ] && [ -n "${CLAUDE_ENV_FILE:-}" ]; then
    echo 'export CHROMIUM=/opt/pw-browsers/chromium' >> "$CLAUDE_ENV_FILE"
  fi
  hashes=tools/sim/node_modules/.session-start.sha256
  if ! sha256sum --check --status "$hashes" 2>/dev/null; then
    rm -f "$hashes"
    (cd tools/sim && PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD=1 npm install --no-audit --no-fund --loglevel=error --no-update-notifier >&2)
    sha256sum .claude/hooks/session-start.sh tools/sim/package.json > "$hashes" || rm -f "$hashes"
  fi
fi

# --- Where the last session left off (printed into the new session's context) ---
echo "=== Session handoff (from .claude/hooks/session-start.sh) ==="
echo "Read HANDOFF.md and TODO.md before starting. Update HANDOFF.md's 'Pick up here' before you finish a task."
if [ -f HANDOFF.md ]; then
  echo
  # The 'Pick up here' section, without its HTML comment
  awk '/^## Pick up here/{on=1; print; next} on && /^## /{exit} on' HANDOFF.md | grep -v '^<!--'
fi
if [ -f TODO.md ]; then
  echo
  echo "## TODO.md: Open"
  awk '/^## Open/{on=1; next} on && /^## /{exit} on && NF' TODO.md
fi
echo
echo "## Latest commits"
git log --oneline -8 2>/dev/null || true
