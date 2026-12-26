#!/usr/bin/env bash
# Searches the history of the current commit and its files for secrets. Never prints a found value.
set -euo pipefail

# First prove that the scanner works with our rules: a made-up token must be found and must not be shown.
sample="$(mktemp -d)"
token="ghp_$(openssl rand -hex 18)"
echo "token = \"$token\"" > "$sample/sample.txt"
code=0
output="$(gitleaks dir "$sample" --config .gitleaks.toml --redact --verbose --no-banner --exit-code 7 2>&1)" || code=$?
rm -r "$sample"
if [[ $code -ne 7 || "$output" == *"$token"* ]]; then
  echo "::error::Gitleaks did not find the made-up token, or showed it (exit code $code)."
  exit 2
fi

if [[ "$(git rev-parse --is-shallow-repository)" != false ]]; then
  echo "::error::The history is incomplete. Check out with fetch-depth: 0."
  exit 2
fi
# Only what belongs to this commit, so an unrelated branch cannot change the result.
gitleaks git . --redact --verbose --no-banner --log-opts="--full-history HEAD"
# The files themselves, because the history does not show changes made inside a merge commit.
gitleaks dir . --redact --verbose --no-banner
