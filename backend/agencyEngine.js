import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const CATALOG_PATH = path.join(__dirname, 'agency_agents_catalog.json');

export class AgencyRuntimeStore {
  constructor(stateFilePath = path.resolve(process.cwd(), 'data', 'aura_agency_state.json')) {
    this.stateFilePath = stateFilePath;
    fs.mkdirSync(path.dirname(this.stateFilePath), { recursive: true });
    this.state = this._load();
    this._seedFromCatalogIfEmpty();
  }

  _load() {
    try {
      if (fs.existsSync(this.stateFilePath)) {
        const parsed = JSON.parse(fs.readFileSync(this.stateFilePath, 'utf8'));
        return {
          agents: parsed.agents || {},
          memory: parsed.memory || {},
          conversations: Array.isArray(parsed.conversations) ? parsed.conversations : [],
          versionHistory: Array.isArray(parsed.versionHistory) ? parsed.versionHistory : []
        };
      }
    } catch {
      // Fallback to fresh initialized state
    }
    return { agents: {}, memory: {}, conversations: [], versionHistory: [] };
  }

  _persist() {
    const tmp = `${this.stateFilePath}.tmp`;
    fs.writeFileSync(tmp, JSON.stringify(this.state, null, 2), 'utf8');
    fs.renameSync(tmp, this.stateFilePath);
  }

  _seedFromCatalogIfEmpty() {
    if (Object.keys(this.state.agents).length > 0) return;
    if (!fs.existsSync(CATALOG_PATH)) return;
    const catalog = JSON.parse(fs.readFileSync(CATALOG_PATH, 'utf8'));
    for (const a of catalog.agents || []) {
      const isCore = a.teamTag === 'YOUTUBE_SPECIALIST' || a.teamTag === 'DEVELOPMENT';
      this.state.agents[a.agentId] = {
        ...a,
        enabled: isCore,
        previousVersionSnapshot: null,
        totalRuns: 0,
        lastRunStatus: 'READY',
        lastOutputSummary: '',
        updatedAt: new Date().toISOString()
      };
    }
    this.state.memory.company_charter = {
      memoryKey: 'company_charter',
      namespace: 'strategy',
      value: 'AURA AI Autonomous YouTube & Engineering Company (msitarzewski/agency-agents MIT).',
      ownerAgentId: 'agents-orchestrator',
      readRoles: ['*'],
      writeRoles: ['OWNER', 'agents-orchestrator'],
      version: 1,
      updatedAt: new Date().toISOString()
    };
    this._persist();
  }

  listAgents({ teamTag = '', division = '', enabledOnly = false } = {}) {
    return Object.values(this.state.agents).filter((a) => {
      if (teamTag && a.teamTag !== teamTag) return false;
      if (division && a.division !== division) return false;
      if (enabledOnly && !a.enabled) return false;
      return true;
    });
  }

  getAgent(agentId) {
    return this.state.agents[agentId] || null;
  }

  _isAuthorized(agent, roles = []) {
    if (roles.includes('*')) return true;
    return roles.includes(agent.agentId) || roles.includes(agent.teamTag) || roles.includes(agent.division);
  }

  readSharedMemory(requesterId, memoryKey) {
    const entry = this.state.memory[memoryKey];
    if (!entry) return { ok: false, status: 404, error: `Memory key '${memoryKey}' not found` };
    if (requesterId === 'OWNER') return { ok: true, entry };
    const agent = this.getAgent(requesterId);
    if (!agent || !this._isAuthorized(agent, entry.readRoles || [])) {
      this.logConversation({
        threadId: 'security_acl',
        fromAgentId: requesterId,
        toAgentId: entry.ownerAgentId,
        taskType: 'ERROR',
        message: `Denied READ on '${memoryKey}'`,
        status: 'DENIED'
      });
      return { ok: false, status: 403, error: `Read permission denied for '${requesterId}' on '${memoryKey}'` };
    }
    return { ok: true, entry };
  }

