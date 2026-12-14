/**
 * Canonical display-name config for every status category in RPIS. Stored values are
 * never changed: maps are keyed by normalized form (see `normalizeStatusKey`) and only
 * screen text comes from here. Maps are category-specific because the same token (e.g.
 * `APPROVED`, `ACTIVE`) means different things per module; decision values, event types
 * and notification categories are not record/proposal statuses. `statusLabel` in
 * statusLabel.js is only the generic Title Case fallback for unknown codes.
 */

/** Words kept lowercase inside a generated label, except when first. */
const MINOR_WORDS = new Set([
  'to',
  'for',
  'of',
  'and',
  'by',
  'in',
  'on',
  'with',
  'the',
  'a',
  'an',
  'from',
])

export const STATUS_ACRONYMS = Object.freeze([
  'RPS',
  'REC',
  'OVC',
  'OVCAF',
  'OC',
  'OVCRIGE',
  'ORPS',
  'GAD',
])

/**
 * Comparison key: trimmed, whitespace/hyphens collapsed to underscores, uppercased
 * (`FOR REVIEW` / `for-review` -> `FOR_REVIEW`). Returns '' for missing/unusable values.
 */
export function normalizeStatusKey(value) {
  if (value === null || value === undefined) return ''
  if (typeof value === 'object' || typeof value === 'function') return ''
  const text = String(value).trim()
  if (!text) return ''
  return text.replace(/[\s-]+/g, '_').replace(/_+/g, '_').toUpperCase()
}

/** Look up a label in one category map, returning `fallback` when empty/unknown. */
export function labelFrom(labels, value, fallback = '') {
  const key = normalizeStatusKey(value)
  if (!key) return ''
  return labels[key] ?? fallback
}

/**
 * Canonical proposal status labels. `SUBMITTED` is the legacy spelling of `FOR REVIEW`
 * (same state, "For RPS Review").
 * `ENDORSED` is the RPS -> OVCRIGE forwarding stage, NOT the Dean's endorsement (that is
 * tracked by ENDORSEMENT_STATUS_LABELS). `OVC_APPROVED` is OVCRIGE's later approval.
 * `RETURNED_TO_RPS` (reviewing office -> RPS) and `RPS_RETURNED` (RPS -> Proponent) are
 * opposite directions and must keep distinct labels, both orange.
 * APPROVED (for implementation) and COMPLETED (finished reporting) must never share a label.
 */
export const PROPOSAL_STATUS_LABELS = Object.freeze({
  DRAFT: 'Draft',
  FOR_REVIEW: 'For RPS Review',
  SUBMITTED: 'For RPS Review',
  ENDORSED: 'Endorsed to OVCRIGE',
  UNDER_REVIEW: 'Under Review by REC',
  REC_APPROVED: 'Approved by REC',
  OVC_APPROVED: 'Approved by OVCRIGE',
  FOR_OC_APPROVAL: 'For OC Approval',
  FOR_OVCAF_APPROVAL: 'For OVCAF Approval',
  APPROVED: 'Implementation Approved',
  READY_FOR_RELEASE: 'Ready for Fund Release',
  RELEASED: 'Released',
  RETURNED_TO_RPS: 'Returned to RPS',
  RPS_RETURNED: 'Returned to Proponent',
  RETURNED: 'Returned for Revision',
  REJECTED: 'Rejected',
  COMPLETED: 'Completed',
})

/**
 * Timeline-only / unused proposal codes kept for historical compatibility; not written by
 * the current backend, kept separate so badges never present them as stored statuses.
 */
export const PROPOSAL_TIMELINE_STATUS_LABELS = Object.freeze({
  RPS_REVIEW: 'RPS Review',
  OVCRIGE_COORDINATION: 'OVCRIGE Coordination',
  REC_EVALUATION: 'REC Evaluation',
  CHANCELLOR_REVIEW: 'Chancellor Review',
  FINANCE_AUTHORIZATION: 'Finance Authorization',
  IMPLEMENTATION: 'Implementation',
  FOR_IMPLEMENTATION: 'For Implementation',
  REC_REJECTED: 'REC Rejected',
  REVISION: 'Revision',
  REC_REVISION: 'REC Revision',
  PENDING_REVISION: 'Pending Revision',
  PENDING: 'Pending',
})

export const REPORT_STATUS_LABELS = Object.freeze({
  DRAFT: 'Draft',
  SUBMITTED: 'Submitted',
})

/** User-account access statuses; APPROVED means active (green). */
export const ACCOUNT_STATUS_LABELS = Object.freeze({
  PENDING: 'Pending',
  APPROVED: 'Approved',
  REJECTED: 'Rejected',
  INACTIVE: 'Inactive',
})

export const ENDORSEMENT_STATUS_LABELS = Object.freeze({
  PENDING: 'Pending',
  APPROVED: 'Approved',
  REJECTED: 'Rejected',
})

export const CERTIFICATION_STATUS_LABELS = Object.freeze({
  ISSUED: 'Issued',
  SUPERSEDED: 'Superseded',
})

