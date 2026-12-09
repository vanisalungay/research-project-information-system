/**
 * proposalMonitoringTimeline.js
 * ---------------------------------------------------------------------------
 * Builds the Proposal Monitoring progress timeline for the proponent's page.
 *
 * The real PRIS approval trail is:
 *
 *   Proponent -> ORPS -> OVCRIGE -> REC -> OVCRIGE -> OVCAF -> OC
 *
 * OVCRIGE appears twice: the first review before REC and the second review
 * after REC. They are separate stages, because a return from the first must
 * never be reported as a return from the second (or the other way round).
 *
 * The timeline is derived from the proposal's real workflow state, never from a
 * cosmetic list of steps:
 *   - `proposal.status` says where the proposal stands now;
 *   - `GET /api/proposals/{id}/status-history` supplies the real transitions
 *     (BASELINE_SEED rows are generated from `updated_at`, not events, so they
 *     are ignored exactly as proposalTimeline.js does);
 *   - the linked endorsement request only confirms a rejected endorsement; an
 *     `ENDORSED` proposal is otherwise past the office that could reject it.
 *
 * A returned or rejected proposal keeps every stage it really passed and marks
 * the exact office and occurrence that stopped it; the stages after that
 * occurrence stay pending. The occurrence is read from the `fromStatus` of the
 * return row: `ENDORSED` stopped at the first OVCRIGE review, while
 * `REC_APPROVED`/`OVC_APPROVED` stopped at the second. A resubmission starts a
 * new cycle at ORPS (the backend stores `FOR REVIEW` again), so earlier-cycle
 * stages are never counted as completed and the earlier return is reported as
 * `lastReturn` instead.
 *
 * Run the rules with: npm test
 */
import { proposalStatusLabel } from './proposalStatus.js'

/**
 * The full workflow, in order. OVCRIGE is rendered twice on purpose, and OVCAF
 * only exists when the proposal needs budget validation.
 */
const STAGE_DEFINITIONS = Object.freeze([
  { key: 'DRAFT', label: proposalStatusLabel('DRAFT') },
  { key: 'ORPS_REVIEW', label: 'ORPS Review' },
  { key: 'OVCRIGE_REVIEW', label: 'OVCRIGE Review' },
  { key: 'REC_REVIEW', label: proposalStatusLabel('UNDER_REVIEW') },
  { key: 'OVCRIGE_FINAL', label: 'OVCRIGE Final Review' },
  { key: 'OVCAF_APPROVAL', label: proposalStatusLabel('FOR_OVCAF_APPROVAL') },
  { key: 'OC_APPROVAL', label: proposalStatusLabel('FOR_OC_APPROVAL') },
  { key: 'IMPLEMENTATION', label: proposalStatusLabel('APPROVED') },
  { key: 'MONITORING', label: 'Project Monitoring and Reporting' },
  { key: 'COMPLETED', label: proposalStatusLabel('COMPLETED') },
])

/** Stages that record a decision: once passed they read as approved, not completed. */
const MILESTONE_STAGES = new Set(['OVCRIGE_FINAL', 'OC_APPROVAL', 'IMPLEMENTATION'])

/** Stored statuses that stop the workflow instead of advancing it. */
const BLOCKING_STATUSES = new Set([
  'RETURNED_TO_RPS',
  'RPS_RETURNED',
  'RETURNED',
  'RETURNED_FOR_REVISION',
  'REVISION',
  'REC_REJECTED',
  'REC_REVISION',
  'PENDING_REVISION',
  'REJECTED',
])

/** Blocking statuses that mean "rejected" rather than "returned for revision". */
const REJECTION_STATUSES = new Set(['REJECTED', 'REC_REJECTED'])

/**
 * Stored status -> stage the proposal currently occupies. `REC_APPROVED` and
 * `OVC_APPROVED` are both at the second OVCRIGE review: the first is the
 * proposal sent back to OVCRIGE after REC, the second is OVCRIGE's approval.
 */