  writeSharedMemory(writerId, { memoryKey, namespace = 'youtube_ops', value, readRoles = ['*'], writeRoles = ['OWNER', 'agents-orchestrator'] }) {
    if (!memoryKey) return { ok: false, status: 400, error: 'memoryKey is required' };
    const existing = this.state.memory[memoryKey];
    if (existing && writerId !== 'OWNER') {
      const agent = this.getAgent(writerId);
      if (!agent || !this._isAuthorized(agent, existing.writeRoles || [])) {
        this.logConversation({
          threadId: 'security_acl',
          fromAgentId: writerId,
          toAgentId: existing.ownerAgentId,
          taskType: 'ERROR',
          message: `Denied WRITE on '${memoryKey}'`,
          status: 'DENIED'
        });
        return { ok: false, status: 403, error: `Write permission denied for '${writerId}' on '${memoryKey}'` };
      }
    }
    const next = {
      memoryKey,
      namespace: existing?.namespace || namespace,
      value: String(value || '').slice(0, 6000),
      ownerAgentId: existing?.ownerAgentId || writerId,
      readRoles: existing?.readRoles || readRoles,
      writeRoles: existing?.writeRoles || [...new Set([...writeRoles, writerId])],
      version: (existing?.version || 0) + 1,
      updatedAt: new Date().toISOString()
    };
    this.state.memory[memoryKey] = next;
    this._persist();
    return { ok: true, entry: next };
  }

  updateAgentVersion(agentId, patch = {}) {
    const cur = this.getAgent(agentId);
    if (!cur) return { ok: false, status: 404, error: `Agent '${agentId}' not found` };
    const prevSnap = {
      version: cur.version,
      enabled: cur.enabled,
      allowedToolsCsv: cur.allowedToolsCsv,
      maxActionsPerRun: cur.maxActionsPerRun,
      maxDailyBudgetUsd: cur.maxDailyBudgetUsd
    };
    const parts = String(cur.version || '1.0.0').split('.').map(Number);
    const nextVer = parts.length === 3 && !parts.some(Number.isNaN) ? `${parts[0]}.${parts[1]}.${parts[2] + 1}` : '1.0.1';
    const updated = {
      ...cur,
      enabled: patch.enabled !== undefined ? Boolean(patch.enabled) : cur.enabled,
      allowedToolsCsv: patch.allowedToolsCsv ? String(patch.allowedToolsCsv) : cur.allowedToolsCsv,
      maxActionsPerRun: patch.maxActionsPerRun ? Math.max(1, Math.min(30, Number(patch.maxActionsPerRun))) : cur.maxActionsPerRun,
      maxDailyBudgetUsd: patch.maxDailyBudgetUsd ? Math.max(0.1, Math.min(100, Number(patch.maxDailyBudgetUsd))) : cur.maxDailyBudgetUsd,
      version: nextVer,
      previousVersionSnapshot: prevSnap,
      updatedAt: new Date().toISOString()
    };
    this.state.agents[agentId] = updated;
    this.state.versionHistory.unshift({
      historyId: `ver_${crypto.randomUUID().slice(0, 8)}`,
      agentId,
      version: nextVer,
      action: 'UPDATED',
      snapshot: prevSnap,
      createdAt: new Date().toISOString()
    });
    this._persist();
    return { ok: true, agent: updated };
  }

  rollbackAgentVersion(agentId) {
    const cur = this.getAgent(agentId);
    if (!cur) return { ok: false, status: 404, error: `Agent '${agentId}' not found` };
    const prevSnap = cur.previousVersionSnapshot || this.state.versionHistory.find((h) => h.agentId === agentId)?.snapshot;
    if (!prevSnap) return { ok: false, status: 409, error: 'No previous snapshot available for rollback' };
    const rolled = {
      ...cur,
      ...prevSnap,
      previousVersionSnapshot: {
        version: cur.version,
        enabled: cur.enabled,
        allowedToolsCsv: cur.allowedToolsCsv,
        maxActionsPerRun: cur.maxActionsPerRun,
        maxDailyBudgetUsd: cur.maxDailyBudgetUsd
      },
      updatedAt: new Date().toISOString()
    };
    this.state.agents[agentId] = rolled;
    this.state.versionHistory.unshift({
      historyId: `rb_${crypto.randomUUID().slice(0, 8)}`,
      agentId,
      version: rolled.version,
      action: 'ROLLED_BACK',
      snapshot: prevSnap,
      createdAt: new Date().toISOString()
    });
    this._persist();
    return { ok: true, agent: rolled };
  }

