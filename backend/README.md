# CUN Backend

Spring Boot application. At this stage it only starts, answers a health check and denies everything else. No database is needed yet.

## Commands

From the repository root, in PowerShell. Activate the tools once per window ([setup](../docs/DEVELOPMENT_ENVIRONMENT.md)):

```powershell
. .\scripts\activate-dev.ps1
cd backend
```

| Task | Command |
|---|---|
| Build, test and check formatting | `.\mvnw.cmd verify` |
| Tests only | `.\mvnw.cmd test` |
| One test class | `.\mvnw.cmd test "-Dtest=SecurityBaselineTests"` |
| Fix formatting | `.\mvnw.cmd spotless:apply` |
| Run | `.\mvnw.cmd spring-boot:run` |
| Check health, in a second window | `curl.exe -i http://localhost:8080/api/actuator/health` |
| Stop | `Ctrl+C` in the window where it runs |

On Linux and macOS use `./mvnw`. Health answers `200` with `{"status":"UP"}`. Any other `GET` answers `401`.
`POST`, `PUT`, `PATCH` and `DELETE` answer `403` without a CSRF token.

## Common problems

| Message | Cause and solution |
|---|---|
| `CUN is built with JDK 21` or `JAVA_HOME ... not defined correctly` | The window is not activated. Run the activation script |
| `Port 8080 was already in use` | Find the process: `Get-NetTCPConnection -LocalPort 8080 -State Listen`. Stop it if it is yours, or start with `$env:SERVER_PORT=8081` |
| `The following files had format violations` | Run `.\mvnw.cmd spotless:apply` |
| `Failed to validate Maven distribution SHA-256` | The download is damaged or was changed. Try again. Do not remove the checksum; if it repeats, find out why |
| `Could not transfer artifact` | No network or a proxy blocks Maven Central |

A warning that Mockito attaches itself as a Java agent is harmless on Java 21. It must be solved before a newer Java version.

## Dependencies

Spring Boot manages the versions. Add a dependency only when code needs it.

| Dependency | Needed now for |
|---|---|
| `starter-webmvc` | HTTP server |
| `starter-security` | Denying requests by default |
| `starter-actuator` | Health check |
| `starter-validation` | Part of the approved M1-03 baseline; first used by the error format in M1-05 |
| `starter-webmvc-test` | JUnit, AssertJ, test context and HTTP test client |