const STATUS_STAGE = Object.freeze({
  DRAFT: 'DRAFT',
  FOR_REVIEW: 'ORPS_REVIEW',
  SUBMITTED: 'ORPS_REVIEW',
  RPS_REVIEW: 'ORPS_REVIEW',
  ENDORSED: 'OVCRIGE_REVIEW',
  OVCRIGE_COORDINATION: 'OVCRIGE_REVIEW',
  UNDER_REVIEW: 'REC_REVIEW',
  REC_EVALUATION: 'REC_REVIEW',
  REC_APPROVED: 'OVCRIGE_FINAL',
  OVC_APPROVED: 'OVCRIGE_FINAL',
  FOR_OVCAF_APPROVAL: 'OVCAF_APPROVAL',
  FINANCE_AUTHORIZATION: 'OVCAF_APPROVAL',
  FOR_OC_APPROVAL: 'OC_APPROVAL',
  CHANCELLOR_REVIEW: 'OC_APPROVAL',
  READY_FOR_RELEASE: 'IMPLEMENTATION',
  RELEASED: 'IMPLEMENTATION',
  APPROVED_ENDORSED: 'IMPLEMENTATION',
  APPROVED: 'MONITORING',
  IMPLEMENTATION: 'MONITORING',
  COMPLETED: 'COMPLETED',
})

/**
 * Offices that return/reject -> the stage the proposal was stopped at. OVCRIGE
 * is deliberately absent: it occurs twice, so its stage is resolved from the
 * return row's `fromStatus` (see `ovcriceOccurrence`).
 */
const OFFICE_STAGE = Object.freeze({
  RPS: 'ORPS_REVIEW',
  RPS_ADMIN: 'ORPS_REVIEW',
  RPS_STAFF: 'ORPS_REVIEW',
  ORPS: 'ORPS_REVIEW',
  DEAN: 'ORPS_REVIEW',
  REC: 'REC_REVIEW',
  OC: 'OC_APPROVAL',
  OVCAF: 'OVCAF_APPROVAL',
})

const OFFICE_LABELS = Object.freeze({
  RPS: 'ORPS',
  RPS_ADMIN: 'ORPS',
  RPS_STAFF: 'ORPS',
  ORPS: 'ORPS',
  DEAN: 'the Dean',
  OVCRIGE: 'OVCRIGE',
  OVC: 'OVCRIGE',
  REC: 'REC',
  OC: 'OC',
  OVCAF: 'OVCAF',
})

const STAGE_OFFICE_LABEL = Object.freeze({
  DRAFT: 'the Proponent',
  ORPS_REVIEW: 'ORPS',
  OVCRIGE_REVIEW: 'OVCRIGE',
  REC_REVIEW: 'REC',
  OVCRIGE_FINAL: 'OVCRIGE',
  OVCAF_APPROVAL: 'OVCAF',
  OC_APPROVAL: 'OC',
})

const OVCRIGE_OFFICES = new Set(['OVCRIGE', 'OVC'])
const OVCRIGE_STAGE_KEYS = new Set(['OVCRIGE_REVIEW', 'OVCRIGE_FINAL'])
const REC_STATUSES = new Set(['UNDER_REVIEW', 'REC_APPROVED'])
const OVCAF_STATUSES = new Set(['FOR_OVCAF_APPROVAL', 'READY_FOR_RELEASE', 'RELEASED'])

const normalizeKey = (value) =>
  String(value ?? '')
    .trim()
    .toUpperCase()
    .replace(/[\s-]+/g, '_')

const officeStageKey = (office) => OFFICE_STAGE[normalizeKey(office)] ?? null

/** The office name to show: the stored value when known, else the stage's office. */
const officeLabelFor = (office, stageKey) => {
  const key = normalizeKey(office)
  if (OFFICE_LABELS[key]) return OFFICE_LABELS[key]
  const trimmed = String(office ?? '').trim()
  if (trimmed) return trimmed
  return STAGE_OFFICE_LABEL[stageKey] ?? 'the reviewing office'
}

/**
 * Real history rows, oldest first. BASELINE_SEED rows are snapshots of
 * `updated_at`, not events, so they never decide a stage or an order.
 */
const realHistory = (history) =>
  (Array.isArray(history) ? history : [])
    .filter((row) => row && normalizeKey(row.source) !== 'BASELINE_SEED')
    .sort((a, b) => {
      const aTime = Date.parse(a.changedAt ?? '')
      const bTime = Date.parse(b.changedAt ?? '')
      const aValue = Number.isNaN(aTime) ? Number.POSITIVE_INFINITY : aTime
      const bValue = Number.isNaN(bTime) ? Number.POSITIVE_INFINITY : bTime
      if (aValue !== bValue) return aValue - bValue
      return (Number(a.id) || 0) - (Number(b.id) || 0)
    })

/** The stages to render: OVCAF only when budget validation is actually required. */
const stagesFor = (proposal, status) => {
  const includeOvcaF = proposal?.needsBudget !== false || OVCAF_STATUSES.has(status)
  return STAGE_DEFINITIONS.filter((stage) => stage.key !== 'OVCAF_APPROVAL' || includeOvcaF).map(
    (stage) => ({ ...stage }),
  )
}

