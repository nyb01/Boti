export const AGENT_STATES = Object.freeze({
  CREATED: 'CREATED',
  CONFIGURED: 'CONFIGURED',
  VALIDATING: 'VALIDATING',
  READY: 'READY',
  STARTING: 'STARTING',
  RUNNING: 'RUNNING',
  IDLE: 'IDLE',
  PAUSED: 'PAUSED',
  STOPPING: 'STOPPING',
  STOPPED: 'STOPPED',
  FAILED: 'FAILED',
  RECOVERING: 'RECOVERING',
  TERMINATED: 'TERMINATED'
});

export const AGENT_TRANSITIONS = Object.freeze({
  CREATED: ['CONFIGURED', 'TERMINATED'],
  CONFIGURED: ['VALIDATING', 'PAUSED', 'TERMINATED'],
  VALIDATING: ['READY', 'FAILED', 'CONFIGURED', 'TERMINATED'],
  READY: ['STARTING', 'CONFIGURED', 'PAUSED', 'TERMINATED'],
  STARTING: ['RUNNING', 'FAILED', 'STOPPING'],
  RUNNING: ['IDLE', 'PAUSED', 'STOPPING', 'FAILED'],
  IDLE: ['RUNNING', 'PAUSED', 'STOPPING', 'TERMINATED'],
  PAUSED: ['READY', 'STARTING', 'STOPPING', 'CONFIGURED', 'TERMINATED'],
  STOPPING: ['STOPPED', 'FAILED'],
  STOPPED: ['READY', 'STARTING', 'CONFIGURED', 'TERMINATED'],
  FAILED: ['RECOVERING', 'STOPPED', 'CONFIGURED', 'TERMINATED'],
  RECOVERING: ['READY', 'RUNNING', 'FAILED', 'STOPPED'],
  TERMINATED: []
});

export function canTransitionAgent(fromState, toState) {
  if (fromState === toState) return true;
  const allowed = AGENT_TRANSITIONS[fromState];
  return Array.isArray(allowed) && allowed.includes(toState);
}

/**
 * Only trusted backend/worker identities may transition into worker-confirmed execution states.
 */
export const WORKER_ONLY_STATES = Object.freeze(['STARTING', 'RUNNING', 'IDLE', 'RECOVERING']);

export class LifecycleError extends Error {
  constructor(message, code = 'INVALID_LIFECYCLE_TRANSITION', statusCode = 409) {
    super(message);
    this.name = 'LifecycleError';
    this.code = code;
    this.statusCode = statusCode;
  }
}

export function assertValidAgentTransition(fromState, toState, { isTrustedWorker = false } = {}) {
  if (!Object.hasOwn(AGENT_TRANSITIONS, toState)) {
    throw new LifecycleError(`Unknown target lifecycle state: ${toState}`, 'UNKNOWN_STATE', 400);
  }
  if (WORKER_ONLY_STATES.includes(toState) && !isTrustedWorker) {
    throw new LifecycleError(
      `Only a trusted backend worker can confirm transition to ${toState}`,
      'WORKER_AUTHORITY_REQUIRED',
      403
    );
  }
  if (!canTransitionAgent(fromState, toState)) {
    throw new LifecycleError(`Invalid agent lifecycle transition: ${fromState} -> ${toState}`);
  }
}

export const TASK_STATES = Object.freeze({
  QUEUED: 'QUEUED',
  CLAIMED: 'CLAIMED',
  RUNNING: 'RUNNING',
  RETRY_WAIT: 'RETRY_WAIT',
  SUCCEEDED: 'SUCCEEDED',
  FAILED: 'FAILED',
  CANCELLED: 'CANCELLED',
  DEAD_LETTER: 'DEAD_LETTER'
});

export const TASK_TRANSITIONS = Object.freeze({
  QUEUED: ['CLAIMED', 'CANCELLED'],
  CLAIMED: ['RUNNING', 'RETRY_WAIT', 'QUEUED', 'CANCELLED'],
  RUNNING: ['SUCCEEDED', 'RETRY_WAIT', 'FAILED', 'CANCELLED'],
  RETRY_WAIT: ['QUEUED', 'DEAD_LETTER', 'CANCELLED'],
  SUCCEEDED: [],
  FAILED: ['DEAD_LETTER'],
  CANCELLED: [],
  DEAD_LETTER: []
});

export function canTransitionTask(fromState, toState) {
  const allowed = TASK_TRANSITIONS[fromState];
  return Array.isArray(allowed) && allowed.includes(toState);
}

export function assertValidTaskTransition(fromState, toState) {
  if (!canTransitionTask(fromState, toState)) {
    throw new LifecycleError(`Invalid task transition: ${fromState} -> ${toState}`, 'INVALID_TASK_TRANSITION', 409);
  }
}
