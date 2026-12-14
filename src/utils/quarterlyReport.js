/**
 * Shared quarterly-reporting rules for the proponent interface. Eligibility mirrors
 * backend QuarterlyProgressReportService.isEligible: approved for implementation AND a
 * recorded OC Special Order (SO number + recorded time). The backend additionally
 * requires persisted OVCAF budget approval when routed through OVCAF; every request is
 * still validated by the backend.
 */

export {
  REPORT_STATUS_LABELS,
  reportStatusLabel,
} from './statusCatalog.js'

/**
 * Statuses meaning approved for implementation; mirrors backend
 * QuarterlyProgressReportService.IMPLEMENTATION_STATUSES.
 */
export const IMPLEMENTATION_STATUSES = ['APPROVED', 'RELEASED', 'IMPLEMENTATION']

/**
 * Statuses whose existing reports remain viewable, adding COMPLETED so a finished
 * project keeps access. Does not grant creating new reports.
 */
export const REPORTABLE_STATUSES = [...IMPLEMENTATION_STATUSES, 'COMPLETED']

/** True when the project has an issued Special Order (SO) number. */
export function hasIssuedSpecialOrder(proposal) {
  const soNumber = proposal?.soNumber
  return typeof soNumber === 'string' && soNumber.trim() !== ''
}

/**
 * True when the OC SO record was written: number and recorded time are set together by
 * the final-approval transaction; a typed number is not approval evidence. Timestamp
 * accepts ISO string or serializer array form.
 */
export function hasRecordedOcApproval(proposal) {
  if (!hasIssuedSpecialOrder(proposal)) return false
  const recordedAt = proposal?.soUploadedAt
  if (Array.isArray(recordedAt)) return recordedAt.length > 0
  return typeof recordedAt === 'string' && recordedAt.trim() !== ''
}

/** True when the project's status is "approved for implementation". */
export function isApprovedForImplementation(proposal) {
  const status = typeof proposal?.status === 'string' ? proposal.status.trim().toUpperCase() : ''
  return IMPLEMENTATION_STATUSES.includes(status)
}

/**
 * True when filed reports may still be read and the next stage resolved. A COMPLETED
 * project keeps access; creating a new report still requires
 * {@link isQuarterlyReportEligible}.
 */
export function isReportableProject(proposal) {
  const status = typeof proposal?.status === 'string' ? proposal.status.trim().toUpperCase() : ''
  return REPORTABLE_STATUSES.includes(status) && hasRecordedOcApproval(proposal)
}

/**
 * True when the project may create quarterly progress reports: approved for
 * implementation with a recorded OC SO. Approval alone is never enough; OVCAF budget
 * approval (when routed there) is enforced by the backend.
 */
export function isQuarterlyReportEligible(proposal) {
  return isApprovedForImplementation(proposal) && hasRecordedOcApproval(proposal)
}

/**
 * Route of the existing quarterly-report form for the next required stage.
 * `stageInfo` is the response of `GET /api/quarterly-reports/next-stage/{proposalId}`.
 * Continues an unfinished draft; complete reporting returns ''.
 *
 * @param {number|string} proposalId the project's proposal id
 * @param {{allStagesComplete?: boolean, draftReportId?: number}} [stageInfo]
 * @returns {string} the form's route, or '' when nothing may be opened
 */
export function nextQuarterlyReportPath(proposalId, stageInfo) {
  if (!proposalId || !stageInfo || stageInfo.allStagesComplete) return ''
  return stageInfo.draftReportId
    ? `/quarterly-reports/${proposalId}/edit/${stageInfo.draftReportId}`
    : `/quarterly-reports/${proposalId}/new`
}
