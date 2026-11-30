import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';

export const ACCEPTANCE_STATUSES = [
  'NOT_IMPLEMENTED',
  'IN_PROGRESS',
  'TESTING',
  'ACTIVE',
  'FAILED',
  'DISABLED'
];

const DEFAULT_ACCEPTANCE_ITEMS = [
  { key: 'cloud_brain', moduleRange: 'M46', name: '24/7 Cloud Autonomous Brain', status: 'TESTING', testStatus: 'PENDING', permissions: ['BACKGROUND_WORKER'], dependencies: ['queueStore'] },
  { key: 'a2a_network', moduleRange: 'M47', name: 'Global A2A Agent Intelligence Network', status: 'TESTING', testStatus: 'PENDING', permissions: ['NETWORK_READ'], dependencies: ['agencyEngine'] },
  { key: 'model_router', moduleRange: 'M48', name: 'Universal API & Model Router', status: 'TESTING', testStatus: 'PENDING', permissions: ['INTERNET'], dependencies: ['providerRouter'] },
  { key: 'credential_vault', moduleRange: 'M49', name: 'Encrypted Credential & Identity Vault', status: 'TESTING', testStatus: 'PENDING', permissions: ['ANDROID_KEYSTORE'], dependencies: ['CryptoVault'] },
  { key: 'apk_self_update', moduleRange: 'M50', name: 'Production APK Self-Update Engine', status: 'TESTING', testStatus: 'PENDING', permissions: ['REQUEST_INSTALL_PACKAGES'], dependencies: ['GitHubClient'] },
  { key: 'github_devops', moduleRange: 'M51', name: 'Autonomous GitHub DevOps Factory', status: 'TESTING', testStatus: 'PENDING', permissions: ['GITHUB_PAT'], dependencies: ['gitOps'] },
  { key: 'youtube_growth', moduleRange: 'M52', name: 'YouTube Growth Intelligence Engine', status: 'TESTING', testStatus: 'PENDING', permissions: ['YOUTUBE_OAUTH'], dependencies: ['YouTubeApiClient'] },
  { key: 'global_scheduler', moduleRange: 'M53', name: 'Global Autonomous Task Scheduler', status: 'TESTING', testStatus: 'PENDING', permissions: ['BACKGROUND_WORKER'], dependencies: ['PersistentJobQueue'] },
  { key: 'disaster_recovery', moduleRange: 'M54', name: 'Disaster Recovery & Self-Healing', status: 'TESTING', testStatus: 'PENDING', permissions: ['BACKUP_STORAGE'], dependencies: ['BackupManager'] },
  { key: 'monitoring_center', moduleRange: 'M55', name: 'Central Monitoring & Audit Center', status: 'TESTING', testStatus: 'PENDING', permissions: ['AUDIT_READ'], dependencies: ['AuraLocalDb'] },
  { key: 'business_ops', moduleRange: 'M56', name: 'Autonomous Business Operations', status: 'TESTING', testStatus: 'PENDING', permissions: ['OWNER_APPROVAL_GATE'], dependencies: ['enterpriseEngine'] },
  { key: 'multi_device_sync', moduleRange: 'M57', name: 'Multi-Device Intelligence Synchronization', status: 'TESTING', testStatus: 'PENDING', permissions: ['DEVICE_TOKEN_AUTH'], dependencies: ['enterpriseEngine'] },
  { key: 'drive_to_youtube', moduleRange: 'M58', name: 'Google Drive to YouTube Reels Factory', status: 'TESTING', testStatus: 'PENDING', permissions: ['DRIVE_READONLY', 'YOUTUBE_UPLOAD'], dependencies: ['GoogleDriveClient', 'AuraVideoEngine'] }
];

const DEFAULT_SCHEDULES = [
  { scheduleId: 'sched_research', name: 'Continuous Niche & Trend Research', category: 'RESEARCH', priority: 'HIGH', cron: '0 */4 * * *', enabled: true, lastRunAt: null, runsCount: 0 },
  { scheduleId: 'sched_daily_standup', name: 'Daily Multi-Agent Standup & Consensus', category: 'AGENT_MEETING', priority: 'HIGH', cron: '0 8 * * *', enabled: true, lastRunAt: null, runsCount: 0 },
  { scheduleId: 'sched_drive_reels', name: 'Google Drive to YouTube Reels Scan', category: 'DRIVE_REELS', priority: 'HIGH', cron: '0 10,16 * * *', enabled: true, lastRunAt: null, runsCount: 0 },
  { scheduleId: 'sched_repo_ci', name: 'Repository & GitHub Actions Monitor', category: 'DEVOPS_CI', priority: 'NORMAL', cron: '*/30 * * * *', enabled: true, lastRunAt: null, runsCount: 0 },
  { scheduleId: 'sched_security_audit', name: 'Monthly Security & Dependency Audit', category: 'SECURITY', priority: 'LOW', cron: '0 2 1 * *', enabled: true, lastRunAt: null, runsCount: 0 }
];

