/**
 * proposalDecisions.js
 * ---------------------------------------------------------------------------
 * Turns the real workflow records of a proposal into one newest-first list of
 * office decisions for the Detailed Proposal page.
 *
 * The only sources are:
 *   - `proposal_status_history` rows written by the office that acted. Each row
 *     already carries the acting role, the acting user's name, the remarks and the
 *     time of the change, so the office is never guessed from the status text.
 *   - the endorsement request record, which is the only place a Dean rejection is
 *     stored (rejecting an endorsement does not write a proposal status row).
 *
 * Rows with `source = BASELINE_SEED` were derived by a migration from an arbitrary
 * `updated_at`; they are not events and are dropped, exactly as the Monitoring
 * timeline drops them. Nothing here invents a decision: with no records the list is
 * empty.
 */
import { proposalStatusLabel } from './proposalStatus.js'

const SEED_SOURCE = 'BASELINE_SEED'

const OFFICE_LABELS = Object.freeze({
  PROPONENT: 'the Proponent',
  RPS_ADMIN: 'ORPS',
  RPS_STAFF: 'ORPS',
  ORPS: 'ORPS',
  DEAN: 'the Dean',
  OVCRIGE: 'OVCRIGE',
  OVC: 'OVCRIGE',
  REC: 'REC',
  OVCAF: 'OVCAF',
  OC: 'OC',
})

const REJECTION_STATUSES = new Set(['REJECTED', 'REC_REJECTED', 'ENDORSEMENT_REJECTED'])
const RETURN_STATUSES = new Set([
  'RETURNED_TO_RPS',
  'RPS_RETURNED',
  'RETURNED',
  'RETURNED_FOR_REVISION',
  'REVISION',
  'REC_REVISION',
  'PENDING_REVISION',
])
const APPROVAL_STATUSES = new Set([
  'APPROVED',
  'REC_APPROVED',
  'OVC_APPROVED',
  'ENDORSED',
  'RELEASED',
])

/** The office a stored role is displayed as. Unknown roles keep their stored value. */
export function officeLabelForRole(role) {
  const value = String(role ?? '')
    .trim()
    .toUpperCase()
  if (!value) return 'an unspecified office'
  return OFFICE_LABELS[value] || value
}

function normalizeStatus(status) {
  return String(status ?? '')
    .trim()
    .toUpperCase()
}

function toneForStatus(status) {
  const key = normalizeStatus(status)
  if (REJECTION_STATUSES.has(key)) return 'danger'
  if (RETURN_STATUSES.has(key)) return 'warn'
  if (APPROVAL_STATUSES.has(key)) return 'ok'
  return 'info'
}

function cleanText(value) {
  const text = String(value ?? '').trim()
  return text || null
}

function isRealRow(row) {
  if (!row || typeof row !== 'object') return false
  if (String(row.source ?? '').toUpperCase() === SEED_SOURCE) return false
  return Boolean(normalizeStatus(row.toStatus))
}

/** Epoch millis for sorting; a missing/invalid timestamp sorts behind real ones. */
function timeValue(value) {
  if (!value) return null
  const time = new Date(value).getTime()
  return Number.isNaN(time) ? null : time
}

function compareNewestFirst(left, right) {
  const leftTime = timeValue(left.at)
  const rightTime = timeValue(right.at)
  if (leftTime !== null && rightTime !== null && leftTime !== rightTime) {
    return rightTime - leftTime
  }
  if (leftTime === null && rightTime !== null) return 1
  if (leftTime !== null && rightTime === null) return -1
  const leftId = Number(left.id)
  const rightId = Number(right.id)
  if (Number.isFinite(leftId) && Number.isFinite(rightId) && leftId !== rightId) {
    return rightId - leftId
  }
  return 0
}

/**
 * The newest-first office decisions and remarks of a proposal.
 *
 * Each entry:
 * `{ key, id, office, role, action, fromLabel, status, tone, actor, at, remarks, kind }`
 * where `kind` is `'history'` for a status-history row and `'endorsement'` for the
 * Dean's stored rejection.
 */
export function buildProposalDecisions(history = [], { endorsement } = {}) {
  const rows = (Array.isArray(history) ? history : []).filter(isRealRow)

  const decisions = rows.map((row) => ({
    key: `history-${row.id ?? `${row.changedAt ?? ''}-${row.toStatus}`}`,
    id: row.id ?? null,
    office: officeLabelForRole(row.actorRole),
    role: normalizeStatus(row.actorRole) || null,
    action: proposalStatusLabel(row.toStatus),
    fromLabel: row.fromStatus ? proposalStatusLabel(row.fromStatus) : null,
    status: normalizeStatus(row.toStatus),
    tone: toneForStatus(row.toStatus),
    actor: cleanText(row.actorName),
    at: row.changedAt ?? null,
    remarks: cleanText(row.remarks),
    kind: 'history',
  }))

  // A rejected endorsement exists only on the endorsement record; the proposal's
  // status never changed, so no history row can carry it.
  if (normalizeStatus(endorsement?.status) === 'REJECTED') {
    decisions.push({
      key: `endorsement-${endorsement.id ?? 'rejected'}`,
      id: null,
      office: 'the Dean',
      role: 'DEAN',
      action: 'Endorsement Rejected',
      fromLabel: null,
      status: 'ENDORSEMENT_REJECTED',
      tone: 'danger',
      actor: cleanText(endorsement.decidedByName),
      at: endorsement.decidedAt ?? null,
      remarks: cleanText(endorsement.rejectionReason),
      kind: 'endorsement',
    })
  }

  return decisions.sort(compareNewestFirst)
}
