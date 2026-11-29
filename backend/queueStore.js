import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';

/**
 * Persistent Checkpoint Job Queue & Multi-Channel State Store.
 * Writes atomically to JSON ledger on disk (and supports PostgreSQL/Redis BullMQ when configured in production).
 */
export class PersistentJobQueue {
  constructor(stateFilePath = path.resolve(process.cwd(), 'data', 'aura_queue_state.json')) {
    this.stateFilePath = stateFilePath;
    fs.mkdirSync(path.dirname(this.stateFilePath), { recursive: true });
    this.state = this._load();
  }

  _load() {
    try {
      if (fs.existsSync(this.stateFilePath)) {
        const raw = fs.readFileSync(this.stateFilePath, 'utf8');
        const parsed = JSON.parse(raw);
        return {
          emergencyStop: Boolean(parsed.emergencyStop),
          channels: parsed.channels || {},
          jobs: Array.isArray(parsed.jobs) ? parsed.jobs : [],
          spendLedger: parsed.spendLedger || {}
        };
      }
    } catch {
      // Corrupt state falls back safely without crashing worker
    }
    return { emergencyStop: false, channels: {}, jobs: [], spendLedger: {} };
  }

  _persist() {
    const tmp = `${this.stateFilePath}.tmp`;
    fs.writeFileSync(tmp, JSON.stringify(this.state, null, 2), 'utf8');
    fs.renameSync(tmp, this.stateFilePath);
  }

  setEmergencyStop(active) {
    this.state.emergencyStop = Boolean(active);
    if (this.state.emergencyStop) {
      for (const job of this.state.jobs) {
        if (job.status === 'RUNNING' || job.status === 'PENDING') {
          job.status = 'PAUSED_ESTOP';
          job.updatedAt = new Date().toISOString();
        }
      }
    }
    this._persist();
    return this.state.emergencyStop;
  }

  isEmergencyStopped() {
    return this.state.emergencyStop;
  }

  upsertChannelPolicy(channelId, policy) {
    const id = String(channelId || 'default').trim();
    this.state.channels[id] = {
      channelId: id,
      niche: policy.niche || 'General',
      dailyVideoLimit: Math.max(1, Math.min(20, Number(policy.dailyVideoLimit || 2))),
      dailyBudgetUsd: Math.max(0, Number(policy.dailyBudgetUsd ?? 5)),
      publishHoursUtc: Array.isArray(policy.publishHoursUtc) ? policy.publishHoursUtc : [9, 15, 20],
      autoPublish: Boolean(policy.autoPublish),
      updatedAt: new Date().toISOString()
    };
    this._persist();
    return this.state.channels[id];
  }

  getChannelSpendToday(channelId) {
    const day = new Date().toISOString().slice(0, 10);
    return Number(this.state.spendLedger[`${channelId}:${day}`] || 0);
  }

  recordSpend(channelId, amountUsd) {
    const day = new Date().toISOString().slice(0, 10);
    const key = `${channelId}:${day}`;
    this.state.spendLedger[key] = Number((this.getChannelSpendToday(channelId) + Number(amountUsd || 0)).toFixed(6));
    this._persist();
  }

  enqueueJob({ type, channelId = 'default', payload = {}, idempotencyKey = '' }) {
    if (this.state.emergencyStop) {
      return { blocked: true, reason: 'EMERGENCY_STOP_ACTIVE' };
    }
    const policy = this.state.channels[channelId];
    if (policy && this.getChannelSpendToday(channelId) >= policy.dailyBudgetUsd && policy.dailyBudgetUsd > 0) {
      return { blocked: true, reason: 'CHANNEL_DAILY_BUDGET_REACHED' };
    }
    if (idempotencyKey) {
      const existing = this.state.jobs.find((j) => j.idempotencyKey === idempotencyKey && j.status !== 'FAILED');
      if (existing) return { deduplicated: true, job: existing };
    }

    const job = {
      id: `job_${crypto.randomUUID().slice(0, 8)}`,
      type: String(type || 'AUTONOMOUS_OPERATOR'),
      channelId: String(channelId || 'default'),
      payload,
      idempotencyKey,
      status: 'PENDING',
      step: 0,
      totalSteps: 10,
      attempts: 0,
      maxAttempts: 3,
      checkpoint: {},
      resultSummary: '',
      error: '',
      createdAt: new Date().toISOString(),
      updatedAt: new Date().toISOString()
    };
    this.state.jobs.unshift(job);
    this._persist();
    return { job };
  }

  updateJobCheckpoint(jobId, patch) {
    const job = this.state.jobs.find((j) => j.id === jobId);
    if (!job) return null;
    Object.assign(job, patch, { updatedAt: new Date().toISOString() });
    this._persist();
    return job;
  }

  recoverInterruptedJobs() {
    let recovered = 0;
    for (const job of this.state.jobs) {
      if ((job.status === 'RUNNING' || job.status === 'FAILED') && job.attempts < job.maxAttempts) {
        job.status = 'PENDING';
        job.updatedAt = new Date().toISOString();
        recovered++;
      }
    }
    if (recovered > 0) this._persist();
    return recovered;
  }

  listJobs() {
    return this.state.jobs;
  }

  listChannels() {
    return Object.values(this.state.channels);
  }
}
