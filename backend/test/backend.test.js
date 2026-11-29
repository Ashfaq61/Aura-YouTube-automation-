import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { createAuraBackendServer } from '../server.js';
import { PersistentJobQueue } from '../queueStore.js';
import { processNextJob } from '../worker.js';

function tmpStateFile() {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'aura-v7-'));
  return path.join(dir, 'queue.json');
}

test('health endpoint reports server and worker capability snapshot', async () => {
  const statePath = tmpStateFile();
  const { server } = createAuraBackendServer({ stateFilePath: statePath });
  await new Promise((r) => server.listen(0, '127.0.0.1', r));
  const { port } = server.address();
  try {
    const resp = await fetch(`http://127.0.0.1:${port}/health`);
    assert.equal(resp.status, 200);
    const body = await resp.json();
    assert.equal(body.status, 'ok');
    assert.equal(body.workerRunning, true);
    assert.ok(body.capabilities);
  } finally {
    server.close();
  }
});

test('multi-channel isolation, budget enforcement, crash recovery, and emergency stop', async () => {
  const statePath = tmpStateFile();
  const queue1 = new PersistentJobQueue(statePath);

  queue1.upsertChannelPolicy('ch_ai', { niche: 'AI Tech', dailyBudgetUsd: 5.0 });
  queue1.upsertChannelPolicy('ch_hist', { niche: 'History', dailyBudgetUsd: 1.0 });

  // Exhaust ch_hist budget while ch_ai remains unaffected
  queue1.recordSpend('ch_hist', 1.25);
  const blockedHist = queue1.enqueueJob({ type: 'VIDEO_PRODUCE', channelId: 'ch_hist' });
  assert.equal(blockedHist.blocked, true);
  assert.equal(blockedHist.reason, 'CHANNEL_DAILY_BUDGET_REACHED');

  const queuedAi = queue1.enqueueJob({ type: 'VIDEO_PRODUCE', channelId: 'ch_ai', idempotencyKey: 'ai-001' });
  assert.ok(queuedAi.job);
  const dedupAi = queue1.enqueueJob({ type: 'VIDEO_PRODUCE', channelId: 'ch_ai', idempotencyKey: 'ai-001' });
  assert.equal(dedupAi.deduplicated, true);

  // Simulate mid-run crash at step 4 and reload fresh queue instance from disk
  queue1.updateJobCheckpoint(queuedAi.job.id, { status: 'RUNNING', step: 4 });
  const restartedQueue = new PersistentJobQueue(statePath);
  const recoveredCount = restartedQueue.recoverInterruptedJobs();
  assert.equal(recoveredCount, 1);

  const finished = await processNextJob(restartedQueue, async (j) => `Resumed ${j.id} from step ${j.step}`);
  assert.equal(finished.status, 'COMPLETED');
  assert.equal(finished.step, 10);

  // Emergency stop halts new jobs immediately
  restartedQueue.setEmergencyStop(true);
  const halted = restartedQueue.enqueueJob({ type: 'VIDEO_PRODUCE', channelId: 'ch_ai' });
  assert.equal(halted.blocked, true);
  assert.equal(halted.reason, 'EMERGENCY_STOP_ACTIVE');
});

test('provider fallback engine selects cheapest working provider when primary fails', async () => {
  const statePath = tmpStateFile();
  const { server } = createAuraBackendServer({ stateFilePath: statePath });
  await new Promise((r) => server.listen(0, '127.0.0.1', r));
  const { port } = server.address();
  try {
    const resp = await fetch(`http://127.0.0.1:${port}/api/providers/route-test`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        providers: [
          { id: 'broken_cheapest', model: 'm1', costPer1k: 0.0001, simulateFailure: true },
          { id: 'expensive_healthy', model: 'm3', costPer1k: 0.05, simulateFailure: false },
          { id: 'mid_healthy', model: 'm2', costPer1k: 0.001, simulateFailure: false }
        ]
      })
    });
    assert.equal(resp.status, 200);
    const data = await resp.json();
    assert.equal(data.ok, true);
    assert.equal(data.providerId, 'mid_healthy');
    assert.equal(data.fallbackAttempts, 1);
  } finally {
    server.close();
  }
});

