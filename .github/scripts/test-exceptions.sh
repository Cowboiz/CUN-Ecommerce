#!/usr/bin/env bash
# Shows that scan-vulnerabilities.sh accepts only valid exceptions. Uses a made-up project with an old npm package.
set -euo pipefail

scan="$(dirname "$0")/scan-vulnerabilities.sh"
work="$(mktemp -d)"
project="$work/project" good="$work/good"
mkdir "$project" "$good"
echo '{"name":"sample","lockfileVersion":3,"packages":{"":{"dependencies":{"lodash":"4.17.4"}},"node_modules/lodash":{"version":"4.17.4"}}}' > "$project/package-lock.json"

# A valid exception for everything that is found today, so new findings do not break this test.
{
  echo 'vulnerabilities:'
  trivy fs --scanners vuln --quiet --severity HIGH,CRITICAL --ignore-unfixed --format json "$project" | tr -d '\r' |
    jq -r --arg until "$(date -u -d '+30 days' +%F)" '.Results[].Vulnerabilities[] |
      "  - id: \(.VulnerabilityID)\n    paths: [package-lock.json]\n    purls: [\"pkg:npm/lodash@4.17.4\"]\n    expired_at: \($until)\n    statement: Test."'
} | tr -d '\r' > "$good/list.yaml"
(cd "$project" && sha256sum --text package-lock.json) > "$good/list.sha256"

failed=0
# expect CODE TEXT DESCRIPTION: scans with the exceptions in $work/case and compares exit code and output.
expect() {
  local code=0 output
  output="$(bash "$scan" fs "$project" lodash "$work/case/list.yaml" 2>&1)" || code=$?
  if [[ $code -eq $1 && "$output" == *"$2"* ]]; then echo "PASS  $3"; else echo "FAIL  $3 (exit code $code)"; tail -5 <<< "$output"; failed=1; fi
}
fresh() { rm -rf "$work/case"; cp -r "$good" "$work/case"; }
change() { fresh; sed -i -E "$1" "$work/case/list.yaml"; }

fresh; expect 0 'apart from listed exceptions' 'valid exceptions for the reviewed file are accepted'
change '0,/expired_at/{/expired_at/d}'; expect 2 "valid 'expired_at'" 'an exception without an end date is refused'
change '0,/expired_at/s/expired_at/expires_at/'; expect 2 "valid 'expired_at'" 'a misspelt end date is refused'
change '0,/statement/{/statement/d}'; expect 2 "valid 'statement'" 'an exception without a reason is refused'
change '0,/purls/{/purls/d}'; expect 2 "valid 'purls'" 'an exception without a package is refused'
change 's/purls: .*/purls: []/'; expect 2 'empty list of packages' 'an empty list of packages is refused'
change 's/lodash@4.17.4/lodash/'; expect 2 'without a version' 'a package without a version is refused'
change 's/(expired_at: ).*/\12020-01-01/'; expect 1 'has critical or high' 'an expired exception does not hide the finding'
change 's/lodash@4.17.4/underscore@4.17.4/'; expect 1 'has critical or high' 'an exception of another package does not hide the finding'
change 's/lodash@4.17.4/lodash@4.17.5/'; expect 1 'has critical or high' 'an exception of another version does not hide the finding'
fresh; rm "$work/case/list.sha256"; expect 2 'is missing' 'a file without a reviewed checksum is refused'

fresh; cp "$project/package-lock.json" "$work/reviewed"; echo >> "$project/package-lock.json"
expect 2 'not the one that was reviewed' 'a changed file does not inherit the exceptions'
cp "$work/reviewed" "$project/package-lock.json"

# Scanners that do not work. The last one fails only in the final step.
real="$(command -v trivy)" path="$PATH"
mkdir "$work/bin"; PATH="$work/bin:$PATH"
stub() { printf '#!/usr/bin/env bash\n%s\n' "$1" > "$work/bin/trivy"; chmod +x "$work/bin/trivy"; }
stub 'exit 127'; expect 2 'sample was not found' 'a missing scanner fails'
stub 'exit 0'; expect 2 'sample was not found' 'a scanner that finds nothing fails'
stub "[[ \"\$*\" != *--ignorefile* ]] || exit 1; exec '$real' \"\$@\""; expect 2 'Trivy stopped with exit code 1' 'a scanner that stops in the last step fails'
PATH="$path"; expect 0 'apart from listed exceptions' 'the unchanged file is still accepted'

rm -r "$work"
exit $failed
