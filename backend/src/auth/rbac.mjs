export const ROLES = Object.freeze({
  USER: 'USER',
  DEVELOPER: 'DEVELOPER',
  SUPPORT: 'SUPPORT',
  ADMIN: 'ADMIN',
  SUPER_ADMIN: 'SUPER_ADMIN',
  WORKER: 'WORKER'
});

export const PERMISSIONS = Object.freeze({
  MANAGE_OWN_AGENTS: 'MANAGE_OWN_AGENTS',
  ENQUEUE_OWN_TASKS: 'ENQUEUE_OWN_TASKS',
  READ_OWN_AUDIT: 'READ_OWN_AUDIT',
  VIEW_METRICS: 'VIEW_METRICS',
  WORKER_EXECUTE: 'WORKER_EXECUTE',
  ADMIN_ALL: 'ADMIN_ALL'
});

const ROLE_PERMISSIONS = Object.freeze({
  [ROLES.USER]: [PERMISSIONS.MANAGE_OWN_AGENTS, PERMISSIONS.ENQUEUE_OWN_TASKS, PERMISSIONS.READ_OWN_AUDIT],
  [ROLES.DEVELOPER]: [PERMISSIONS.MANAGE_OWN_AGENTS, PERMISSIONS.ENQUEUE_OWN_TASKS, PERMISSIONS.READ_OWN_AUDIT, PERMISSIONS.VIEW_METRICS],
  [ROLES.SUPPORT]: [PERMISSIONS.MANAGE_OWN_AGENTS, PERMISSIONS.READ_OWN_AUDIT, PERMISSIONS.VIEW_METRICS],
  [ROLES.WORKER]: [PERMISSIONS.WORKER_EXECUTE],
  [ROLES.ADMIN]: [PERMISSIONS.MANAGE_OWN_AGENTS, PERMISSIONS.ENQUEUE_OWN_TASKS, PERMISSIONS.READ_OWN_AUDIT, PERMISSIONS.VIEW_METRICS, PERMISSIONS.ADMIN_ALL],
  [ROLES.SUPER_ADMIN]: Object.values(PERMISSIONS)
});

export class AuthError extends Error {
  constructor(message, statusCode = 401, code = 'UNAUTHENTICATED') {
    super(message);
    this.name = 'AuthError';
    this.statusCode = statusCode;
    this.code = code;
  }
}

export function normalizeRole(claimRole) {
  if (typeof claimRole !== 'string') return ROLES.USER;
  const upper = claimRole.toUpperCase();
  return Object.hasOwn(ROLE_PERMISSIONS, upper) ? upper : ROLES.USER;
}

export function hasPermission(role, permission) {
  const perms = ROLE_PERMISSIONS[role] || [];
  return perms.includes(permission) || perms.includes(PERMISSIONS.ADMIN_ALL);
}

export function requirePermission(actor, permission) {
  if (!actor || !actor.uid) throw new AuthError('Authentication required', 401, 'UNAUTHENTICATED');
  if (!hasPermission(actor.role, permission)) {
    throw new AuthError(`Forbidden: missing ${permission}`, 403, 'FORBIDDEN');
  }
}

export function requireTenantOwnership(actor, tenantUid) {
  if (!actor || !actor.uid) throw new AuthError('Authentication required', 401, 'UNAUTHENTICATED');
  if (actor.uid !== tenantUid && !hasPermission(actor.role, PERMISSIONS.ADMIN_ALL)) {
    throw new AuthError('Forbidden: cross-tenant access denied', 403, 'CROSS_TENANT_DENIED');
  }
}