/** "All" is a filter, not a status. */
export const DEAN_ASSIGNMENT_STATUS_LABELS = Object.freeze({
  ACTIVE: 'Active',
  REVOKED: 'Revoked',
})

/** Derived announcement status: stored `ACTIVE` shows as Scheduled or Open from dates. */
export const ANNOUNCEMENT_STATUS_LABELS = Object.freeze({
  DRAFT: 'Draft',
  SCHEDULED: 'Scheduled',
  OPEN: 'Open',
  CLOSED: 'Closed',
})

/** Derived from the Boolean `active` flag, not a stored status enum. */
export const PRIORITY_AGENDA_STATUS_LABELS = Object.freeze({
  ACTIVE: 'Active',
  INACTIVE: 'Inactive',
})

/**
 * OVCAF decisions, not proposal statuses. `APPROVED_ENDORSED` reads "Approved" here; the
 * proposal it produces reads "Implementation Approved".
 */
export const OVCAF_DECISION_LABELS = Object.freeze({
  APPROVED_ENDORSED: 'Budget Approved',
  RETURNED_FOR_REVISION: 'Returned for Revision',
  REJECTED: 'Rejected',
})

/** Separate from the proposal status these decisions produce. */
export const REVIEW_DECISION_LABELS = Object.freeze({
  APPROVED: 'Approved',
  REJECTED: 'Rejected',
  REVISION_REQUIRED: 'Revision Required',
  REVISION: 'For Revision',
})

export const SECTION_REMARK_STATUS_LABELS = Object.freeze({
  ACTIVE: 'Active',
  SUPERSEDED: 'Superseded',
})

/** Activity-log results, not workflow statuses. */
export const ACTIVITY_STATUS_LABELS = Object.freeze({
  SUCCESS: 'Success',
  FAILED: 'Failed',
})

export function accountStatusLabel(value, fallback = '') {
  return labelFrom(ACCOUNT_STATUS_LABELS, value, fallback)
}

export function reportStatusLabel(value, fallback = '') {
  return labelFrom(REPORT_STATUS_LABELS, value, fallback)
}

export function certificationStatusLabel(value, fallback = '') {
  return labelFrom(CERTIFICATION_STATUS_LABELS, value, fallback)
}

export function deanAssignmentStatusLabel(value, fallback = '') {
  return labelFrom(DEAN_ASSIGNMENT_STATUS_LABELS, value, fallback)
}

export function priorityAgendaStatusLabel(active, fallback = '') {
  return labelFrom(PRIORITY_AGENDA_STATUS_LABELS, active ? 'ACTIVE' : 'INACTIVE', fallback)
}

export function ovcafDecisionLabel(value, fallback = '') {
  return labelFrom(OVCAF_DECISION_LABELS, value, fallback)
}

export function reviewDecisionLabel(value, fallback = '') {
  return labelFrom(REVIEW_DECISION_LABELS, value, fallback)
}

export function sectionRemarkStatusLabel(value, fallback = '') {
  return labelFrom(SECTION_REMARK_STATUS_LABELS, value, fallback)
}

export function activityStatusLabel(value, fallback = '') {
  return labelFrom(ACTIVITY_STATUS_LABELS, value, fallback)
}

/**
 * Semantic status palette. A status resolves to a variant painted by `assets/status.css`
 * (tokens in `assets/css/base.css`). The same stored value maps to the same variant for
 * every page/role; unknown codes are deliberately gray, never green, so they cannot look
 * approved.
 */
export const STATUS_PALETTE = Object.freeze({
  gray: '#64748B', // draft, inactive, revoked, superseded, closed
  blue: '#2563EB', // submitted / for review / scheduled
  purple: '#7C3AED', // under review
  indigo: '#4F46E5', // REC approval
  cyan: '#0891B2', // OVCRIGE family: RPS endorsement to OVCRIGE and OVCRIGE approval
  teal: '#0F766E', // retained in the palette; no current status maps to it
  released: '#0D9488', // funds released (a distinct teal from endorsement)
  amber: '#D97706', // pending and awaiting approval
  orange: '#EA580C', // ready for fund release and every returned status
  approved: '#15803D', // approved / Implementation Approved
  completed: '#166534', // completed (a darker green than approved)
  rejected: '#DC2626', // rejected and failed
})

/** Tone classes styled by `assets/status.css`; geometry stays with the page badge class. */
export const STATUS_VARIANT_CLASSES = Object.freeze({
  gray: 'is-gray',
  blue: 'is-blue',
  purple: 'is-purple',
  indigo: 'is-indigo',
  cyan: 'is-cyan',
  teal: 'is-teal',
  released: 'is-released',
  amber: 'is-amber',
  orange: 'is-orange',
  approved: 'is-approved',
  completed: 'is-completed',
  rejected: 'is-rejected',
})

