/**
 * Count of items waiting for a Dean on their dashboard: pending endorsement requests
 * (GET /api/endorsements, already scoped to the Dean's college) plus unread
 * notifications from the shared store. ENDORSEMENT notifications are excluded because
 * each request also raises one (EndorsementRequestService), avoiding double counting.
 */

import { isUnreadNotification } from './notifications.js'
import { isEndorsementNotification } from './notificationTarget.js'

/** A safe non-negative whole number, so a failed request never invents a badge. */
function asCount(value) {
  const n = Number(value)
  return Number.isFinite(n) && n > 0 ? Math.trunc(n) : 0
}

/** True when a notification is unread and is not about an endorsement request. */
function isOtherUnreadNotification(notification) {
  return isUnreadNotification(notification) && !isEndorsementNotification(notification)
}

/** Pending endorsement requests plus other unread notifications; invalid input counts as zero. */
export function deanAttentionCount(pendingRequests, notifications) {
  const requests = asCount(pendingRequests)
  const unread = (Array.isArray(notifications) ? notifications : []).filter(
    isOtherUnreadNotification,
  ).length
  return requests + unread
}