/**
 * The stage a stopped proposal occupied: the status it was in before the
 * return. `ENDORSED` resolves to the first OVCRIGE review and `REC_APPROVED` /
 * `OVC_APPROVED` to the second, which is what distinguishes the two OVCRIGE
 * occurrences. A `DRAFT` `fromStatus` is not evidence (a stopped proposal had
 * already been submitted), so the row's actor office is used instead.
 */
const rowStageKey = (row) => {
  const fromStage = STATUS_STAGE[normalizeKey(row?.fromStatus)]
  if (fromStage && fromStage !== 'DRAFT') return fromStage
  return officeStageKey(row?.actorRole) ?? null
}

/** True when the real history proves the proposal reached REC. */
const reachedRec = (rows) =>
  rows.some(
    (row) =>
      REC_STATUSES.has(normalizeKey(row.fromStatus)) ||
      REC_STATUSES.has(normalizeKey(row.toStatus)),
  )

/**
 * The exact OVCRIGE occurrence that stopped the proposal. The return row's
 * `fromStatus` is authoritative; when it is missing, the proposal can only have
 * been at the second OVCRIGE review if it had already reached REC.
 */
const ovcriceOccurrence = (rows, stoppedStage) => {
  if (stoppedStage && OVCRIGE_STAGE_KEYS.has(stoppedStage)) return stoppedStage
  return reachedRec(rows) ? 'OVCRIGE_FINAL' : 'OVCRIGE_REVIEW'
}

/**
 * The furthest stage the history itself proves was reached, for statuses the
 * catalogue does not know. The `fromStatus` counts too, because a row whose
 * `toStatus` is unknown still proves the stage the proposal had reached.
 */
const historyLatestStageKey = (rows) => {
  for (let index = rows.length - 1; index >= 0; index -= 1) {
    const key =
      STATUS_STAGE[normalizeKey(rows[index].toStatus)] ??
      STATUS_STAGE[normalizeKey(rows[index].fromStatus)]
    if (key) return key
  }
  return null
}

const latestBlockingRow = (rows) => {
  for (let index = rows.length - 1; index >= 0; index -= 1) {
    if (BLOCKING_STATUSES.has(normalizeKey(rows[index].toStatus))) return rows[index]
  }
  return null
}

const rowKind = (proposal, row) =>
  REJECTION_STATUSES.has(normalizeKey(row?.toStatus)) ||
  REJECTION_STATUSES.has(normalizeKey(proposal?.status)) ||
  normalizeKey(proposal?.returnKind) === 'REJECTION' ||
  normalizeKey(row?.returnKind) === 'REJECTION'
    ? 'rejected'
    : 'returned'

/**
 * Builds the monitoring timeline.
 *
 * @param {object} proposal  A proposal entity from GET /api/proposals.
 * @param {Array}  history   Rows from GET /api/proposals/{id}/status-history.
 * @param {object} options   `endorsement`: the linked endorsement request, when fetched.
 * @returns {{
 *   status: string,
 *   stages: Array<{ key: string, label: string, state: string }>,
 *   progress: number,
 *   blocked: null | { stageKey: string, stageLabel: string, kind: string, office: string },
 *   lastReturn: null | { office: string, kind: string, stageKey: string, stageLabel: string, at: string|null }
 * }}
 */
