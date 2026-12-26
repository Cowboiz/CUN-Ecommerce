# Development Environment

CUN runs with **isolated tools**. Java 21 and Node.js 24 are active only in a PowerShell window where the activation script was
run. Every other window and project keeps its own versions. Nothing here changes the system or user `PATH`, or a global `JAVA_HOME`.

| Tool | Version | Source of truth |
|---|---|---|
| JDK | 21 (Eclipse Temurin) | Required major version in `scripts/activate-dev.ps1` |
| Node.js | Exact version | `.node-version` |
| npm | The one included in that Node.js | — |
| Maven | None installed; the Maven Wrapper downloads it | — |
| Docker Desktop | Engine must be running | — |

## Every day

```powershell
cd C:\path\to\CUN-Ecommerce
. .\scripts\activate-dev.ps1
```

Run it in each new window before `java`, `mvnw`, `node` or `npm`; running it again is safe. To deactivate, close the window.
If it fails, it explains why and leaves the window as it was.

Activation gives each PowerShell process its own fnm link. A PowerShell started from an activated window inherits the tools **and shares the
parent's link**. Activate again in the child before running `fnm use` there; otherwise the parent changes too.

IntelliJ IDEA does not read this script. Choose the same JDK under *Project Structure → SDK*, and the same `node.exe` under
*Settings → Languages & Frameworks → Node.js*. Another way is to start the IDE from an activated window.

## First setup (Windows)

1. **JDK.** Download the Temurin 21 **zip** (not the MSI, which changes `PATH`) from
   [Adoptium](https://adoptium.net/temurin/releases/?version=21), and extract it into a new folder.
2. **fnm.** Download `fnm-windows.zip` from its [releases](https://github.com/Schniz/fnm/releases), and extract it into a new folder.
3. **Check both archives** against the SHA-256 published with the release: `Get-FileHash <file>`.
4. **Local settings.** Copy `scripts/dev-env.example.psd1` to `scripts/dev-env.local.psd1` and enter your paths. Git ignores
   the copy.
5. **Node.js.** Install the version in `.node-version`:

   ```powershell
   $env:FNM_DIR = 'C:\path\to\fnm\data'
   & 'C:\path\to\fnm\fnm.exe' install (Get-Content .node-version)
   ```

6. Activate, then verify.

Do not add `fnm env` to a PowerShell profile: that would change Node.js in every window.

### Execution policy

The script is local and unsigned. `RemoteSigned` allows it. If PowerShell refuses to run it, allow it for the current window only:

```powershell
Set-ExecutionPolicy -Scope Process RemoteSigned
```

Do not change the policy of the machine or the user for CUN.

## Verify

| Check | In an activated window | In a new window |
|---|---|---|
| `java -version`, `javac -version` | 21 | As before |
| `(Get-Command java).Source` | Inside your JDK 21 folder | As before |
| `node -v` | Same as `.node-version` | As before |
| `npm -v` | The npm included in that Node.js; the script refuses any other | As before |
| `npm config get cache` | As before | As before |
| `$env:JAVA_HOME` | JDK 21 folder | As before |
| `$env:MAVEN_ARGS` | Contains your cache, if configured | As before |
| `docker version`, `docker run --rm hello-world` | Shows a **Server** section; prints "Hello from Docker!" | Same |

After changing `activate-dev.ps1`, run its tests. They use PowerShell 7 to test both PowerShell versions and need working local settings.
A case passes only if its process ends in time with exit code 0, no error output and the expected text:

```powershell
pwsh -File scripts/test-activate-dev.ps1
```

## Several copies of the repository

Each copy needs its own `dev-env.local.psd1` and, once, `pwsh -File scripts/init-workspace.ps1`. That gives it a Compose project, passwords and a database of its own, stored in files that Git ignores.
Variables of a window end with the window, so they are not used for this. Activation removes `COMPOSE_PROJECT_NAME` and `CUN_PROJECT` from the window, because they would win over the files.
Details, old copies and the safe reset: [infrastructure](../infrastructure/README.md#which-copy-owns-which-data).

## Caches

- **npm:** the script does not touch it; your existing configuration applies. The global package folder may be shared with other
  Node.js versions, so do not install global packages for CUN. An npm installed there (`npm install -g npm`) would replace the included one,
  and activation stops with an explanation.
- **Maven:** optional `MavenCache`. The script sets `MAVEN_USER_HOME` (wrapper downloads) and adds `-Dmaven.repo.local` to
  `MAVEN_ARGS`, in that window only. Checked with a real build in M1-03: both the wrapper and
  the repository used that folder, and `~/.m2` was not created.

## Upgrade and rollback

| Action | How |
|---|---|
| New JDK 21 patch | Extract it next to the old one, change `JavaHome`, verify, then delete the old folder. There is no automatic update: check when Temurin publishes a security release |
| New Node.js version | Install it through fnm, change `.node-version` in a pull request |
| Remove | Close activated windows; delete the JDK folder, the fnm folder and `dev-env.local.psd1`. Optional leftovers: the Maven cache folder and fnm's small link folder `%LOCALAPPDATA%\fnm_multishells`. System settings were never changed |