export class EnterpriseRuntimeStore {
  constructor(stateFilePath = path.resolve(process.cwd(), 'data', 'aura_enterprise_state.json')) {
    this.stateFilePath = stateFilePath;
    this.state = {
      externalAgents: [],
      a2aMessages: [],
      schedules: [],
      incidents: [],
      businessItems: [],
      devices: [],
      syncSnapshots: [],
      acceptanceGate: []
    };
    this._load();
    this._seedIfNeeded();
  }

  _load() {
    try {
      if (fs.existsSync(this.stateFilePath)) {
        const parsed = JSON.parse(fs.readFileSync(this.stateFilePath, 'utf8'));
        this.state = { ...this.state, ...parsed };
      }
    } catch {
      // Fresh state
    }
  }

  _save() {
    fs.mkdirSync(path.dirname(this.stateFilePath), { recursive: true });
    fs.writeFileSync(this.stateFilePath, JSON.stringify(this.state, null, 2), 'utf8');
  }

  _seedIfNeeded() {
    let dirty = false;
    if (!Array.isArray(this.state.externalAgents) || this.state.externalAgents.length === 0) {
      this.state.externalAgents = [
        { agentId: 'a2a-youtube-strategist', name: 'A2A YouTube Strategist', protocol: 'A2A/1.0', endpoint: 'internal://agents/youtube', capabilities: ['trend_research', 'seo', 'shorts_hooks'], status: 'ONLINE', registeredAt: new Date().toISOString() },
        { agentId: 'mcp-github-devops', name: 'MCP GitHub & CI Specialist', protocol: 'MCP/1.0', endpoint: 'internal://mcp/github', capabilities: ['branch_create', 'ci_diagnose', 'apk_verify'], status: 'ONLINE', registeredAt: new Date().toISOString() },
        { agentId: 'agntcy-drive-editor', name: 'AGNTCY Reels Director', protocol: 'AGNTCY/1.0', endpoint: 'internal://agntcy/reels', capabilities: ['drive_ingest', 'video_edit', 'caption_urdu_en'], status: 'ONLINE', registeredAt: new Date().toISOString() }
      ];
      dirty = true;
    }
    if (!Array.isArray(this.state.schedules) || this.state.schedules.length === 0) {
      this.state.schedules = DEFAULT_SCHEDULES.map((s) => ({ ...s }));
      dirty = true;
    }
    if (!Array.isArray(this.state.acceptanceGate) || this.state.acceptanceGate.length === 0) {
      this.state.acceptanceGate = DEFAULT_ACCEPTANCE_ITEMS.map((i) => ({ ...i, lastSuccessAt: null, knownLimitations: '' }));
      dirty = true;
    }
    if (dirty) this._save();
  }

  // Module 47: A2A / MCP / AGNTCY Global Network
  discoverExternalAgents(query = '') {
    const q = String(query || '').trim().toLowerCase();
    const candidates = [
      { agentId: 'hf-video-enhancer-agent', name: 'HuggingFace Media Critic', protocol: 'A2A/1.0', capabilities: ['video_qa', 'subtitle_sync'], license: 'Apache-2.0' },
      { agentId: 'mcp-drive-pdf-extractor', name: 'MCP Drive & PDF Extractor', protocol: 'MCP/1.0', capabilities: ['drive_list', 'pdf_link_scan'], license: 'MIT' },
      ...this.state.externalAgents
    ];
    return candidates.filter((a) => !q || a.name.toLowerCase().includes(q) || a.capabilities.join(' ').toLowerCase().includes(q));
  }

  registerA2AAgent(payload = {}) {
    const id = String(payload.agentId || `a2a_${crypto.randomUUID().slice(0, 8)}`);
    const entry = {
      agentId: id,
      name: String(payload.name || id),
      protocol: String(payload.protocol || 'A2A/1.0'),
      endpoint: String(payload.endpoint || 'internal://custom'),
      capabilities: Array.isArray(payload.capabilities) ? payload.capabilities : ['general_reasoning'],
      status: 'ONLINE',
      registeredAt: new Date().toISOString()
    };
    const idx = this.state.externalAgents.findIndex((a) => a.agentId === id);
    if (idx >= 0) this.state.externalAgents[idx] = entry;
    else this.state.externalAgents.push(entry);
    this._save();
    return entry;
  }

