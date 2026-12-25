#!/usr/bin/env bash
# Fails on known critical and high vulnerabilities that have a fix (docs/TESTING_STRATEGY.md#vulnerabilities).
# Usage: scan-vulnerabilities.sh KIND TARGET EXPECTED [EXCEPTIONS]
#   KIND        fs, rootfs or image (see Trivy)
#   EXPECTED    names of packages that the scan must list, separated by commas. Otherwise it was incomplete.
#   EXCEPTIONS  file with accepted vulnerabilities, for this target only
# Exit code: 1 vulnerabilities found, 2 the scan itself failed or cannot be trusted.
set -euo pipefail

kind="$1" target="$2" expected="$3" exceptions="${4:-}"
work="$(mktemp -d)"
broken() { echo "::error::Scan of $target is not valid: $1"; exit 2; }
options=(--scanners vuln --no-progress)
[[ "$kind" != fs ]] || options+=(--include-dev-deps)
[[ "$kind" != image ]] || options+=(--image-src docker)

# The database must know an old, certainly vulnerable package.
echo '{"name":"sample","lockfileVersion":3,"packages":{"":{"dependencies":{"lodash":"4.17.4"}},"node_modules/lodash":{"version":"4.17.4"}}}' > "$work/package-lock.json"
code=0
trivy fs --scanners vuln --no-progress --quiet --severity HIGH,CRITICAL --ignore-unfixed --exit-code 10 "$work/package-lock.json" > "$work/sample.txt" || code=$?
[[ $code -eq 10 ]] || broken "the vulnerable sample was not found (exit code $code)"

trivy "$kind" "${options[@]}" --list-all-pkgs --format json --output "$work/all.json" "$target" || broken "Trivy stopped with exit code $?"
IFS=, read -ra names <<< "$expected"
for name in "${names[@]}"; do
  jq -e --arg name "$name" 'any(.Results[]?.Packages[]?; .Name == $name)' "$work/all.json" > /dev/null || broken "it does not list $name"
done

echo "Packages: $(jq '[.Results[]?.Packages[]?] | length' "$work/all.json")"
echo "All vulnerabilities, also those that do not fail the job:"
jq -r '[.Results[]?.Vulnerabilities[]? | "\(.Severity) \(if (.FixedVersion // "") == "" then "without fix" else "with fix" end)"] | group_by(.)[] | "  \(length) \(.[0])"' "$work/all.json"

gate=(--severity HIGH,CRITICAL --ignore-unfixed --exit-code 10)
if [[ -n "$exceptions" ]]; then
  [[ -f "$exceptions" ]] || broken "$exceptions is missing"
  # Trivy accepts an exception without an end date, and ignores a misspelt field.
  [[ "$(grep -cE '^ +- id: ' "$exceptions")" == "$(grep -cE '^ +expired_at: [0-9]{4}-[0-9]{2}-[0-9]{2}$' "$exceptions")" ]] || broken "an exception has no end date"
  gate+=(--ignorefile "$exceptions" --show-suppressed)
fi
# The table names package, installed and fixed version. For npm it also shows which direct dependency brings the package.
[[ "$kind" != fs ]] || gate+=(--dependency-tree)
code=0
trivy "$kind" "${options[@]}" --skip-db-update --skip-java-db-update "${gate[@]}" "$target" || code=$?
case $code in
  0) echo "No critical or high vulnerability with a fix, apart from listed exceptions." ;;
  10) echo "::error::$target has critical or high vulnerabilities with a fix. See the table above."; exit 1 ;;
  *) broken "Trivy stopped with exit code $code" ;;
esac
