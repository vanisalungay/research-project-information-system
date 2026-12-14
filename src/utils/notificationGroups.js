/**
 * Splits the notification list for display: proposal review/processing updates go into
 * their own "Proposal Updates" group, everything else stays flat. Nothing is dropped
 * and order is preserved. The kind comes from the saved `type` field, not message text.
 */

/** The kind of a proposal review/processing update (the group's contents). */
export const PROPOSAL_KIND = 'proposal'

/** Roles for which ENDORSEMENT means a Dean endorsement request. */
const ENDORSEMENT_REQUEST_ROLES = ['DEAN', 'PROPONENT']

/** A type that is an administrative account event, not a proposal update. */
const ADMINISTRATIVE_TYPES = ['DEAN_ASSIGNMENT']

/**
 * The kind of a notification from its saved `type` field. `ENDORSEMENT` is
 * role-dependent for backward compatibility: rows written before `PROPOSAL_ENDORSED`
 * carry it even for proposals forwarded to OVCRIGE/OVCAF, so for roles other than
 * DEAN/PROPONENT it belongs with proposal updates. Without a role the historical
 * endorsement meaning is kept.
 */
export function notificationKind(notification, role = null) {
  const type = String(notification?.type || '').toUpperCase()
  if (type === 'ENDORSEMENT') {
    if (!role) return 'endorsement'
    return ENDORSEMENT_REQUEST_ROLES.includes(role) ? 'endorsement' : PROPOSAL_KIND
  }
  if (type === 'PROPOSAL_ANNOUNCEMENT') return 'call'
  if (ADMINISTRATIVE_TYPES.includes(type)) return 'other'
  if (type) return PROPOSAL_KIND
  return 'other'
}

/**
 * Splits a notification list into proposal updates and others, preserving order (newest
 * first). Invalid input yields two empty lists.
 */
export function groupNotifications(notifications, role = null) {
  const list = Array.isArray(notifications) ? notifications : []
  const proposalUpdates = []
  const others = []
  for (const notification of list) {
    if (notificationKind(notification, role) === PROPOSAL_KIND) {
      proposalUpdates.push(notification)
    } else {
      others.push(notification)
    }
  }
  return { proposalUpdates, others }
}