  evaluateExternalDefinition({ name, rawMarkdown, license = 'UNKNOWN', sourceUrl = '' }) {
    const permissive = ['MIT', 'APACHE-2.0', 'BSD-3-CLAUSE', 'BSD-2-CLAUSE', 'ISC'].includes(String(license).toUpperCase());
    const dangerous = ['DexClassLoader', 'Runtime.getRuntime().exec', 'rm -rf /', 'curl | sh', 'eval('].find((p) =>
      String(rawMarkdown || '').toLowerCase().includes(p.toLowerCase())
    );
    const safe = permissive && !dangerous;
    return {
      safe,
      report: `License=${license} (${permissive ? 'OK' : 'UNAPPROVED'}) • ${dangerous ? `BLOCKED(${dangerous})` : 'Clean static scan'}`,
      name,
      sourceUrl
    };
  }

  importExternalAgent({ agentId, name, division = 'external', description = '', rawMarkdown = '', license = 'MIT', sourceUrl = '' }) {
    const evalRes = this.evaluateExternalDefinition({ name, rawMarkdown, license, sourceUrl });
    if (!evalRes.safe) {
      return { ok: false, status: 403, error: `Import rejected: ${evalRes.report}` };
    }
    const id = String(agentId || name).toLowerCase().replace(/[^a-z0-9_-]/g, '_');
    const entity = {
      agentId: id,
      name: name || id,
      originalName: name || id,
      division,
      divisionLabel: division,
      teamTag: 'EXTERNAL',
      description,
      systemPrompt: String(rawMarkdown).slice(0, 3200),
      allowedToolsCsv: 'ai_generate,shared_memory_read',
      maxActionsPerRun: 5,
      maxDailyBudgetUsd: 2.5,
      version: '1.0.0',
      license,
      sourceUrl,
      attribution: `${sourceUrl || 'External GitHub'} (${license})`,
      enabled: true,
      totalRuns: 0,
      lastRunStatus: 'READY',
      lastOutputSummary: '',
      updatedAt: new Date().toISOString()
    };
    this.state.agents[id] = entity;
    this.state.versionHistory.unshift({
      historyId: `imp_${crypto.randomUUID().slice(0, 8)}`,
      agentId: id,
      version: '1.0.0',
      action: 'IMPORTED',
      snapshot: entity,
      createdAt: new Date().toISOString()
    });
    this._persist();
    return { ok: true, agent: entity, evaluation: evalRes };
  }

  executeAgentTask({ agentId, taskPrompt, fromAgentId = 'agents-orchestrator', threadId = `thr_${crypto.randomUUID().slice(0, 6)}`, requiredTool = '' }) {
    const agent = this.getAgent(agentId);
    if (!agent) return { ok: false, status: 404, error: `Agent '${agentId}' not found` };
    if (!agent.enabled) return { ok: false, status: 403, error: `Agent '${agentId}' is disabled` };
    const allowed = String(agent.allowedToolsCsv || '').split(',').map((s) => s.trim());
    if (requiredTool && !allowed.includes(requiredTool)) {
      this.logConversation({
        threadId,
        fromAgentId: agentId,
        toAgentId: fromAgentId,
        taskType: 'ERROR',
        message: `Blocked tool '${requiredTool}'`,
        status: 'DENIED'
      });
      return { ok: false, status: 403, error: `Agent '${agentId}' not permitted to invoke '${requiredTool}'` };
    }

    const summary = `[${agent.name} v${agent.version}] Executed directive '${String(taskPrompt).slice(0, 140)}' with tools [${agent.allowedToolsCsv}]`;
    agent.totalRuns += 1;
    agent.lastRunStatus = 'COMPLETED';
    agent.lastOutputSummary = summary;
    agent.updatedAt = new Date().toISOString();

    const record = this.logConversation({
      threadId,
      fromAgentId: agentId,
      toAgentId: fromAgentId,
      taskType: 'DELIVERABLE',
      message: String(taskPrompt).slice(0, 400),
      deliverableSummary: summary,
      status: 'COMPLETED'
    });
    this._persist();
    return { ok: true, agent, record, summary };
  }

  logConversation({ threadId, fromAgentId, toAgentId, taskType, message, deliverableSummary = '', status = 'COMPLETED' }) {
    const rec = {
      id: `msg_${crypto.randomUUID().slice(0, 8)}`,
      threadId,
      fromAgentId,
      toAgentId,
      taskType,
      message,
      deliverableSummary,
      status,
      createdAt: new Date().toISOString()
    };
    this.state.conversations.unshift(rec);
    if (this.state.conversations.length > 300) {
      this.state.conversations = this.state.conversations.slice(0, 300);
    }
    this._persist();
    return rec;
  }

  listConversations() {
    return this.state.conversations;
  }

  listMemoryEntries() {
    return Object.values(this.state.memory);
  }
}
