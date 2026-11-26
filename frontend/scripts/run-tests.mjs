import { spawnSync } from 'node:child_process';
import { mkdtempSync, rmSync, symlinkSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const projectRoot = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const userArguments = process.argv.slice(2);
const hasWatchArgument = userArguments.some(
  (argument) => argument === '--watch' || argument.startsWith('--watch='),
);
const testArguments = ['test', ...(hasWatchArgument ? [] : ['--watch=false']), ...userArguments];
const angularCli = join(projectRoot, 'node_modules', '@angular', 'cli', 'bin', 'ng.js');

let testRoot = projectRoot;
let temporaryRoot;

if (process.platform === 'win32' && /[()[\]{}]/.test(projectRoot)) {
  temporaryRoot = mkdtempSync(join(tmpdir(), 'mail-system-tests-'));
  testRoot = join(temporaryRoot, 'frontend');
  symlinkSync(projectRoot, testRoot, 'junction');
}

try {
  const result = spawnSync(process.execPath, [angularCli, ...testArguments], {
    cwd: testRoot,
    env: { ...process.env, INIT_CWD: testRoot },
    stdio: 'inherit',
  });

  if (result.error) {
    throw result.error;
  }

  process.exitCode = result.status ?? 1;
} finally {
  if (temporaryRoot) {
    rmSync(temporaryRoot, { recursive: true, force: true });
  }
}