test('agency-agents backend enforces tool permissions, shared memory ACLs, import gate & version rollback', async () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'aura-agency-'));
  const { server } = createAuraBackendServer({
    stateFilePath: path.join(dir, 'queue.json'),
    agencyStateFilePath: path.join(dir, 'agency.json')
  });
  await new Promise((r) => server.listen(0, '127.0.0.1', r));
  const { port } = server.address();
  const base = `http://127.0.0.1:${port}`;
  try {
    const allRes = await fetch(`${base}/api/agency/agents`);
    const allBody = await allRes.json();
    assert.equal(allBody.count, 268);

    const ytRes = await fetch(`${base}/api/agency/agents?teamTag=YOUTUBE_SPECIALIST`);
    assert.equal((await ytRes.json()).count, 9);

    const devRes = await fetch(`${base}/api/agency/agents?teamTag=DEVELOPMENT`);
    assert.equal((await devRes.json()).count, 8);

    // Execute allowed tool vs blocked tool
    const okExec = await fetch(`${base}/api/agency/execute`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ agentId: 'product-trend-researcher', taskPrompt: 'Scan AI trends', requiredTool: 'trends_rss' })
    });
    assert.equal(okExec.status, 200);

    const blockedExec = await fetch(`${base}/api/agency/execute`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ agentId: 'marketing-tiktok-strategist', taskPrompt: 'Inspect CI', requiredTool: 'ci_workflow_inspect' })
    });
    assert.equal(blockedExec.status, 403);

    // Controlled Shared Memory ACL check
    await fetch(`${base}/api/agency/memory`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        writerId: 'OWNER',
        memoryKey: 'dev_only_key',
        namespace: 'dev_ci',
        value: 'Keystore config verified',
        readRoles: ['DEVELOPMENT'],
        writeRoles: ['OWNER']
      })
    });
    const allowedRead = await fetch(`${base}/api/agency/memory?key=dev_only_key&requesterId=engineering-devops-automator`);
    assert.equal(allowedRead.status, 200);
    const deniedRead = await fetch(`${base}/api/agency/memory?key=dev_only_key&requesterId=marketing-tiktok-strategist`);
    assert.equal(deniedRead.status, 403);

    // Import security evaluation & version rollback
    const blockedImp = await fetch(`${base}/api/agency/import`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ name: 'BadAgent', rawMarkdown: 'DexClassLoader("evil.dex")', license: 'MIT' })
    });
    assert.equal(blockedImp.status, 403);

    const upd = await fetch(`${base}/api/agency/update`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ agentId: 'engineering-devops-automator', maxActionsPerRun: 4 })
    });
    assert.equal((await upd.json()).agent.version, '1.0.1');

    const rb = await fetch(`${base}/api/agency/rollback`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ agentId: 'engineering-devops-automator' })
    });
    assert.equal((await rb.json()).agent.version, '1.0.0');
  } finally {
    server.close();
  }
});

test('module 19 github secret scanner blocks sensitive files and workspace inspector returns honest state', async () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'aura-gh-'));
  const { server } = createAuraBackendServer({
    stateFilePath: path.join(dir, 'queue.json'),
    agencyStateFilePath: path.join(dir, 'agency.json')
  });
  await new Promise((r) => server.listen(0, '127.0.0.1', r));
  const { port } = server.address();
  const base = `http://127.0.0.1:${port}`;
  try {
    const statusRes = await fetch(`${base}/api/github/status`);
    assert.equal(statusRes.status, 200);
    const st = await statusRes.json();
    assert.equal(typeof st.isGitRepo, 'boolean');

    const leakyRes = await fetch(`${base}/api/github/scan-secrets`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ files: ['.env', 'my-upload-key.jks', 'package.json'] })
    });
    assert.equal(leakyRes.status, 403);
    const leakyBody = await leakyRes.json();
    assert.equal(leakyBody.clean, false);
    assert.ok(leakyBody.violations.length >= 2);

    const cleanRes = await fetch(`${base}/api/github/scan-secrets`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ files: ['package.json', '.github/workflows/build-apk.yml'] })
    });
    assert.equal(cleanRes.status, 200);
  } finally {
    server.close();
  }
});