export function buildMonitoringTimeline(proposal, history = [], { endorsement } = {}) {
  const status = normalizeKey(proposal?.status)
  const rows = realHistory(history)
  const stages = stagesFor(proposal, status)
  const endorsementStatus = normalizeKey(endorsement?.status)
  const endorsementRejected = endorsementStatus === 'REJECTED'
  const statusBlocking = BLOCKING_STATUSES.has(status)

  const indexOfStage = (key) => stages.findIndex((stage) => stage.key === key)

  /**
   * Resolves a stage key to a rendered index, tolerating an omitted OVCAF
   * stage: moving forward keeps the proposal at the next rendered stage.
   */
  const resolveIndex = (key) => {
    const exact = indexOfStage(key)
    if (exact !== -1) return exact
    const position = STAGE_DEFINITIONS.findIndex((stage) => stage.key === key)
    if (position === -1) return -1
    for (let index = position + 1; index < STAGE_DEFINITIONS.length; index += 1) {
      const found = indexOfStage(STAGE_DEFINITIONS[index].key)
      if (found !== -1) return found
    }
    for (let index = position - 1; index >= 0; index -= 1) {
      const found = indexOfStage(STAGE_DEFINITIONS[index].key)
      if (found !== -1) return found
    }
    return 0
  }

  // Where is the proposal now? The stored status decides; history only fills in
  // a status the catalogue does not know, so an old cycle can never lift it.
  const currentStageKey = STATUS_STAGE[status] ?? historyLatestStageKey(rows) ?? 'DRAFT'
  const currentIndex = Math.max(resolveIndex(currentStageKey), 0)

  const blockingRow = latestBlockingRow(rows)

  // Where was it stopped, by which office, at which OVCRIGE occurrence?
  let blockedStageKey = null
  if (statusBlocking) {
    const stoppedStage = blockingRow ? rowStageKey(blockingRow) : null
    const office = normalizeKey(proposal?.returnedByOffice) || normalizeKey(blockingRow?.actorRole)
    blockedStageKey =
      (OVCRIGE_OFFICES.has(office) ? ovcriceOccurrence(rows, stoppedStage) : officeStageKey(office)) ??
      stoppedStage ??
      'ORPS_REVIEW'
  } else if (endorsementRejected && currentStageKey === 'OVCRIGE_REVIEW') {
    // The Dean rejected the endorsement, so the proposal never entered OVCRIGE.
    // There is no separate Dean stage in the PRIS trail; the block belongs to
    // the office that holds the proposal before OVCRIGE.
    blockedStageKey = 'ORPS_REVIEW'
  }
  const blockedIndex = blockedStageKey === null ? null : Math.max(resolveIndex(blockedStageKey), 0)

  const passedState = (key) => (MILESTONE_STAGES.has(key) ? 'approved' : 'completed')
  const currentState = (key) => {
    if (key === 'COMPLETED') return 'completed'
    // OVC_APPROVED is the second OVCRIGE review's approval decision.
    if (key === 'OVCRIGE_FINAL' && status === 'OVC_APPROVED') return 'approved'
    return 'current'
  }

  const blockedKind =
    blockedStageKey === null
      ? null
      : endorsementRejected && !statusBlocking
        ? 'rejected'
        : rowKind(proposal, blockingRow)

  const states = stages.map(() => 'pending')
  if (blockedIndex !== null) {
    for (let index = 0; index < blockedIndex; index += 1)
      states[index] = passedState(stages[index].key)
    states[blockedIndex] = blockedKind === 'rejected' ? 'rejected' : 'returned'
  } else {
    for (let index = 0; index < currentIndex; index += 1) {
      states[index] = passedState(stages[index].key)
    }
    states[currentIndex] = currentState(stages[currentIndex].key)
  }

  const furthestIndex = blockedIndex !== null ? blockedIndex : currentIndex
  const span = stages.length - 1
  const progress = span > 0 ? Math.round(Math.min(Math.max(furthestIndex / span, 0), 1) * 100) : 100

  const blocked =
    blockedIndex === null
      ? null
      : {
          stageKey: stages[blockedIndex].key,
          stageLabel: stages[blockedIndex].label,
          kind: blockedKind,
          office:
            endorsementRejected && !statusBlocking
              ? officeLabelFor(proposal?.returnedByOffice, blockedStageKey) === 'ORPS'
                ? 'the Dean'
                : officeLabelFor(proposal?.returnedByOffice, blockedStageKey)
              : officeLabelFor(
                  proposal?.returnedByOffice || blockingRow?.actorRole,
                  blockedStageKey,
                ),
        }

  // A return that was followed by progress is history, not a block: report it so
  // the page can say the proposal was previously returned without marking the
  // current stage as stopped. The row's own actor and fromStatus identify the
  // exact occurrence, even if `returnedByOffice` has since been overwritten.
  let lastReturn = null
  if (blockedIndex === null && blockingRow) {
    const stageKey = rowStageKey(blockingRow) ?? 'ORPS_REVIEW'
    lastReturn = {
      office: officeLabelFor(blockingRow.actorRole ?? proposal?.returnedByOffice, stageKey),
      kind: rowKind(proposal, blockingRow),
      stageKey,
      stageLabel:
        STAGE_DEFINITIONS.find((entry) => entry.key === stageKey)?.label ?? stageKey,
      at: blockingRow.changedAt ?? null,
    }
  }

  return {
    status,
    stages: stages.map((stage, index) => ({ ...stage, state: states[index] })),
    progress,
    blocked,
    lastReturn,
  }
}
