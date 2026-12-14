/**
 * Revision-deadline helpers for the Proponent views. Mirrors the backend rule
 * (ProposalService on resubmission): revision is eligible while the RPS-set deadline has
 * NOT passed (a deadline later today is still eligible; one without a deadline never
 * expires). Read-only over saved values.
 */

/** Statuses that mean the proposal is with the proponent for revision. */
export const PENDING_REVISION_STATUSES = ['RPS_RETURNED', 'REC_REVISION', 'REVISION']

/** Milliseconds for a usable deadline value, or null when missing/unparsable. */
export function revisionDeadlineTime(deadline) {
  if (!deadline) return null
  const time = new Date(deadline).getTime()
  return Number.isNaN(time) ? null : time
}

/**
 * True only once the deadline is strictly in the past - matches the backend's
 * `LocalDateTime.now().isAfter(deadline)`.
 */
export function isRevisionDeadlinePassed(deadline, now = Date.now()) {
  const time = revisionDeadlineTime(deadline)
  return time !== null && time < now
}

/** Whole days remaining until the deadline (0 when passed, missing or unparsable). */
export function revisionDaysLeft(deadline, now = Date.now()) {
  const time = revisionDeadlineTime(deadline)
  if (time === null) return 0
  return Math.max(0, Math.floor((time - now) / (1000 * 60 * 60 * 24)))
}

/** "1 day left" / "2 days left" - singular only for exactly one remaining day. */
export function revisionDaysLeftLabel(days) {
  const value = Number.isFinite(days) ? days : 0
  return `${value} ${value === 1 ? 'day' : 'days'} left`
}

/**
 * A revision still counts as pending only while it is in a revision status AND its
 * deadline has not passed. The stored status is never modified by this check.
 */
export function isPendingRevision(proposal, now = Date.now()) {
  if (!proposal || !PENDING_REVISION_STATUSES.includes(proposal.status)) return false
  return !isRevisionDeadlinePassed(proposal.revisionDeadline, now)
}

/** Number of revisions the proponent can still revise, counted once each. */
export function countPendingRevisions(proposals, now = Date.now()) {
  return (proposals || []).filter((proposal) => isPendingRevision(proposal, now)).length
}

/**
 * Order for the proponent revision queue: actionable revisions first (nearest deadline
 * first), expired ones after (most recently expired first). Missing deadlines count as
 * not expired but sort after dated actionable ones; equal keys return 0 (stable sort).
 */
export function compareRevisionDeadlines(aDeadline, bDeadline, now = Date.now()) {
  const aExpired = isRevisionDeadlinePassed(aDeadline, now)
  const bExpired = isRevisionDeadlinePassed(bDeadline, now)
  if (aExpired !== bExpired) return aExpired ? 1 : -1

  const aTime = revisionDeadlineTime(aDeadline)
  const bTime = revisionDeadlineTime(bDeadline)
  if (aTime === null && bTime === null) return 0
  if (aTime === null) return 1
  if (bTime === null) return -1

  // Active: soonest deadline first. Expired: most recently expired first.
  return aExpired ? bTime - aTime : aTime - bTime
}
