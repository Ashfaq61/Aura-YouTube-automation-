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

test('modules 26-45 skill os enforces test-gated creation, security scan, upgrade/rollback, agent benchmarks, checkpointed workflows, and knowledge ACLs', async () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'aura-skill-os-'));
  const skillStateFilePath = path.join(dir, 'skills.json');
  const { server } = createAuraBackendServer({
    stateFilePath: path.join(dir, 'queue.json'),
    agencyStateFilePath: path.join(dir, 'agency.json'),
    skillStateFilePath
  });
  await new Promise((r) => server.listen(0, '127.0.0.1', r));
  const { port } = server.address();
  const base = `http://127.0.0.1:${port}`;
  try {
    // 1. All 19 categories and seeded verified skills present
    const listRes = await fetch(`${base}/api/skills`);
    assert.equal(listRes.status, 200);
    const listBody = await listRes.json();
    assert.equal(listBody.categories.length, 19);
    assert.ok(listBody.count >= 3);

    // 2. Skill discovery & duplicate detection
    const discRes = await fetch(`${base}/api/skills/discover`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ query: 'research' })
    });
    assert.equal(discRes.status, 200);
    const discBody = await discRes.json();
    assert.ok(discBody.candidates.some((c) => c.sourcePlatform === 'MCP'));
    assert.ok(discBody.candidates.some((c) => c.duplicate === true));

    // 3. Security gate blocks malicious / leaked token / DCL skill creation
    const unsafeRes = await fetch(`${base}/api/skills/create`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        name: 'Unsafe Skill',
        implementationCode: 'function run() { return DexClassLoader("evil.dex"); }',
        unitTestsCode: 'run();'
      })
    });
    assert.equal(unsafeRes.status, 403);

    // 4. Module 27 gate: Failing unit tests prevent registration
    const failingTestRes = await fetch(`${base}/api/skills/create`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        skillId: 'skill_broken_test',
        name: 'Broken Math',
        implementationCode: 'function run(i) { return { sum: (i.a || 0) - (i.b || 0) }; }',
        unitTestsCode: 'if (run({ a: 2, b: 3 }).sum !== 5) throw new Error("Expected 5");'
      })
    });
    assert.equal(failingTestRes.status, 422);
    const afterFailList = await (await fetch(`${base}/api/skills`)).json();
    assert.equal(afterFailList.skills.some((s) => s.skillId === 'skill_broken_test'), false);

    // 5. Verified skill creation -> install -> agent ACL execution -> upgrade -> rollback
    const createOkRes = await fetch(`${base}/api/skills/create`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        skillId: 'skill_custom_roi',
        name: 'Channel ROI Calculator',
        category: 'Business',
        implementationCode: 'function run(i) { const rev = Number(i.rev || 0), cost = Number(i.cost || 0); return { profit: rev - cost }; }',
        unitTestsCode: 'if (run({ rev: 100, cost: 40 }).profit !== 60) throw new Error("ROI mismatch");',
        autoInstall: false,
        assignedAgentIds: ['analytics-reporter']
      })
    });
    assert.equal(createOkRes.status, 201);

    const installRes = await fetch(`${base}/api/skills/install`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ skillId: 'skill_custom_roi', assignedAgentIds: ['analytics-reporter'] })
    });
    assert.equal(installRes.status, 200);

    const allowedExec = await fetch(`${base}/api/skills/execute`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ skillId: 'skill_custom_roi', agentId: 'analytics-reporter', input: { rev: 250, cost: 50 } })
    });
    assert.equal(allowedExec.status, 200);
    assert.equal((await allowedExec.json()).output.profit, 200);

    const deniedExec = await fetch(`${base}/api/skills/execute`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ skillId: 'skill_custom_roi', agentId: 'unauthorized-agent', input: { rev: 250, cost: 50 } })
    });
    assert.equal(deniedExec.status, 403);

    const upgRes = await fetch(`${base}/api/skills/upgrade`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        skillId: 'skill_custom_roi',
        implementationCode: 'function run(i) { const rev = Number(i.rev || 0), cost = Number(i.cost || 0); return { profit: rev - cost, margin: rev > 0 ? (rev - cost) / rev : 0 }; }',
        unitTestsCode: 'if (run({ rev: 100, cost: 25 }).margin !== 0.75) throw new Error("Margin failure");'
      })
    });
    assert.equal(upgRes.status, 200);
    assert.equal((await upgRes.json()).skill.version, '1.0.1');

    const rbRes = await fetch(`${base}/api/skills/rollback`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ skillId: 'skill_custom_roi' })
    });
    assert.equal(rbRes.status, 200);
    assert.equal((await rbRes.json()).skill.version, '1.0.0');

    // 6. Module 44 failure-driven skill learning & benchmark uplift
    const benchRes = await fetch(`${base}/api/agents/benchmark`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        agentId: 'engineering-ai-engineer',
        taskPrompt: 'Synthesize weekly competitor gap matrix',
        simulateMissingSkill: true
      })
    });
    assert.equal(benchRes.status, 200);
    const benchBody = await benchRes.json();
    assert.equal(benchBody.ok, true);
    assert.ok(benchBody.benchmark.afterScore > benchBody.benchmark.beforeScore);
    assert.ok(benchBody.benchmark.learnedSkillId.length > 0);

    // 7. Module 41 Human approval gate + checkpoint persistence across server restart
    const composeRes = await fetch(`${base}/api/workflows/compose`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        name: 'Research & Monetization Pipeline',
        objectivePrompt: 'Evaluate YouTube shorts monetization gaps',
        requiresApproval: true
      })
    });
    assert.equal(composeRes.status, 201);
    const wfId = (await composeRes.json()).workflow.workflowId;

    const pauseRes = await fetch(`${base}/api/workflows/execute`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ workflowId: wfId, approved: false })
    });
    assert.equal(pauseRes.status, 200);
    const paused = await pauseRes.json();
    assert.equal(paused.pausedForApproval, true);
    assert.equal(paused.workflow.lastCheckpointStep, 1);

    // Restart fresh server instance reading same state file
    server.close();
    const { server: server2 } = createAuraBackendServer({
      stateFilePath: path.join(dir, 'queue.json'),
      agencyStateFilePath: path.join(dir, 'agency.json'),
      skillStateFilePath
    });
    await new Promise((r) => server2.listen(0, '127.0.0.1', r));
    const port2 = server2.address().port;
    try {
      const resumeRes = await fetch(`http://127.0.0.1:${port2}/api/workflows/execute`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ workflowId: wfId, resumeFromCheckpoint: true, approved: true })
      });
      assert.equal(resumeRes.status, 200);
      const completed = await resumeRes.json();
      assert.equal(completed.workflow.status, 'COMPLETED');
      assert.equal(completed.workflow.logs.length, 3); // step1 complete + pause + step2 complete

      // 8. Knowledge graph ACLs & live resource telemetry
      await fetch(`http://127.0.0.1:${port2}/api/memory/knowledge`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          title: 'Private Pricing Playbook',
          content: 'Enterprise sponsor rate floor is $2500.',
          allowedRoles: ['OWNER', 'analytics-reporter']
        })
      });
      const devSearch = await (await fetch(`http://127.0.0.1:${port2}/api/memory/knowledge?requesterId=analytics-reporter&query=Pricing`)).json();
      assert.equal(devSearch.count, 1);
      const deniedSearch = await (await fetch(`http://127.0.0.1:${port2}/api/memory/knowledge?requesterId=external-guest&query=Pricing`)).json();
      assert.equal(deniedSearch.count, 0);

      const telRes = await fetch(`http://127.0.0.1:${port2}/api/resources/telemetry`);
      assert.equal(telRes.status, 200);
      const telBody = await telRes.json();
      assert.ok(telBody.cpuCores >= 1);
      assert.ok(telBody.ramTotalMb > 0);
    } finally {
      server2.close();
    }
  } finally {
    server.close();
  }
});

