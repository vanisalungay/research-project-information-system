/**
 * Definition of an "SO draft". Stored on the proposal itself (no separate table):
 * OC form fields are written while the proposal stays at FOR_OC_APPROVAL with the SO
 * date left empty. Shared by the final-approval page and Chancellor dashboard.
 * `needsBudget` is intentionally excluded: the budget route is OVCRIGE's decision.
 */

const text = (value) => (value == null ? '' : String(value).trim())

/**
 * Whether the proposal has an SO form saved as a draft: awaiting final approval, no
 * issued-SO date, and at least an SO number or document. A draft must never set
 * `soUploadedAt`, which marks a finalized OC approval downstream
 * (OvcafService.hasCompletedOcApproval).
 *
 * @param {object|null|undefined} proposal
 * @returns {boolean}
 */
export function isSoDraft(proposal) {
  if (!proposal) return false
  const status = text(proposal.status).toUpperCase()
  if (status !== 'FOR_OC_APPROVAL') return false
  if (proposal.soUploadedAt) return false
  return Boolean(text(proposal.soNumber) || text(proposal.soFilePath))
}

/** The readable name of the SO document staged on the draft, or an empty string. */
export function soDraftFileLabel(proposal) {
  const name = text(proposal?.soFileName)
  if (name) return name
  const path = text(proposal?.soFilePath).replace(/\\/g, '/')
  return path ? path.split('/').pop() : ''
}

/**
 * Stable representation of the SO form's values for unsaved-change detection.
 * Whitespace alone never counts as an edit; the budget route is not a form value.
 *
 * @param {{soNumber?: string, chancellorNotes?: string, fileName?: string}} form
 * @returns {string}
 */
export function draftSnapshot({ soNumber, chancellorNotes, fileName } = {}) {
  return JSON.stringify({
    soNumber: text(soNumber),
    chancellorNotes: text(chancellorNotes),
    fileName: text(fileName),
  })
}
