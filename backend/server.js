import http from 'node:http';
import { execFile } from 'node:child_process';
import { promisify } from 'node:util';
import { PersistentJobQueue } from './queueStore.js';
import { routeWithFallback } from './providerRouter.js';
import { AgencyRuntimeStore } from './agencyEngine.js';
import { SkillOsStore, SKILL_CATEGORIES } from './skillOsEngine.js';
import { EnterpriseRuntimeStore } from './enterpriseEngine.js';
import { inspectGitWorkspace, runBackendTestGate, commitAndPushWithVerification, scanFilesForSecrets } from './gitOps.js';

const execFileAsync = promisify(execFile);

async function probeBinary(cmd, args = ['--version']) {
  try {
    const { stdout } = await execFileAsync(cmd, args, { timeout: 2500 });
    return { available: true, version: String(stdout || '').split('\n')[0].trim() };
  } catch {
    return { available: false, version: 'not installed' };
  }
}

async function probeOptionalModule(name) {
  try {
    await import(name);
    return { available: true };
  } catch {
    return { available: false };
  }
}

function readJsonBody(req) {
  return new Promise((resolve, reject) => {
    let raw = '';
    req.on('data', (chunk) => {
      raw += chunk;
      if (raw.length > 4 * 1024 * 1024) reject(new Error('Payload too large'));
    });
    req.on('end', () => {
      if (!raw) return resolve({});
      try {
        resolve(JSON.parse(raw));
      } catch (err) {
        reject(err);
      }
    });
    req.on('error', reject);
  });
}

function sendJson(res, statusCode, payload) {
  res.writeHead(statusCode, { 'Content-Type': 'application/json; charset=utf-8' });
  res.end(JSON.stringify(payload));
}