/** Canonical colour variant per status across all categories (category maps own wording). */
export const STATUS_COLOR_VARIANTS = Object.freeze({
  DRAFT: 'gray',
  FOR_REVIEW: 'blue',
  SUBMITTED: 'blue',
  // RPS -> OVCRIGE forwarding stage; cyan is the OVCRIGE colour, not the Dean's endorsement.
  ENDORSED: 'cyan',
  UNDER_REVIEW: 'purple',
  REC_APPROVED: 'indigo',
  OVC_APPROVED: 'cyan',
  FOR_OC_APPROVAL: 'amber',
  FOR_OVCAF_APPROVAL: 'amber',
  READY_FOR_RELEASE: 'orange',
  RELEASED: 'released',
  APPROVED: 'approved',
  COMPLETED: 'completed',
  RETURNED_TO_RPS: 'orange',
  RPS_RETURNED: 'orange',
  RETURNED: 'orange',
  REJECTED: 'rejected',

  // Decisions, accounts, endorsements, assignments, calls, certifications
  APPROVED_ENDORSED: 'approved',
  RETURNED_FOR_REVISION: 'orange',
  REVISION_REQUIRED: 'orange',
  REVISION: 'orange',
  PENDING: 'amber',
  ACTIVE: 'approved',
  INACTIVE: 'gray',
  REVOKED: 'gray',
  CLOSED: 'gray',
  OPEN: 'approved',
  SCHEDULED: 'blue',
  ISSUED: 'approved',
  SUPERSEDED: 'gray',
  SUCCESS: 'approved',
  FAILED: 'rejected',

  // Timeline / prose milestones (stage names and the monitoring timeline)
  RPS_REVIEW: 'blue',
  OVCRIGE_COORDINATION: 'cyan',
  REC_EVALUATION: 'purple',
  CHANCELLOR_REVIEW: 'purple',
  // Awaiting the finance office's budget authorization: a pending decision, amber.
  FINANCE_AUTHORIZATION: 'amber',
  IMPLEMENTATION: 'approved',
  // The implementation stage activated after funds release ("Project activated following
  // funds release"); the same green as IMPLEMENTATION. Without this entry the wording
  // would fall through to the gray default, which would read as inactive.
  FOR_IMPLEMENTATION: 'approved',
  FUNDS_RELEASED: 'released',
  REC_REJECTED: 'rejected',
  REC_REVISION: 'orange',
  PENDING_REVISION: 'orange',
  WAITING: 'amber',
  ONGOING: 'blue',
})

/**
 * Colour variant of a status: exact codes win, otherwise classified by wording (e.g.
 * future RETURNED_BY_* / *_APPROVED values). Unrecognised falls back to gray, never green.
 */
export function statusVariant(value) {
  const key = normalizeStatusKey(value)
  if (!key) return 'gray'
  if (STATUS_COLOR_VARIANTS[key]) return STATUS_COLOR_VARIANTS[key]

  if (key.includes('REJECT') || key.includes('FAILED') || key.includes('ERROR')) return 'rejected'
  if (key.includes('RETURN') || key.includes('REVISION') || key.includes('REVOK')) return 'orange'
  if (key.includes('DRAFT')) return 'gray'
  if (key.includes('COMPLETED')) return 'completed'
  if (key.includes('APPROVAL') || key.includes('PENDING') || key.includes('WAITING')) return 'amber'
  if (
    key.includes('APPROVED') ||
    key.includes('ENDORSED') ||
    key.includes('RELEASED') ||
    key.includes('ISSUED') ||
    key.includes('SUCCESS') ||
    key === 'ACTIVE' ||
    key === 'OPEN'
  ) {
    return key.includes('RELEASED') ? 'released' : 'approved'
  }
  if (
    key.includes('REVIEW') ||
    key.includes('EVALUATION') ||
    key.includes('SCHEDULED') ||
    key.includes('SUBMITTED') ||
    key.includes('INFO') ||
    key.includes('VALIDATION') ||
    key.includes('COORDINATION') ||
    key.includes('ONGOING')
  ) {
    return key.includes('EVALUATION') ? 'purple' : 'blue'
  }
  return 'gray'
}

export function statusVariantClass(value) {
  return STATUS_VARIANT_CLASSES[statusVariant(value)]
}

export function statusColor(value) {
  return STATUS_PALETTE[statusVariant(value)]
}

/** Title-case fallback mirroring the generic formatter without importing it. */
export function genericStatusLabel(value) {
  const key = normalizeStatusKey(value)
  if (!key) return ''
  const acronyms = new Set(STATUS_ACRONYMS)
  const capitalize = (token, index) => {
    if (!token) return ''
    if (acronyms.has(token)) return token
    if (/^\d+$/.test(token)) return token
    const lower = token.toLowerCase()
    if (index > 0 && MINOR_WORDS.has(lower)) return lower
    return lower.charAt(0).toUpperCase() + lower.slice(1)
  }
  return key
    .split('_')
    .map((token, index) =>
      token
        .split('/')
        .map((segment) => capitalize(segment, index))
        .join('/'),
    )
    .join(' ')
}
