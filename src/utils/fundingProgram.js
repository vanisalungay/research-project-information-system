/**
 * User-facing name of the RPIS funding program. The stored key stays "IFP" for
 * compatibility with Call for Proposal records and the endorsement-letter template;
 * screens always show the complete name.
 */
export const FUNDING_PROGRAM_IFP = 'IFP'
export const FUNDING_PROGRAM_IFP_LABEL = 'Internally Funded Proposal'

/**
 * Display name from a stored key and/or backend label. IFP always reads as the
 * complete name; other programs keep their label (or key when no label is supplied).
 */
export function fundingProgramDisplayName(program, label = '') {
  const key = String(program ?? '').trim().toUpperCase()
  const text = String(label ?? '').trim()
  if (key === FUNDING_PROGRAM_IFP || /^internally funded/i.test(text)) {
    return FUNDING_PROGRAM_IFP_LABEL
  }
  if (!key && !text) return 'Unspecified funding program'
  return text || key
}

/** The display name from an object carrying `fundingProgram` / `fundingProgramLabel`. */
export function fundingProgramLabelOf(request) {
  return fundingProgramDisplayName(request?.fundingProgram, request?.fundingProgramLabel)
}
