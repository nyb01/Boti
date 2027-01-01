import crypto from 'node:crypto';
import { GoogleGenAI } from '@google/genai';

const config = {
  baseUrl: (process.env.BOTI_BACKEND_URL || 'http://127.0.0.1:8080').replace(/\/$/, ''),
  workerId: process.env.BOTI_WORKER_ID || `worker_${crypto.randomUUID()}`,
  workerSecret: process.env.BOTI_WORKER_SHARED_SECRET || '',
  geminiApiKey: process.env.GEMINI_API_KEY || '',
  model: process.env.BOTI_GEMINI_MODEL || 'gemini-2.5-flash',
  pollMs: Math.max(250, Number(process.env.BOTI_WORKER_POLL_MS || 1500)),
  leaseMs: Math.max(5000, Number(process.env.BOTI_DEFAULT_LEASE_MS || 30000)),
  concurrency: Math.max(1, Math.min(16, Number(process.env.BOTI_WORKER_CONCURRENCY || 2)))
};

if (!config.workerSecret || !config.geminiApiKey) {
  throw new Error('BOTI_WORKER_SHARED_SECRET and GEMINI_API_KEY are required.');
}

const ai = new GoogleGenAI({ apiKey: config.geminiApiKey });
let stopping = false;
const active = new Map();

async function api(path, body = {}) {
  const response = await fetch(`${config.baseUrl}${path}`, {
    method: 'POST',
    headers: {
      'content-type': 'application/json',
      'x-worker-secret': config.workerSecret,
      'x-worker-id': config.workerId
    },
    body: JSON.stringify(body),
    signal: AbortSignal.timeout(15000)
  });
  const data = await response.json().catch(() => ({}));
  if (!response.ok) throw new Error(data.error || `Backend request failed: ${response.status}`);
  return data;
}

async function executeWithGemini(task, agent, signal) {
  const prompt = [
    'You are an autonomous Boti agent. Follow the agent instructions and task.',
    `Agent name: ${agent.name || 'Agent'}`,
    `Agent category: ${agent.category || 'ASSISTANT'}`,
    `System instructions: ${agent.systemPrompt || ''}`,
    `Behavioral rules: ${agent.behavioralRules || ''}`,
    `Allowed tools: ${(agent.allowedTools || []).join(', ')}`,
    'Do not claim to have performed external actions unless an actual authorized tool integration is available.',
    `Task: ${task.promptInput}`,
    'Return a useful final answer. Do not output secrets.'
  ].join('\n\n');
  const started = Date.now();
  const result = await ai.models.generateContent({
    model: agent.primaryModel || config.model,
    contents: prompt,
    config: { abortSignal: signal }
  });
  const output = typeof result.text === 'string' ? result.text.trim() : '';
  if (!output) throw new Error('Gemini returned an empty result.');
  return {
    planSummary: 'Executed by independent Boti worker.',
    resultOutput: output.slice(0, 8000),
    estimatedTokens: Number(result.usageMetadata?.totalTokenCount || 0),
    modelUsed: agent.primaryModel || config.model,
    measuredLatencyMs: Math.max(1, Date.now() - started)
  };
}

async function runTask(task, controller) {
  const leaseToken = task.leaseToken;
  const renewEvery = Math.max(1000, Math.floor(config.leaseMs / 3));
  const renewer = setInterval(() => {
    api(`/v1/workers/tasks/${encodeURIComponent(task.id)}/renew`, { leaseToken })
      .catch((error) => console.error(JSON.stringify({ event: 'lease_renew_failed', taskId: task.id, error: error.message })));
  }, renewEvery);
  const timeout = setTimeout(() => controller.abort(new Error('Task execution timeout')), Math.max(1000, task.timeoutMs || 30000));
  try {
    await api(`/v1/workers/tasks/${encodeURIComponent(task.id)}/running`, { leaseToken });
    const agentResponse = await api('/v1/workers/agent', { userId: task.userId, agentId: task.agentId });
    const result = await executeWithGemini(task, agentResponse.agent, controller.signal);
    await api(`/v1/workers/tasks/${encodeURIComponent(task.id)}/complete`, {
      leaseToken,
      ...result
    });
    console.info(JSON.stringify({ event: 'task_succeeded', taskId: task.id }));
  } catch (error) {
    await api(`/v1/workers/tasks/${encodeURIComponent(task.id)}/fail`, {
      leaseToken,
      errorMessage: String(error?.message || 'Worker execution failed').slice(0, 500),
      retryable: true
    }).catch((failure) => console.error(JSON.stringify({ event: 'task_failure_report_failed', taskId: task.id, error: failure.message })));
  } finally {
    clearInterval(renewer);
    clearTimeout(timeout);
    active.delete(task.id);
  }
}

async function main() {
  await api('/v1/workers/register', {
    capabilities: ['AGENT_EXECUTION', 'GEMINI'],
    maxConcurrency: config.concurrency
  });
  console.info(JSON.stringify({ event: 'worker_registered', workerId: config.workerId }));
  while (!stopping) {
    try {
      await api('/v1/workers/heartbeat', { activeTaskIds: [...active.keys()] });
      while (!stopping && active.size < config.concurrency) {
        const { task } = await api('/v1/workers/claim');
        if (!task) break;
        const controller = new AbortController();
        const execution = runTask(task, controller);
        active.set(task.id, { promise: execution, controller });
      }
    } catch (error) {
      console.error(JSON.stringify({ event: 'worker_loop_error', error: error.message }));
    }
    await new Promise((resolve) => setTimeout(resolve, config.pollMs));
  }
  for (const item of active.values()) item.controller.abort(new Error('Worker shutting down'));
  await Promise.allSettled([...active.values()].map((item) => item.promise));
}

function shutdown(signal) {
  console.info(JSON.stringify({ event: 'worker_shutdown', signal }));
  stopping = true;
}
process.on('SIGTERM', () => shutdown('SIGTERM'));
process.on('SIGINT', () => shutdown('SIGINT'));

main().catch((error) => {
  console.error(JSON.stringify({ event: 'worker_fatal', error: error.message }));
  process.exitCode = 1;
});