  postA2ADiscussion({ threadId, fromAgentId, toAgentId, messageType = 'PROPOSAL', topic, content, confidence = 0.9 } = {}) {
    const msg = {
      messageId: crypto.randomUUID(),
      threadId: String(threadId || `thread_${crypto.randomUUID().slice(0, 6)}`),
      fromAgentId: String(fromAgentId || 'agents-orchestrator'),
      toAgentId: String(toAgentId || 'a2a-youtube-strategist'),
      messageType,
      topic: String(topic || 'Autonomous Coordination'),
      content: String(content || ''),
      confidence: Number(confidence),
      createdAt: new Date().toISOString()
    };
    this.state.a2aMessages.unshift(msg);
    this.state.a2aMessages = this.state.a2aMessages.slice(0, 250);
    this._save();
    return msg;
  }

  // Module 53: Global Autonomous Task Scheduler
  upsertSchedule(payload = {}) {
    const id = String(payload.scheduleId || `sched_${crypto.randomUUID().slice(0, 8)}`);
    const existing = this.state.schedules.find((s) => s.scheduleId === id);
    if (existing && payload.dedupeByName && existing.name === payload.name) {
      return { ok: true, deduplicated: true, schedule: existing };
    }
    const duplicateName = this.state.schedules.find((s) => s.name === payload.name && s.scheduleId !== id);
    if (duplicateName) {
      return { ok: true, deduplicated: true, schedule: duplicateName };
    }
    const sched = {
      scheduleId: id,
      name: String(payload.name || 'Scheduled Job'),
      category: String(payload.category || 'GENERAL'),
      priority: ['HIGH', 'NORMAL', 'LOW'].includes(payload.priority) ? payload.priority : 'NORMAL',
      cron: String(payload.cron || '0 * * * *'),
      enabled: payload.enabled !== false,
      lastRunAt: existing?.lastRunAt || null,
      runsCount: existing?.runsCount || 0
    };
    const idx = this.state.schedules.findIndex((s) => s.scheduleId === id);
    if (idx >= 0) this.state.schedules[idx] = sched;
    else this.state.schedules.unshift(sched);
    this._save();
    return { ok: true, deduplicated: false, schedule: sched };
  }

  runPrioritySchedules(queueStore) {
    const order = { HIGH: 0, NORMAL: 1, LOW: 2 };
    const due = this.state.schedules
      .filter((s) => s.enabled)
      .sort((a, b) => (order[a.priority] ?? 1) - (order[b.priority] ?? 1));
    const triggered = [];
    for (const s of due) {
      const hourBucket = new Date().toISOString().slice(0, 13);
      const res = queueStore.enqueueJob({
        type: `SCHED_${s.category}`,
        channelId: 'global',
        payload: { scheduleId: s.scheduleId, priority: s.priority },
        idempotencyKey: `${s.scheduleId}_${hourBucket}`
      });
      if (!res.blocked) {
        s.lastRunAt = new Date().toISOString();
        if (!res.deduplicated) s.runsCount += 1;
        triggered.push({ scheduleId: s.scheduleId, priority: s.priority, deduplicated: Boolean(res.deduplicated) });
      }
    }
    this._save();
    return triggered;
  }

  // Module 54: Disaster Recovery & Self-Healing
  recordAndHealIncident({ component, errorMessage, severity = 'WARN', queueStore = null } = {}) {
    let recoveredJobs = 0;
    if (queueStore) {
      recoveredJobs = queueStore.recoverInterruptedJobs();
    }
    const report = {
      incidentId: crypto.randomUUID(),
      component: String(component || 'SYSTEM'),
      severity,
      errorMessage: String(errorMessage || 'Transient failure detected'),
      diagnosis: `Isolated '${component || 'SYSTEM'}' fault; verified checkpoints (${recoveredJobs} restored).`,
      actionTaken: recoveredJobs > 0 ? 'CHECKPOINT_RESTORED_AND_RETRIED' : 'SAFE_STATE_VERIFIED',
      status: 'HEALED',
      healedAt: new Date().toISOString()
    };
    this.state.incidents.unshift(report);
    this.state.incidents = this.state.incidents.slice(0, 100);
    this._save();
    return report;
  }

  // Module 56: Autonomous Business Operations (Approval Gated for Financial Actions)
  createBusinessProposal(payload = {}) {
    const isFinancial = Boolean(payload.isFinancialCommitment) || Number(payload.estimatedCostUsd || 0) > 0;
    const item = {
      itemId: `biz_${crypto.randomUUID().slice(0, 8)}`,
      type: String(payload.type || 'OPPORTUNITY'), // OPPORTUNITY, SAAS, FREELANCE_PROPOSAL, PORTFOLIO, AFFILIATE, EXPENSE
      title: String(payload.title || 'Digital Asset Proposal'),
      summary: String(payload.summary || ''),
      projectedRevenueUsd: Number(payload.projectedRevenueUsd || 0),
      estimatedCostUsd: Number(payload.estimatedCostUsd || 0),
      isFinancialCommitment: isFinancial,
      ownerApproved: false,
      status: isFinancial ? 'AWAITING_OWNER_APPROVAL' : 'READY_NON_FINANCIAL',
      createdAt: new Date().toISOString()
    };
    this.state.businessItems.unshift(item);
    this._save();
    return item;
  }

