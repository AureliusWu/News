import assert from 'node:assert/strict';
import { execFileSync, spawnSync } from 'node:child_process';
import { mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import test from 'node:test';

const workflow = readFileSync(new URL('../.github/workflows/deploy-gh-pages.yml', import.meta.url), 'utf8').replaceAll('\r\n', '\n');
const bindingStep = workflow.split('      - name: Bind the application revision before collecting data\n')[1]
  ?.split('\n      - name: ')[0];
const script = bindingStep?.split('        run: |\n')[1]?.split('\n')
  .map(line => line.slice(10)).join('\n');

function git(cwd, ...args) {
  return execFileSync('git', args, { cwd, encoding: 'utf8' }).trim();
}

function commit(cwd) {
  git(cwd, 'init', '--quiet');
  git(cwd, '-c', 'user.name=Test', '-c', 'user.email=test@example.invalid',
    'commit', '--quiet', '--allow-empty', '-m', cwd);
  return git(cwd, 'rev-parse', 'HEAD');
}

test('a data-only refresh checks out the workflow SHA for operational code', () => {
  assert.match(workflow, /ref: \$\{\{ \(!inputs\.data_only && inputs\.source_ref\) \|\| github\.sha \}\}/);
  assert.match(workflow, /if: inputs\.data_only && inputs\.source_ref != ''[\s\S]*?path: artifacts\/data-only-app-source/);
  assert.match(workflow, /app_bundle\.py restore --expected-revision "\$NEWS_SOURCE_REVISION"/);
});

test('recovery requires main snapshot mode and binds the frozen application separately', t => {
  assert.ok(script);
  const cwd = mkdtempSync(join(tmpdir(), 'news-pages-'));
  t.after(() => rmSync(cwd, { recursive: true }));
  const codeRevision = commit(cwd);
  const app = join(cwd, 'artifacts/data-only-app-source');
  git(cwd, 'clone', '--quiet', '.', app);
  git(app, '-c', 'user.name=Test', '-c', 'user.email=test@example.invalid',
    'commit', '--quiet', '--allow-empty', '-m', 'pinned application');
  const appRevision = git(app, 'rev-parse', 'HEAD');
  assert.notEqual(appRevision, codeRevision);
  const output = join(cwd, 'env');
  function bind(overrides = {}) {
    writeFileSync(output, '');
    const result = spawnSync('bash', ['-e', '-c', script], { cwd, encoding: 'utf8', env: {
      PATH: process.env.PATH, GITHUB_ENV: output, GITHUB_REF: 'refs/heads/main',
      GITHUB_SHA: codeRevision, PAGES_DATA_MODE: 'snapshot', DATA_ONLY: 'true',
      SOURCE_REF: 'v1.1.0', FORMAL_BUILD: 'false', RESTORE_RELEASE: '', ...overrides,
    } });
    return { status: result.status, output: readFileSync(output, 'utf8') };
  }
  assert.deepEqual(bind(), { status: 0, output: `NEWS_SOURCE_REVISION=${appRevision}\n` });
  assert.deepEqual(bind({ DATA_ONLY: 'false' }), { status: 0, output: `NEWS_SOURCE_REVISION=${codeRevision}\n` });
  for (const invalid of [{ GITHUB_SHA: appRevision }, { GITHUB_REF: 'refs/heads/topic' },
    { PAGES_DATA_MODE: 'api' }, { FORMAL_BUILD: 'true' }, { RESTORE_RELEASE: 'v1.1.0' }]) {
    const result = bind(invalid);
    assert.equal(result.status, 1);
    assert.equal(result.output, '');
  }
});
