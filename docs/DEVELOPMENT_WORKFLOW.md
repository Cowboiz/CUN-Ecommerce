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
| Faulty release | Redeploy the previous image tag |
| Faulty migration | Forward-fix migration. Restore a backup only for data loss, accepting loss since that backup |
| Leaked secret | Rotate first, then clean up |

Because the previous version may have to run on the new schema, breaking schema changes are spread over two releases.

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