test('modules 46-57 enterprise backend enforces A2A network, scheduler dedupe, recovery, business financial gate, device revocation & acceptance gate', async () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'aura-ent-'));
  const { server } = createAuraBackendServer({
    stateFilePath: path.join(dir, 'queue.json'),
    agencyStateFilePath: path.join(dir, 'agency.json'),
    skillStateFilePath: path.join(dir, 'skills.json'),
    enterpriseStateFilePath: path.join(dir, 'enterprise.json')
  });
  await new Promise((r) => server.listen(0, '127.0.0.1', r));
  const { port } = server.address();
  const base = `http://127.0.0.1:${port}`;
  try {
    // 1. A2A network discovery, registration & structured discussion
    const a2aList = await (await fetch(`${base}/api/a2a/agents?query=drive`)).json();
    assert.ok(a2aList.agents.length >= 1);
    const discRes = await fetch(`${base}/api/a2a/discuss`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        fromAgentId: 'a2a-youtube-strategist',
        toAgentId: 'agntcy-drive-editor',
        topic: 'Drive Shorts Pipeline Optimization',
        content: 'Use 9:16 blurred backdrop + Urdu subtitles for 28% higher retention.'
      })
    });
    assert.equal(discRes.status, 201);

    // 2. Global Priority Scheduler deduplication & execution
    const schedDup = await fetch(`${base}/api/scheduler/schedule`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ name: 'Google Drive to YouTube Reels Scan', priority: 'HIGH' })
    });
    assert.equal((await schedDup.json()).deduplicated, true);
    const runDue = await fetch(`${base}/api/scheduler/run-due`, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: '{}' });
    assert.equal(runDue.status, 200);
    assert.ok((await runDue.json()).triggered.length >= 5);

    // 3. Disaster recovery self-healing
    const healRes = await fetch(`${base}/api/recovery/heal`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ component: 'DRIVE_SYNC', errorMessage: 'Simulated socket reset' })
    });
    assert.equal(healRes.status, 200);
    assert.equal((await healRes.json()).report.status, 'HEALED');

    // 4. Business operations financial commitment gate
    const bizProp = await (await fetch(`${base}/api/business/propose`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ title: 'Cloud GPU Cluster Subscription', estimatedCostUsd: 49.0, isFinancialCommitment: true })
    })).json();
    const blockedSpend = await fetch(`${base}/api/business/approve`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ itemId: bizProp.item.itemId, ownerApproved: false })
    });
    assert.equal(blockedSpend.status, 403);
    const approvedSpend = await fetch(`${base}/api/business/approve`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ itemId: bizProp.item.itemId, ownerApproved: true })
    });
    assert.equal(approvedSpend.status, 200);

    // 5. Multi-device sync & remote revocation
    const devRes = await (await fetch(`${base}/api/devices/register`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ deviceId: 'pixel_owner_01', deviceName: 'Pixel 9 Pro', platform: 'ANDROID' })
    })).json();
    assert.equal(devRes.device.revoked, false);
    const syncOk = await fetch(`${base}/api/sync/state`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ deviceId: 'pixel_owner_01', stateVersion: 2, payload: { skills: 19 } })
    });
    assert.equal(syncOk.status, 200);
    await fetch(`${base}/api/devices/revoke`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ deviceId: 'pixel_owner_01' })
    });
    const syncRevoked = await fetch(`${base}/api/sync/state`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ deviceId: 'pixel_owner_01', stateVersion: 3 })
    });
    assert.equal(syncRevoked.status, 401);

    // 6. Final Production Acceptance Gate blocks ACTIVE if tests did not pass
    const gateBlock = await fetch(`${base}/api/acceptance/verify`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ key: 'drive_to_youtube', status: 'ACTIVE', testStatus: 'PENDING' })
    });
    assert.equal(gateBlock.status, 409);
    const gatePass = await fetch(`${base}/api/acceptance/verify`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ key: 'drive_to_youtube', status: 'ACTIVE', testStatus: 'PASSED' })
    });
    assert.equal(gatePass.status, 200);
  } finally {
    server.close();
  }
});

