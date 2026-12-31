import { execFileSync } from 'node:child_process';
import console from 'node:console';
import process from 'node:process';

// Part of "npm run api:check". "git diff" sees only files that Git already knows, so a new generated file would go unnoticed.
// Ignored files count too: nothing in this folder may be missing from the repository.
const files = execFileSync('git', ['ls-files', '--others', '--', 'src/shared/api/generated'], {
  encoding: 'utf8',
});
if (files !== '') {
  console.error(`Generated, but not in Git. Add them:\n${files}`);
  process.exitCode = 1;
}
