/**
 * Read model of the ORPS Rejected Proposals queue. A rejection arrives either as a
 * pending hand-off (RETURNED_TO_RPS + return_kind 'REJECTION') or finalized (REJECTED).
 * The rejecting office is displayed but never used to classify a row: an ordinary
 * revision return also carries returnedByOffice.
 */

/** True while a reviewing office's rejection is waiting for ORPS. */
export function isPendingRejection(proposal) {
  return String(proposal?.status || '').toUpperCase() === 'RETURNED_TO_RPS'
    && String(proposal?.returnKind || '').toUpperCase() === 'REJECTION'
}

/** True once the rejection has been finalized by ORPS (status REJECTED). */
export function isFinalRejection(proposal) {
  return String(proposal?.status || '').toUpperCase() === 'REJECTED'
}

/** True for any row in the Rejected Proposals category, pending or finalized. */
export function isRejectedProposal(proposal) {
  return isPendingRejection(proposal) || isFinalRejection(proposal)
}

/**
 * Matches the Rejected Proposals status filter: ALL (any rejection), RETURNED (pending
 * hand-off only) or REJECTED (finalized only). Unknown/empty behaves like ALL.
 */
export function matchesRejectionStatus(proposal, filter) {
  const value = String(filter || 'ALL').toUpperCase()
  if (value === 'RETURNED') return isPendingRejection(proposal)
  if (value === 'REJECTED') return isFinalRejection(proposal)
  return isRejectedProposal(proposal)
}

/** The office that made the rejection, never a blank cell. */
export function rejectionOfficeOf(proposal) {
  const office = String(proposal?.returnedByOffice || '').trim().toUpperCase()
  return office || 'ORPS'
}

/** The reason recorded by the rejecting office, capped for a table row. */
export function rejectionRemarksOf(proposal, maxLength = 220) {
  const remarks = String(proposal?.returnRemarks || proposal?.remarks || '').trim()
  if (!remarks) return ''
  return remarks.length > maxLength ? `${remarks.slice(0, maxLength)}…` : remarks
}

/** The distinct rejecting offices in the given rows, alphabetically, for the filter. */
export function rejectionOfficesOf(proposals) {
  const offices = new Set()
  ;(Array.isArray(proposals) ? proposals : []).forEach((proposal) => {
    if (isRejectedProposal(proposal)) offices.add(rejectionOfficeOf(proposal))
  })
  return Array.from(offices).sort((a, b) => a.localeCompare(b))
}
