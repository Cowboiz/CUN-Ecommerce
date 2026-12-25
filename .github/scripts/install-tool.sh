#!/usr/bin/env bash
# Installs a scanner for this CI job: install-tool.sh gitleaks|trivy
# A binary with a fixed checksum instead of a third-party action, whose tags can be moved (GHSA-69fq-xp46-6x23).
# Dependabot does not see these versions. Update version and checksum together, from the release page of the tool.
set -euo pipefail

case "$1" in
  gitleaks)
    url=https://github.com/gitleaks/gitleaks/releases/download/v8.30.1/gitleaks_8.30.1_linux_x64.tar.gz
    sha256=551f6fc83ea457d62a0d98237cbad105af8d557003051f41f3e7ca7b3f2470eb
    ;;
  trivy)
    url=https://github.com/aquasecurity/trivy/releases/download/v0.77.0/trivy_0.77.0_Linux-64bit.tar.gz
    sha256=c9504e6ff8184b91e8e7266c84ad8538f76347f1e5488e07cb083855883cd9a6
    ;;
  *) echo "Unknown tool: $1" >&2; exit 2 ;;
esac

folder="$RUNNER_TEMP/tools"
mkdir -p "$folder"
curl --fail --silent --show-error --location --retry 3 --output "$folder/$1.tar.gz" "$url"
echo "$sha256  $folder/$1.tar.gz" | sha256sum --check --quiet
tar -xzf "$folder/$1.tar.gz" -C "$folder" "$1"
"$folder/$1" --version
echo "$folder" >> "$GITHUB_PATH"