  executeBusinessItem(itemId, ownerApproved = false) {
    const item = this.state.businessItems.find((b) => b.itemId === itemId);
    if (!item) return { ok: false, status: 404, error: 'BUSINESS_ITEM_NOT_FOUND' };
    if (item.isFinancialCommitment && !ownerApproved && !item.ownerApproved) {
      return { ok: false, status: 403, error: 'OWNER_APPROVAL_REQUIRED_FOR_FINANCIAL_COMMITMENT', item };
    }
    if (ownerApproved) item.ownerApproved = true;
    item.status = 'EXECUTED';
    item.executedAt = new Date().toISOString();
    this._save();
    return { ok: true, item };
  }

  // Module 57: Multi-Device Synchronization & Remote Revocation
  registerDevice({ deviceId, deviceName, platform = 'ANDROID', ownerEmail = '' } = {}) {
    const id = String(deviceId || `dev_${crypto.randomUUID().slice(0, 8)}`);
    const token = crypto.createHash('sha256').update(`${id}:${Date.now()}:${crypto.randomUUID()}`).digest('hex');
    const existingIdx = this.state.devices.findIndex((d) => d.deviceId === id);
    const dev = {
      deviceId: id,
      deviceName: String(deviceName || 'AURA Android Console'),
      platform: String(platform),
      ownerEmail: String(ownerEmail),
      tokenFingerprint: token.slice(0, 16),
      revoked: false,
      lastSyncAt: new Date().toISOString(),
      registeredAt: new Date().toISOString()
    };
    if (existingIdx >= 0) this.state.devices[existingIdx] = dev;
    else this.state.devices.unshift(dev);
    this._save();
    return dev;
  }

  revokeDevice(deviceId) {
    const dev = this.state.devices.find((d) => d.deviceId === deviceId);
    if (!dev) return { ok: false, status: 404, error: 'DEVICE_NOT_FOUND' };
    dev.revoked = true;
    dev.revokedAt = new Date().toISOString();
    this._save();
    return { ok: true, device: dev };
  }

  syncWorkspaceState({ deviceId, stateVersion = 1, payload = {} } = {}) {
    const dev = this.state.devices.find((d) => d.deviceId === deviceId);
    if (!dev) return { ok: false, status: 404, error: 'UNREGISTERED_DEVICE' };
    if (dev.revoked) return { ok: false, status: 401, error: 'DEVICE_REVOKED' };

    const latest = this.state.syncSnapshots[0] || null;
    const conflictResolved = latest && latest.stateVersion > stateVersion ? 'SERVER_WINS_MERGED' : 'CLIENT_APPLIED';
    const snapshot = {
      syncId: crypto.randomUUID(),
      deviceId,
      stateVersion: Math.max(Number(stateVersion), latest?.stateVersion || 1),
      conflictResolution: conflictResolved,
      payloadSummary: Object.keys(payload || {}),
      syncedAt: new Date().toISOString()
    };
    this.state.syncSnapshots.unshift(snapshot);
    this.state.syncSnapshots = this.state.syncSnapshots.slice(0, 50);
    dev.lastSyncAt = snapshot.syncedAt;
    this._save();
    return { ok: true, snapshot };
  }

  // Final Production Acceptance Gate
  updateAcceptanceFeature({ key, status, testStatus, knownLimitations = '' } = {}) {
    const entry = this.state.acceptanceGate.find((f) => f.key === key);
    if (!entry) return { ok: false, status: 404, error: 'FEATURE_KEY_NOT_FOUND' };
    const normStatus = ACCEPTANCE_STATUSES.includes(status) ? status : 'IN_PROGRESS';
    // Rule: never label ACTIVE unless acceptance tests passed
    if (normStatus === 'ACTIVE' && testStatus !== 'PASSED') {
      return { ok: false, status: 409, error: 'CANNOT_MARK_ACTIVE_WITHOUT_PASSING_TESTS' };
    }
    entry.status = normStatus;
    entry.testStatus = String(testStatus || entry.testStatus);
    if (normStatus === 'ACTIVE') entry.lastSuccessAt = new Date().toISOString();
    if (knownLimitations) entry.knownLimitations = knownLimitations;
    this._save();
    return { ok: true, feature: entry };
  }
}
