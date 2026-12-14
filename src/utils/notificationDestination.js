/**
 * Resolves where clicking a notification should take the signed-in user, from the
 * saved notification (`type` and reference id) and the role; never from title/message
 * text. Legacy `ENDORSEMENT` rows open as proposals for OVCRIGE/OVCAF (pre-`PROPOSAL_ENDORSED`)
 * while Dean/Proponent still see the endorsement request. Null means no page is openable;
 * callers must show a message instead of routing to the Dashboard.
 */
import { NOTIFICATION_TYPES } from './notificationTypes.js'

export const ROLES = Object.freeze({
  PROPONENT: 'PROPONENT',
  RPS_ADMIN: 'RPS_ADMIN',
  RPS_STAFF: 'RPS_STAFF',
  DEAN: 'DEAN',
  OVCRIGE: 'OVCRIGE',
  OVCAF: 'OVCAF',
  REC: 'REC',
  OC: 'OC',
})

/** A usable positive database id, or null for anything else (missing, text, 0, -1). */
export function asNotificationId(value) {
  if (value === null || value === undefined || value === '') return null
  const id = Number(value)
  return Number.isInteger(id) && id > 0 ? id : null
}

/**
 * Resolves the openable proposal id. When `linkedProposalId` is present it wins,
 * including a deliberate null (so it never falls back to polymorphic `proposalId`,
 * which may be an endorsement-request id or dangling reference). Older backend
 * payloads omit the field, so `proposalId` remains the fallback.
 */
export function notificationProposalId(notification) {
  if (!notification || typeof notification !== 'object') return null
  const hasResolvedLink = Object.prototype.hasOwnProperty.call(notification, 'linkedProposalId')
  return asNotificationId(hasResolvedLink ? notification.linkedProposalId : notification.proposalId)
}

/** The proposal page each role owns. Null for a role with no proposal page (Dean). */
export function proposalDestinationForRole(proposalId, role) {
  const id = asNotificationId(proposalId)
  if (!id) return null

  switch (role) {
    case ROLES.PROPONENT:
      // The proponent's Detailed Proposal page, which reads the id from `?id=`.
      return { path: '/detailed-proposal', query: { id } }
    case ROLES.RPS_ADMIN:
    case ROLES.RPS_STAFF:
      return { name: 'ProposalDetails', params: { id } }
    case ROLES.REC:
      return { path: '/rec-prop', query: { id } }
    case ROLES.OVCRIGE:
      return { name: 'OvcReviewProposal', params: { id } }
    case ROLES.OVCAF:
      return { path: `/ovcaf/proposals/${id}` }
    case ROLES.OC:
      return { name: 'OCFinalApproval', params: { id } }
    default:
      return null
  }
}

/** The report page each role owns for a quarterly-report or completion notification. */
function reportDestinationForRole(proposalId, role) {
  const id = asNotificationId(proposalId)
  if (!id) return null

  if (role === ROLES.PROPONENT) {
    return { name: 'ProponentQuarterlyReports', params: { proposalId: id } }
  }
  if (role === ROLES.RPS_ADMIN || role === ROLES.RPS_STAFF) {
    return { name: 'RpsQuarterlyReports', query: { proposalId: id } }
  }
  if (role === ROLES.OVCRIGE) {
    return { name: 'OvcQuarterlyReports', query: { proposalId: id } }
  }
  return null
}

/** The Dean endorsement screens. */
function endorsementDestination(notification, role) {
  const requestId = asNotificationId(notification?.proposalId)

  if (role === ROLES.DEAN) {
    return requestId
      ? { name: 'DeanEndorsementReview', params: { id: requestId } }
      : { name: 'DeanEndorsementRequests' }
  }
  if (role === ROLES.PROPONENT) {
    // `proposalId` on an ENDORSEMENT row is the request id. If the backend resolved the
    // linked proposal, open the proposal page; otherwise fall back to the request screen.
    const linkedProposal = Object.prototype.hasOwnProperty.call(notification, 'linkedProposalId')
      ? asNotificationId(notification.linkedProposalId)
      : null
    if (linkedProposal) return proposalDestinationForRole(linkedProposal, role)
    return requestId
      ? { name: 'ProponentEndorsementDetails', params: { id: requestId } }
      : { name: 'ProponentEndorsements' }
  }
  // Historical proposal-forwarding rows addressed to OVCRIGE/OVCAF. Their `proposalId` is
  // polymorphic, so the backend's resolved proposal link is used instead.
  if (role === ROLES.OVCRIGE || role === ROLES.OVCAF) {
    return proposalDestinationForRole(notificationProposalId(notification), role)
  }
  return null
}

/** Destination for `role`, or null when this role may not open the record. */
export function resolveNotificationDestination(notification, role) {
  if (!notification || typeof notification !== 'object') return null
  const type = String(notification.type || '').toUpperCase()

  if (type === NOTIFICATION_TYPES.PROPOSAL_ANNOUNCEMENT) {
    const announcementId = asNotificationId(notification.proposalAnnouncementId)
    return role === ROLES.PROPONENT && announcementId
      ? { name: 'ProponentAnnouncementDetails', params: { id: announcementId } }
      : null
  }

  if (type === NOTIFICATION_TYPES.ENDORSEMENT) {
    return endorsementDestination(notification, role)
  }

  if (type === NOTIFICATION_TYPES.QUARTERLY_REPORT ||
      type === NOTIFICATION_TYPES.PROJECT_COMPLETION) {
    return reportDestinationForRole(notificationProposalId(notification), role)
  }

  if (type === NOTIFICATION_TYPES.DEAN_ASSIGNMENT) {
    // No per-assignment page; the profile shows the changed role and scope.
    return { path: '/manage-profile' }
  }

  if (type === NOTIFICATION_TYPES.SPECIAL_ORDER_DRAFT) {
    // Draft under OC's FOR_OC_APPROVAL is not an approval and no other office opens it;
    // return null so callers show a message instead of a 404 route.
    return null
  }

  // OVCRIGE rejections return to ORPS; they open the return screen, not proposal details.
  if (
    (role === ROLES.RPS_ADMIN || role === ROLES.RPS_STAFF) &&
    type === NOTIFICATION_TYPES.REJECTION
  ) {
    const proposalId = notificationProposalId(notification)
    if (proposalId) return { name: 'RpsForwardRevision', params: { id: proposalId } }
  }

  // Proposal-workflow and legacy/untyped rows with a proposal reference open the role's
  // proposal page (including REVISION rows whose return/remarks live on the proposal).
  const proposalDestination = proposalDestinationForRole(notificationProposalId(notification), role)
  if (proposalDestination) return proposalDestination

  // Older announcement rows without the announcement type still open for Proponent.
  if (role === ROLES.PROPONENT) {
    const announcementId = asNotificationId(notification.proposalAnnouncementId)
    if (announcementId) {
      return { name: 'ProponentAnnouncementDetails', params: { id: announcementId } }
    }
  }
  return null
}

/** Compatibility wrappers for callers of the previous two resolver modules. */
export function notificationDestination(notification, role) {
  return resolveNotificationDestination(notification, role)
}

export function proposalNotificationDestination(notification, role) {
  if (!notification) return null
  return proposalDestinationForRole(notificationProposalId(notification), role)
}