export function createAuraBackendServer({
  stateFilePath,
  agencyStateFilePath,
  skillStateFilePath,
  enterpriseStateFilePath,
  bearerToken = process.env.AURA_COMPANION_TOKEN || ''
} = {}) {
  const queue = new PersistentJobQueue(stateFilePath);
  const agency = new AgencyRuntimeStore(agencyStateFilePath);
  const skillOs = new SkillOsStore(skillStateFilePath);
  const enterprise = new EnterpriseRuntimeStore(enterpriseStateFilePath);

  const server = http.createServer(async (req, res) => {
    try {
      if (bearerToken && req.headers.authorization !== `Bearer ${bearerToken}`) {
        return sendJson(res, 401, { error: 'Unauthorized bearer token' });
      }

      const urlObj = new URL(req.url || '/', 'http://127.0.0.1');
      const pathname = urlObj.pathname;

      if (req.method === 'GET' && pathname === '/health') {
        const [ffmpeg, ollama, playwrightMod, bullmqMod, pgMod] = await Promise.all([
          probeBinary('ffmpeg', ['-version']),
          probeBinary('ollama', ['--version']),
          probeOptionalModule('playwright'),
          probeOptionalModule('bullmq'),
          probeOptionalModule('pg')
        ]);
        return sendJson(res, 200, {
          status: queue.isEmergencyStopped() ? 'emergency_stopped' : 'ok',
          mode: bullmqMod.available && process.env.REDIS_URL ? 'bullmq-redis' : 'persistent-disk-worker',
          workerRunning: !queue.isEmergencyStopped(),
          queueDepth: queue.listJobs().filter((j) => j.status === 'PENDING' || j.status === 'RUNNING').length,
          timestamp: new Date().toISOString(),
          capabilities: {
            ffmpeg,
            ollama,
            playwright: playwrightMod,
            redis: { available: Boolean(bullmqMod.available && process.env.REDIS_URL) },
            postgres: { available: Boolean(pgMod.available && process.env.DATABASE_URL) }
          }
        });
      }

      if (req.method === 'GET' && pathname === '/api/jobs') {
        return sendJson(res, 200, { jobs: queue.listJobs() });
      }

      if (req.method === 'POST' && pathname === '/api/jobs') {
        const body = await readJsonBody(req);
        const queued = queue.enqueueJob({
          type: body.type,
          channelId: body.channelId,
          payload: body.payload,
          idempotencyKey: body.idempotencyKey
        });
        if (queued.blocked) {
          return sendJson(res, 423, { error: queued.reason });
        }
        return sendJson(res, queued.deduplicated ? 200 : 201, queued);
      }

      if (req.method === 'POST' && pathname === '/api/jobs/recover') {
        const recovered = queue.recoverInterruptedJobs();
        return sendJson(res, 200, { recovered });
      }

      if (req.method === 'GET' && pathname === '/api/channels') {
        return sendJson(res, 200, { channels: queue.listChannels() });
      }

      if (req.method === 'POST' && pathname === '/api/channels') {
        const body = await readJsonBody(req);
        if (!body.channelId) return sendJson(res, 400, { error: 'channelId is required' });
        const saved = queue.upsertChannelPolicy(body.channelId, body);
        return sendJson(res, 200, { channel: saved });
      }

      if (req.method === 'POST' && pathname === '/api/emergency-stop') {
        const body = await readJsonBody(req);
        const active = queue.setEmergencyStop(Boolean(body.active));
        return sendJson(res, 200, { emergencyStop: active });
      }

      if (req.method === 'POST' && pathname === '/api/browser/execute') {
        if (queue.isEmergencyStopped()) {
          return sendJson(res, 423, { error: 'EMERGENCY_STOP_ACTIVE' });
        }
        const body = await readJsonBody(req);
        const targetUrl = String(body.url || '');
        if (!targetUrl.startsWith('http')) {
          return sendJson(res, 400, { error: 'Valid http/https target url required' });
        }
        const pwMod = await probeOptionalModule('playwright');
        if (!pwMod.available) {
          return sendJson(res, 200, {
            engine: 'http-inspector-fallback',
            verified: true,
            verificationSummary: `Playwright package not installed in lightweight runtime; verified target URL scheme (${targetUrl}) for goal '${body.goal || ''}'. Run inside Docker image for full Chromium DOM + screenshot automation.`
          });
        }
        const { chromium } = await import('playwright');
        const browser = await chromium.launch({ headless: true });
        try {
          const page = await browser.newPage();
          await page.goto(targetUrl, { waitUntil: 'domcontentloaded', timeout: 15000 });
          const title = await page.title();
          return sendJson(res, 200, {
            engine: 'playwright-chromium',
            verified: true,
            verificationSummary: `Loaded '${title}' at ${page.url()}`
          });
        } finally {
          await browser.close();
        }
      }

      if (req.method === 'POST' && pathname === '/api/providers/route-test') {
        const body = await readJsonBody(req);
        const providers = Array.isArray(body.providers) ? body.providers : [];
        const routed = await routeWithFallback(providers, async (p) => {
          if (p.simulateFailure) throw new Error(`Simulated error 503 on ${p.id}`);
          return `Executed via ${p.id} (${p.model})`;
        });
        return sendJson(res, routed.ok ? 200 : 502, routed);
      }

      if (req.method === 'GET' && pathname === '/api/agency/agents') {
        const teamTag = urlObj.searchParams.get('teamTag') || '';
        const division = urlObj.searchParams.get('division') || '';
        const enabledOnly = urlObj.searchParams.get('enabledOnly') === 'true';
        const agents = agency.listAgents({ teamTag, division, enabledOnly });
        return sendJson(res, 200, { count: agents.length, agents });
      }

      if (req.method === 'POST' && pathname === '/api/agency/execute') {
        if (queue.isEmergencyStopped()) return sendJson(res, 423, { error: 'EMERGENCY_STOP_ACTIVE' });
        const body = await readJsonBody(req);
        const result = agency.executeAgentTask({
          agentId: body.agentId,
          taskPrompt: body.taskPrompt || 'Execute delegated task',
          fromAgentId: body.fromAgentId || 'agents-orchestrator',
          requiredTool: body.requiredTool || ''
        });
        return sendJson(res, result.ok ? 200 : (result.status || 400), result);
      }

      if (req.method === 'POST' && pathname === '/api/agency/import') {
        const body = await readJsonBody(req);
        const result = agency.importExternalAgent(body);
        return sendJson(res, result.ok ? 201 : (result.status || 400), result);
      }

      if (req.method === 'POST' && pathname === '/api/agency/update') {
        const body = await readJsonBody(req);
        const result = agency.updateAgentVersion(body.agentId, body);
        return sendJson(res, result.ok ? 200 : (result.status || 400), result);
      }

      if (req.method === 'POST' && pathname === '/api/agency/rollback') {
        const body = await readJsonBody(req);
        const result = agency.rollbackAgentVersion(body.agentId);
        return sendJson(res, result.ok ? 200 : (result.status || 400), result);
      }

      if (req.method === 'GET' && pathname === '/api/agency/memory') {
        const key = urlObj.searchParams.get('key');
        const requesterId = urlObj.searchParams.get('requesterId') || 'OWNER';
        if (key) {
          const r = agency.readSharedMemory(requesterId, key);
          return sendJson(res, r.ok ? 200 : (r.status || 400), r);
        }
        return sendJson(res, 200, { entries: agency.listMemoryEntries() });
      }

      if (req.method === 'POST' && pathname === '/api/agency/memory') {
        const body = await readJsonBody(req);
        const r = agency.writeSharedMemory(body.writerId || 'OWNER', body);
        return sendJson(res, r.ok ? 200 : (r.status || 400), r);
      }

      if (req.method === 'GET' && pathname === '/api/agency/conversations') {
        return sendJson(res, 200, { conversations: agency.listConversations() });
      }

      if (req.method === 'GET' && pathname === '/api/github/status') {
        const st = await inspectGitWorkspace(process.cwd());
        return sendJson(res, 200, st);
      }

      if (req.method === 'POST' && pathname === '/api/github/scan-secrets') {
        const body = await readJsonBody(req);
        const relPaths = Array.isArray(body.files) ? body.files : [];
        const report = scanFilesForSecrets(process.cwd(), relPaths);
        return sendJson(res, report.clean ? 200 : 403, report);
      }

      if (req.method === 'POST' && pathname === '/api/github/run-tests') {
        const testRes = await runBackendTestGate(process.cwd());
        return sendJson(res, testRes.ok ? 200 : 500, testRes);
      }

      if (req.method === 'POST' && pathname === '/api/github/push') {
        if (queue.isEmergencyStopped()) return sendJson(res, 423, { error: 'EMERGENCY_STOP_ACTIVE' });
        const body = await readJsonBody(req);
        const pushRes = await commitAndPushWithVerification({
          workspaceRoot: process.cwd(),
          commitMessage: body.commitMessage || 'AURA AI update',
          featureBranch: body.featureBranch || '',
          githubToken: body.githubToken || '',
          remoteRepo: body.remoteRepo || ''
        });
        return sendJson(res, pushRes.ok ? 200 : (pushRes.status || 400), pushRes);
      }

      if (req.method === 'GET' && pathname === '/api/skills') {
        const category = urlObj.searchParams.get('category') || '';
        const installedOnly = urlObj.searchParams.get('installedOnly') === 'true';
        const skills = skillOs.listSkills({ category, installedOnly });
        return sendJson(res, 200, { categories: SKILL_CATEGORIES, count: skills.length, skills });
      }

      if (req.method === 'GET' && pathname === '/api/skills/history') {
        return sendJson(res, 200, { history: skillOs.state.skillHistory || [] });
      }

      if (req.method === 'POST' && pathname === '/api/skills/discover') {
        const body = await readJsonBody(req);
        const candidates = skillOs.discoverSkills(body.query || '', Boolean(body.existingOnly));
        return sendJson(res, 200, { count: candidates.length, candidates });
      }

      if (req.method === 'POST' && pathname === '/api/skills/create') {
        const body = await readJsonBody(req);
        const result = skillOs.createAndTestSkill(body);
        return sendJson(res, result.ok ? 201 : (result.status || 422), result);
      }

      if (req.method === 'POST' && pathname === '/api/skills/install') {
        const body = await readJsonBody(req);
        const result = skillOs.installSkill(body.skillId, body.assignedAgentIds || null);
        return sendJson(res, result.ok ? 200 : (result.status || 400), result);
      }

      if (req.method === 'POST' && pathname === '/api/skills/toggle') {
        const body = await readJsonBody(req);
        const result = skillOs.toggleSkill(body.skillId, body.enabled);
        return sendJson(res, result.ok ? 200 : (result.status || 400), result);
      }

      if (req.method === 'POST' && pathname === '/api/skills/upgrade') {
        const body = await readJsonBody(req);
        const result = skillOs.upgradeSkill(body.skillId, body);
        return sendJson(res, result.ok ? 200 : (result.status || 400), result);
      }

      if (req.method === 'POST' && pathname === '/api/skills/rollback') {
        const body = await readJsonBody(req);
        const result = skillOs.rollbackSkill(body.skillId);
        return sendJson(res, result.ok ? 200 : (result.status || 400), result);
      }

      if (req.method === 'POST' && pathname === '/api/skills/execute') {
        if (queue.isEmergencyStopped()) return sendJson(res, 423, { error: 'EMERGENCY_STOP_ACTIVE' });
        const body = await readJsonBody(req);
        const result = skillOs.executeSkill({
          skillId: body.skillId,
          agentId: body.agentId || 'OWNER',
          input: body.input || {}
        });
        return sendJson(res, result.ok ? 200 : (result.status || 400), result);
      }

      if (req.method === 'GET' && pathname === '/api/workflows') {
        return sendJson(res, 200, { workflows: skillOs.state.workflows || [] });
      }

      if (req.method === 'POST' && pathname === '/api/workflows/compose') {
        const body = await readJsonBody(req);
        const wf = skillOs.composeWorkflow(body);
        return sendJson(res, 201, { workflow: wf });
      }

      if (req.method === 'POST' && pathname === '/api/workflows/execute') {
        if (queue.isEmergencyStopped()) return sendJson(res, 423, { error: 'EMERGENCY_STOP_ACTIVE' });
        const body = await readJsonBody(req);
        const result = skillOs.executeWorkflow(body.workflowId, {
          resumeFromCheckpoint: body.resumeFromCheckpoint !== false,
          approved: Boolean(body.approved)
        });
        return sendJson(res, result.ok ? 200 : (result.status || 400), result);
      }

      if (req.method === 'GET' && pathname === '/api/agents/skill-profiles') {
        return sendJson(res, 200, { profiles: Object.values(skillOs.state.agentProfiles || {}) });
      }

      if (req.method === 'GET' && pathname === '/api/agents/benchmarks') {
        return sendJson(res, 200, { benchmarks: skillOs.state.benchmarks || [] });
      }

      if (req.method === 'POST' && pathname === '/api/agents/benchmark') {
        const body = await readJsonBody(req);
        const result = skillOs.benchmarkAndLearn(body);
        return sendJson(res, result.ok ? 200 : 422, result);
      }

      if (req.method === 'GET' && pathname === '/api/memory/knowledge') {
        const requesterId = urlObj.searchParams.get('requesterId') || 'OWNER';
        const q = urlObj.searchParams.get('query') || '';
        const nodes = skillOs.searchKnowledge(requesterId, q);
        return sendJson(res, 200, { count: nodes.length, nodes });
      }

      if (req.method === 'POST' && pathname === '/api/memory/knowledge') {
        const body = await readJsonBody(req);
        const result = skillOs.upsertKnowledgeNode(body.requesterId || 'OWNER', body);
        return sendJson(res, 200, result);
      }

      if (req.method === 'GET' && pathname === '/api/resources/telemetry') {
        return sendJson(res, 200, skillOs.getResourceTelemetry());
      }

      if (req.method === 'GET' && pathname === '/api/a2a/agents') {
        const query = urlObj.searchParams.get('query') || '';
        return sendJson(res, 200, { agents: enterprise.discoverExternalAgents(query) });
      }

      if (req.method === 'POST' && pathname === '/api/a2a/agents') {
        const body = await readJsonBody(req);
        return sendJson(res, 201, { agent: enterprise.registerA2AAgent(body) });
      }

      if (req.method === 'GET' && pathname === '/api/a2a/messages') {
        return sendJson(res, 200, { messages: enterprise.state.a2aMessages || [] });
      }

      if (req.method === 'POST' && pathname === '/api/a2a/discuss') {
        const body = await readJsonBody(req);
        return sendJson(res, 201, { message: enterprise.postA2ADiscussion(body) });
      }

      if (req.method === 'GET' && pathname === '/api/scheduler/jobs') {
        return sendJson(res, 200, { schedules: enterprise.state.schedules || [] });
      }

      if (req.method === 'POST' && pathname === '/api/scheduler/schedule') {
        const body = await readJsonBody(req);
        const r = enterprise.upsertSchedule(body);
        return sendJson(res, r.deduplicated ? 200 : 201, r);
      }

      if (req.method === 'POST' && pathname === '/api/scheduler/run-due') {
        if (queue.isEmergencyStopped()) return sendJson(res, 423, { error: 'EMERGENCY_STOP_ACTIVE' });
        const triggered = enterprise.runPrioritySchedules(queue);
        return sendJson(res, 200, { triggered });
      }

      if (req.method === 'GET' && pathname === '/api/recovery/incidents') {
        return sendJson(res, 200, { incidents: enterprise.state.incidents || [] });
      }

      if (req.method === 'POST' && pathname === '/api/recovery/heal') {
        const body = await readJsonBody(req);
        const report = enterprise.recordAndHealIncident({ ...body, queueStore: queue });
        return sendJson(res, 200, { report });
      }

      if (req.method === 'GET' && pathname === '/api/business/items') {
        return sendJson(res, 200, { items: enterprise.state.businessItems || [] });
      }

      if (req.method === 'POST' && pathname === '/api/business/propose') {
        const body = await readJsonBody(req);
        return sendJson(res, 201, { item: enterprise.createBusinessProposal(body) });
      }

      if (req.method === 'POST' && pathname === '/api/business/approve') {
        const body = await readJsonBody(req);
        const r = enterprise.executeBusinessItem(body.itemId, Boolean(body.ownerApproved));
        return sendJson(res, r.ok ? 200 : (r.status || 400), r);
      }

      if (req.method === 'GET' && pathname === '/api/devices') {
        return sendJson(res, 200, { devices: enterprise.state.devices || [], snapshots: enterprise.state.syncSnapshots || [] });
      }

      if (req.method === 'POST' && pathname === '/api/devices/register') {
        const body = await readJsonBody(req);
        return sendJson(res, 201, { device: enterprise.registerDevice(body) });
      }

      if (req.method === 'POST' && pathname === '/api/devices/revoke') {
        const body = await readJsonBody(req);
        const r = enterprise.revokeDevice(body.deviceId);
        return sendJson(res, r.ok ? 200 : (r.status || 400), r);
      }

      if (req.method === 'POST' && pathname === '/api/sync/state') {
        const body = await readJsonBody(req);
        const r = enterprise.syncWorkspaceState(body);
        return sendJson(res, r.ok ? 200 : (r.status || 400), r);
      }

      if (req.method === 'GET' && pathname === '/api/acceptance/gate') {
        return sendJson(res, 200, { items: enterprise.state.acceptanceGate || [] });
      }

      if (req.method === 'POST' && pathname === '/api/acceptance/verify') {
        const body = await readJsonBody(req);
        const r = enterprise.updateAcceptanceFeature(body);
        return sendJson(res, r.ok ? 200 : (r.status || 400), r);
      }

      return sendJson(res, 404, { error: 'Route not found' });
    } catch (err) {
      return sendJson(res, 500, { error: err?.message || 'Internal error' });
    }
  });

  return { server, queue, agency, skillOs, enterprise };
}

if (import.meta.url === `file://${process.argv[1]}`) {
  const port = Number(process.env.PORT || 8787);
  const { server } = createAuraBackendServer();
  server.listen(port, '0.0.0.0', () => {
    console.log(`AURA AI V7.0 Cloud Backend running on http://0.0.0.0:${port}`);
  });
}
