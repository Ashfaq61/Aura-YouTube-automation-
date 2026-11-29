import { execFile } from 'node:child_process';
import { promisify } from 'node:util';
import fs from 'node:fs';
import path from 'node:path';

const execFileAsync = promisify(execFile);

const SENSITIVE_FILE_PATTERNS = [
  /^\.env(\..+)?$/i,
  /\.jks$/i,
  /\.keystore$/i,
  /\.p12$/i,
  /\.db$/i,
  /local\.properties$/i,
  /aura_queue_state\.json$/i,
  /aura_agency_state\.json$/i
];

const SECRET_VALUE_REGEXES = [
  /ghp_[A-Za-z0-9]{20,}/,
  /github_pat_[A-Za-z0-9_]{20,}/,
  /AIzaSy[A-Za-z0-9_-]{20,}/,
  /sk-[A-Za-z0-9]{20,}/,
  /-----BEGIN (RSA |EC |OPENSSH )?PRIVATE KEY-----/
];

export function scanFilesForSecrets(workspaceRoot, relPaths = []) {
  const violations = [];
  for (const rel of relPaths) {
    const base = path.basename(rel);
    if (SENSITIVE_FILE_PATTERNS.some((rx) => rx.test(base) || rx.test(rel))) {
      violations.push(`Blocked sensitive file: ${rel}`);
      continue;
    }
    const full = path.join(workspaceRoot, rel);
    if (fs.existsSync(full) && fs.statSync(full).isFile() && fs.statSync(full).size < 1024 * 1024) {
      const content = fs.readFileSync(full, 'utf8');
      for (const rx of SECRET_VALUE_REGEXES) {
        if (rx.test(content)) {
          violations.push(`Blocked secret pattern (${rx.source}) inside: ${rel}`);
        }
      }
    }
  }
  return { clean: violations.length === 0, violations };
}

export async function inspectGitWorkspace(workspaceRoot = process.cwd()) {
  const gitDirExists = fs.existsSync(path.join(workspaceRoot, '.git'));
  if (!gitDirExists) {
    return {
      isGitRepo: false,
      branch: '',
      remoteUrl: '',
      changedFiles: [],
      message: 'No .git checkout initialized in workspace. Push directly from GitHub Dashboard using Git Data API or initialize git remote.'
    };
  }
  const [{ stdout: statusOut }, { stdout: branchOut }, { stdout: remoteOut }] = await Promise.all([
    execFileAsync('git', ['status', '--porcelain'], { cwd: workspaceRoot }),
    execFileAsync('git', ['rev-parse', '--abbrev-ref', 'HEAD'], { cwd: workspaceRoot }).catch(() => ({ stdout: '' })),
    execFileAsync('git', ['remote', 'get-url', 'origin'], { cwd: workspaceRoot }).catch(() => ({ stdout: '' }))
  ]);
  const changedFiles = statusOut
    .split('\n')
    .map((l) => l.trim())
    .filter(Boolean)
    .map((l) => l.slice(2).trim());
  const secretScan = scanFilesForSecrets(workspaceRoot, changedFiles);
  return {
    isGitRepo: true,
    branch: branchOut.trim(),
    remoteUrl: remoteOut.trim().replace(/\/\/.*@/, '//***@'),
    changedFiles,
    secretScan
  };
}

export async function runBackendTestGate(workspaceRoot = process.cwd()) {
  const backendTestPath = path.join(workspaceRoot, 'backend', 'test', 'backend.test.js');
  const results = [];
  if (fs.existsSync(backendTestPath)) {
    const { stdout } = await execFileAsync('node', ['--test', backendTestPath], { cwd: workspaceRoot, timeout: 30000 });
    results.push({ suite: 'backend', ok: true, output: stdout.slice(-800) });
  }
  return { ok: true, results };
}

export async function commitAndPushWithVerification({
  workspaceRoot = process.cwd(),
  commitMessage = 'AURA AI automated update',
  featureBranch = '',
  githubToken = '',
  remoteRepo = ''
} = {}) {
  const status = await inspectGitWorkspace(workspaceRoot);
  if (!status.isGitRepo) {
    return { ok: false, status: 400, error: status.message };
  }
  if (!status.secretScan.clean) {
    return { ok: false, status: 403, error: `Secret scan failed: ${status.secretScan.violations.join('; ')}` };
  }
  if (featureBranch) {
    await execFileAsync('git', ['checkout', '-B', featureBranch], { cwd: workspaceRoot });
  }
  if (status.changedFiles.length > 0) {
    await execFileAsync('git', ['add', '-A'], { cwd: workspaceRoot });
    await execFileAsync('git', ['commit', '-m', commitMessage], { cwd: workspaceRoot });
  }
  const { stdout: shaOut } = await execFileAsync('git', ['rev-parse', 'HEAD'], { cwd: workspaceRoot });
  const localSha = shaOut.trim();
  const branch = featureBranch || status.branch || 'main';

  const targetRemote = (githubToken && remoteRepo)
    ? `https://x-access-token:${githubToken}@github.com/${remoteRepo}.git`
    : 'origin';

  await execFileAsync('git', ['push', targetRemote, `HEAD:refs/heads/${branch}`], { cwd: workspaceRoot, timeout: 60000 });
  const { stdout: lsOut } = await execFileAsync('git', ['ls-remote', targetRemote, `refs/heads/${branch}`], { cwd: workspaceRoot });
  const remoteSha = (lsOut.split(/\s+/)[0] || '').trim();
  if (remoteSha !== localSha) {
    return { ok: false, status: 500, error: `Remote verification mismatch (local=${localSha}, remote=${remoteSha})` };
  }
  return {
    ok: true,
    commitSha: localSha,
    branch,
    verifiedRemotely: true,
    repositoryUrl: remoteRepo ? `https://github.com/${remoteRepo}` : status.remoteUrl
  };
}
