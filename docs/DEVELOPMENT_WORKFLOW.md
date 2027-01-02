# Development Workflow

Status: **Accepted** as the working direction; adjust through a pull request when practice shows a problem.

## 1. Branches and commits

- `main` is always releasable. Work happens on short-lived branches, merged by pull request with squash.
- Branch: `<type>/<task-id>-<short-name>`, for example `feat/M2-03-login`.
- Commits follow [Conventional Commits](https://www.conventionalcommits.org/): `<type>(<scope>): <summary>`.
  Types: `feat`, `fix`, `refactor`, `test`, `docs`, `build`, `ci`, `chore`. Scope is a module: `feat(order): split checkout by shop`.
- One pull request has one purpose. Aim for fewer than about 400 changed lines, excluding generated files.

### Formatting

[.editorconfig](../.editorconfig) sets encoding, indentation and line endings in the editor; [.gitattributes](../.gitattributes) sets line
endings in Git. Change both together. Do not mix reformatting of other files into a pull request.

Trailing spaces are removed in Markdown too: end a line with `\` for a line break.

### Secret scanning

[.gitleaks.toml](../.gitleaks.toml) uses all default rules. Before pushing, scan the history and the staged changes:

```powershell
gitleaks git . --redact
gitleaks git . --staged --redact
```

An exception is allowed only for a confirmed false positive. It must match the rule, the file and the exact line, never a whole file, folder,
rule or kind of value. Test it with made-up secrets outside the repository.

## 2. Flow

1. Choose a task from [TASKS.md](TASKS.md) that meets the Definition of Ready.
2. Build a vertical slice: migration, domain, use case, API, UI, tests.
3. Run the checks locally and review your own diff.
4. Open a pull request and fill in the [template](../.github/pull_request_template.md). Keep executed checks apart from proposed ones.
5. CI passes and the owner reviews. A solo developer reviews later with fresh eyes, not immediately after writing.
6. Merge and update the task status.

### CI

[ci.yml](../.github/workflows/ci.yml) runs for every pull request, on the result of merging it into `main`, and again after the merge. It publishes and deploys nothing.

```mermaid
flowchart LR
    backend[Backend] --> images[Images]
    frontend[Frontend] --> images
    backend --> system[Complete system]
    frontend --> system
    secrets[Secrets] --> gate[CI gate]
    dependencies[Dependencies] --> gate
    database[Database infrastructure] --> gate
    images --> gate
    system --> gate
    backend --> gate
    frontend --> gate
```

| Check | Same on your computer |
|---|---|
| Backend | `mvnw clean verify`; at least 614 fast and 895 PostgreSQL tests, none skipped. Includes the comparison with `docs/openapi.json` |
| Frontend | `npm ci`, `api:check` (types fit `docs/openapi.json`, and no generated file is missing in Git), `typecheck`, `typecheck:browser`, `lint`, `format:check`, `test:run` (at least 355 tests), `test:browser` (builds; at least 41 tests in Chrome) |
| Secrets | `gitleaks git .` and `gitleaks dir .` |
| Dependencies | Trivy on all Maven and npm packages |
| Database infrastructure | `scripts/test-database.ps1`, `scripts/test-database-failures.ps1`, `scripts/test-workspaces.ps1` |
| Images | Compose build, then Trivy on the backend, frontend, PostgreSQL and Mailpit image |
| Complete system | `scripts/test-stack.ps1`, `scripts/test-stack-failures.ps1` |
| **CI gate** | Fails unless all seven succeeded |

CI runs on Linux with fresh computers of GitHub, without your settings files, caches of Docker or development database.

**When a check is red:** open the failing job, then the first failing step; its last lines name the reason. Run the same command locally. "Images" and "Complete system" are *skipped* when the tests fail: repair
the tests first. If a download failed, "Re-run failed jobs" is right. If a test fails only sometimes, find the reason instead of repeating it.

- "Dependencies" or "Images" can become red without a change of yours: a vulnerability was published or an exception ended. Follow the [policy](TESTING_STRATEGY.md#vulnerabilities).
- "A file is not the one that was reviewed" means that an image or library changed under an exception. Do not just copy the new checksum: [assess it again](VULNERABILITY_EXCEPTIONS.md#when-ci-refuses-an-exception).
- Look at the [exceptions](VULNERABILITY_EXCEPTIONS.md#review) once a month, because no scheduled run does it.
- Raise the minimum numbers of tests in `ci.yml` when you add tests.
- An action needs a commit, not a tag. Prefer the own actions of GitHub, and use a script for the rest.
- Gitleaks decides. Secretlint is **not** in CI: it needs another package tree and found nothing more so far. GitHub itself also refuses pushes with known tokens.
- Rollback: revert the pull request that changed the workflow. If `CI gate` is already required, remove that rule first, otherwise no pull request can be merged.

### Required check

Since 2026-12-26 the ruleset *main protection* requires exactly one check, `CI gate`, from the source *GitHub Actions*. GitHub counts a skipped check as passed, so requiring "Images" would not protect anything.
Tried with a temporary pull request: with one failing test GitHub reported `BLOCKED`, after the correction the block was gone ([evidence](M1_COMPLETION_REPORT.md#10-github-actions-and-branch-protection)).

- Only the owner changes the ruleset: *Settings → Rules → Rulesets → main protection*. The other rules stay: pull request needed, no force-push, no deletion of `main`; 0 approvals, because one person works here.
- "Require branches to be up to date" is off for a single developer. CI tests the merge result, but only as of the last push.

Never require `pre-commit.ci`: CUN does not use it.

### Dependabot

[dependabot.yml](../.github/dependabot.yml) proposes small updates of Maven, npm, actions and base images each Monday, at most two pull requests for each kind. Nothing is merged automatically. It does not find:

| What | Where to update by hand |
|---|---|
| PostgreSQL image | `infrastructure/database.yaml`: Dependabot reads only files named like `compose.yaml` |
| Trivy, Gitleaks | `.github/scripts/install-tool.sh`, version and checksum together |
| Node.js of the development environment | `.node-version`, together with `frontend/Dockerfile` |
| Image used by the stack test | `scripts/test-stack.ps1` |
| Major versions | A task of its own |

Security updates and alerts of Dependabot are separate settings of the repository and are off.

### Definition of Ready
- Linked to an **approved** requirement with acceptance criteria.
- Blocking questions answered; dependencies finished; detailed screen design validated by the owner if it has UI.

### Definition of Done
- Acceptance criteria shown by automated tests; all active gates pass.
- Ownership and error cases covered.
- Migration, API contract and documents updated; ADR written for a major decision.
- The owner can explain the change without the AI's help.

## 3. AI-assisted work

- The owner decides scope, architecture and merges. AI agents propose and implement.
- The agent states what it ran and the actual result. "Should work" is not evidence.
- Agents do not add dependencies, change approved requirements, or edit merged migrations without approval.
- Read AI-written tests first and check that they would fail if the code were wrong.

### Optional delegation

Use only if more than one agent is available and the owner agrees. One agent owns a set of files at a time.

| Role | Owns | Never |
|---|---|---|
| Implementer | One module or frontend feature on its own branch | Edits another agent's files |
| Reviewer | Comments only; ideally a different model or a new session | Changes the code it reviews |
| Test writer | Tests derived from acceptance criteria | Weakens a test to make it pass |

Migrations, `common`, `config` and the API contract are shared: change them in one branch at a time.

## 4. Rollback

| Case | Action |
|---|---|
| Faulty merge | `git revert` in a new pull request; never rewrite `main` |
| Faulty release | Redeploy the previous image tag. To a version before M3-01: [only in these steps](#back-to-a-version-before-m3-01) |
| Faulty migration | Forward-fix migration. Restore a backup only for data loss, accepting loss since that backup |
| Leaked secret | Rotate first, then clean up |

Because the previous version may have to run on the new schema, breaking schema changes are spread over two releases.

### Back to a version before M3-01

Two different questions. **Does the old version run on the database?** Yes: it starts on V9 and V10, and the functions that were tried work ([V9](M3_PLAN.md#results-of-m3-01), [V10](M3_PLAN.md#results-of-m3-02)). Password reset and the complete command for the first admin were not tried. **Does it keep the rules for rights?** No. It does not know the grant in the session (E4) and takes the role alone as proof. So from the first granted SELLER role on, an open customer session, perhaps a stolen one, becomes a seller session at once.

As soon as one account has, or had, the role SELLER:

1. Stop the traffic to the application.
2. Stop every backend that can create or use a session.
3. End **all** sessions with the approved operating procedure.
4. Only then start the old version.
5. Never run backends from before and after M3-01 side by side, not even for a moment.
6. Keep V9 with the column `grant_id`, and V10 with its tables. Nothing in the database is undone.

**Open:** there is no approved procedure for step 3 yet. The owner approves one before the first shop can be approved outside of development (M3-03 creates the first SELLER roles).

## 5. Bugs

Record: steps, expected, actual, environment, request ID, severity.

| Severity | Meaning | Response |
|---|---|---|
| Critical | Wrong money or stock, data exposure, site unusable | Stop feature work |
| High | Main journey broken with no workaround | Before the milestone ends |
| Medium / Low | Workaround exists / cosmetic | Prioritise normally |

## 6. Decisions and documents

- Write an ADR when a choice is expensive to reverse. Accepted ADRs are not rewritten; a new one supersedes them.
- Only the owner changes an ADR to Accepted.
- Each fact has one home, listed in [PROJECT_OVERVIEW.md](PROJECT_OVERVIEW.md#document-map). Link to it instead of copying.