test('moneyprinterturbo proxy enforces honest 503 offline, forwards x-api-key, enqueues jobs, and rate-limits bursts', async () => {
  const http = await import('node:http');
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'aura-mpt-'));

  // 1. Offline / unconfigured MPT must return 503 honestly
  const { server: offlineSrv } = createAuraBackendServer({ stateFilePath: path.join(dir, 'offline-queue.json') });
  await new Promise((r) => offlineSrv.listen(0, '127.0.0.1', r));
  try {
    const baseOff = `http://127.0.0.1:${offlineSrv.address().port}`;
    const hOff = await fetch(`${baseOff}/api/mpt/health`);
    assert.equal(hOff.status, 503);
    const vOff = await fetch(`${baseOff}/api/mpt/videos`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ video_subject: 'Test topic' })
    });
    assert.equal(vOff.status, 503);
  } finally {
    offlineSrv.close();
  }

  // 2. Local upstream mock simulating MoneyPrinterTurbo FastAPI v1
  let receivedKey = '';
  const mptUpstream = http.createServer(async (req, res) => {
    receivedKey = req.headers['x-api-key'] || '';
    res.writeHead(200, { 'Content-Type': 'application/json' });
    if (req.url === '/ping') {
      res.end(JSON.stringify({ message: 'pong' }));
    } else if (req.url === '/api/v1/scripts') {
      res.end(JSON.stringify({ status: 200, data: { video_script: 'AI changes video production fast.' } }));
    } else if (req.url === '/api/v1/videos') {
      res.end(JSON.stringify({ status: 200, data: { task_id: 'mpt_task_99' } }));
    } else if (req.url === '/api/v1/tasks/mpt_task_99') {
      res.end(JSON.stringify({ status: 200, data: { state: 4, progress: 100, videos: ['/tasks/mpt_task_99/final.mp4'] } }));
    } else {
      res.end('{}');
    }
  });
  await new Promise((r) => mptUpstream.listen(0, '127.0.0.1', r));
  const mptPort = mptUpstream.address().port;

  const { server: apiSrv } = createAuraBackendServer({
    stateFilePath: path.join(dir, 'mpt-queue.json'),
    moneyprinterUrl: `http://127.0.0.1:${mptPort}`,
    moneyprinterApiKey: 'mpt-secret-xyz',
    rateLimitMax: 6
  });
  await new Promise((r) => apiSrv.listen(0, '127.0.0.1', r));
  const base = `http://127.0.0.1:${apiSrv.address().port}`;
  try {
    const healthRes = await fetch(`${base}/api/mpt/health`);
    assert.equal(healthRes.status, 200);
    assert.equal((await healthRes.json()).reachable, true);
    assert.equal(receivedKey, 'mpt-secret-xyz');

    const scriptRes = await fetch(`${base}/api/mpt/scripts`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ video_subject: 'Solar Tech', video_language: 'en' })
    });
    assert.equal(scriptRes.status, 200);
    assert.ok((await scriptRes.json()).data.video_script.includes('video production'));

    const vidRes = await fetch(`${base}/api/mpt/videos`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ video_subject: 'Solar Tech', video_aspect: '9:16', voice_name: 'en-US-AndrewMultilingualNeural' })
    });
    assert.equal(vidRes.status, 200);
    assert.equal((await vidRes.json()).data.task_id, 'mpt_task_99');

    const jobsRes = await (await fetch(`${base}/api/jobs`)).json();
    assert.ok(jobsRes.jobs.some((j) => j.type === 'MONEYPRINTER_VIDEO' && j.payload.taskId === 'mpt_task_99'));

    const taskRes = await fetch(`${base}/api/mpt/tasks/mpt_task_99`);
    assert.equal(taskRes.status, 200);
    assert.equal((await taskRes.json()).data.progress, 100);

    // 3. Exceed sliding-window rate limit (rateLimitMax=6 -> 7th request must return 429)
    await fetch(`${base}/health`);
    const burst = await fetch(`${base}/health`);
    assert.equal(burst.status, 429);
  } finally {
    apiSrv.close();
    mptUpstream.close();
  }
});




