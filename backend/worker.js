import { PersistentJobQueue } from './queueStore.js';
import { AgencyRuntimeStore } from './agencyEngine.js';

const POLL_INTERVAL_MS = Number(process.env.WORKER_POLL_MS || 5000);
const queue = new PersistentJobQueue();
const agency = new AgencyRuntimeStore();

export async function processNextJob(jobQueue = queue, stepExecutor = null, agencyStore = agency) {
  if (jobQueue.isEmergencyStopped()) return null;
  const pending = jobQueue.listJobs().find((j) => j.status === 'PENDING');
  if (!pending) return null;

  jobQueue.updateJobCheckpoint(pending.id, {
    status: 'RUNNING',
    attempts: pending.attempts + 1,
    step: Math.max(1, pending.step)
  });

  try {
    let summary;
    if (stepExecutor) {
      summary = await stepExecutor(pending);
    } else if (pending.type === 'AGENCY_SPECIALIST' && pending.payload?.agentId) {
      const execRes = agencyStore.executeAgentTask({
        agentId: pending.payload.agentId,
        taskPrompt: pending.payload.directive || 'Scheduled 24/7 specialist job',
        fromAgentId: 'agents-orchestrator'
      });
      if (!execRes.ok) throw new Error(execRes.error || 'Agency execution failed');
      summary = execRes.summary;
    } else {
      summary = `Processed ${pending.type} for channel ${pending.channelId} at ${new Date().toISOString()}`;
    }
    return jobQueue.updateJobCheckpoint(pending.id, {
      status: 'COMPLETED',
      step: pending.totalSteps,
      resultSummary: summary,
      error: ''
    });
  } catch (err) {
    return jobQueue.updateJobCheckpoint(pending.id, {
      status: 'FAILED',
      error: err?.message || String(err)
    });
  }
}

if (import.meta.url === `file://${process.argv[1]}`) {
  const recovered = queue.recoverInterruptedJobs();
  console.log(`AURA 24/7 Worker started (recovered ${recovered} interrupted jobs).`);
  setInterval(() => {
    processNextJob(queue).catch((err) => console.error('Worker error:', err));
  }, POLL_INTERVAL_MS);
}
