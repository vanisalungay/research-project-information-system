/**
 * Section 21 - Risk Management Plan.
 *
 * The plan used to be a single free-text field ("risks"); it is now a table of one row per
 * risk. Shared by the Create, Revision and Review & Submit views so they behave identically.
 * Row shape matches the API/entity keys: { identifiedRisks, likelihood, impact, mitigationMeasure }.
 * `likelihood` and `impact` only hold 'High', 'Medium' or 'Low' (the backend rejects others).
 */

export const RISK_LEVELS = ['High', 'Medium', 'Low']

/** Shown above the table, exactly as the section reads on the form. */
export const RISK_SECTION_INSTRUCTION =
  'Identify the potential risks associated with the implementation of the proposed project. ' +
  'For each identified risk, specify its likelihood of occurrence, potential impact, and ' +
  'corresponding mitigation measure.'

/** Table columns in order (shared with documents and review pages). */
export const RISK_COLUMNS = [
  { key: 'identifiedRisks', label: 'Identified Risks' },
  { key: 'likelihood', label: 'Likelihood' },
  { key: 'impact', label: 'Impact' },
  { key: 'mitigationMeasure', label: 'Mitigation Measure' }
]

export const RISK_FIELD_LABELS = Object.fromEntries(
  RISK_COLUMNS.map((column) => [column.key, column.label])
)

export const blankRiskEntry = () => ({
  identifiedRisks: '',
  likelihood: '',
  impact: '',
  mitigationMeasure: ''
})

export const isBlankText = (value) => value == null || String(value).trim() === ''

/** Canonical High/Medium/Low for a saved value, else ''. */
export function normalizeRiskLevel(value) {
  const text = isBlankText(value) ? '' : String(value).trim().toLowerCase()
  if (!text) return ''
  return RISK_LEVELS.find((level) => level.toLowerCase() === text) || ''
}

export function isEmptyRiskEntry(row) {
  if (!row) return true
  return RISK_COLUMNS.every((column) => isBlankText(row[column.key]))
}

/**
 * Rows for the editor from a saved value: handles an array or JSON string; drops unknown
 * and empty entries. Pre-table proposals have no rows here and show `risks` instead.
 */
export function riskEntriesFromSaved(saved) {
  let rows = saved
  if (typeof rows === 'string') {
    try {
      rows = JSON.parse(rows)
    } catch {
      return []
    }
  }
  if (!Array.isArray(rows)) return []

  return rows
    .filter((row) => row && typeof row === 'object' && !isEmptyRiskEntry(row))
    .map((row) => ({
      identifiedRisks: row.identifiedRisks ?? '',
      likelihood: normalizeRiskLevel(row.likelihood),
      impact: normalizeRiskLevel(row.impact),
      mitigationMeasure: row.mitigationMeasure ?? ''
    }))
}

export const riskRowsFrom = (proposal) => riskEntriesFromSaved(proposal && proposal.riskManagement)

/** Saved rows, or one empty row so a new proposal always has a row to type in. */
export function ensureRiskRows(rows) {
  if (Array.isArray(rows) && rows.length && rows.every((row) => row && typeof row === 'object')) {
    return rows
  }
  const list = Array.isArray(rows) ? rows.filter((row) => row && typeof row === 'object') : []
  return list.length ? list : [blankRiskEntry()]
}

/**
 * Request payload: trimmed values, canonical levels, no all-empty rows. An empty array means
 * "no entries"; the backend leaves rows alone when the field is omitted entirely.
 */
export function riskEntriesPayload(rows) {
  if (!Array.isArray(rows)) return []
  return rows
    .filter((row) => row && typeof row === 'object' && !isEmptyRiskEntry(row))
    .map((row) => ({
      identifiedRisks: isBlankText(row.identifiedRisks) ? '' : String(row.identifiedRisks).trim(),
      likelihood: normalizeRiskLevel(row.likelihood),
      impact: normalizeRiskLevel(row.impact),
      mitigationMeasure: isBlankText(row.mitigationMeasure) ? '' : String(row.mitigationMeasure).trim()
    }))
}

function rowErrorsOf(row) {
  const errors = {}
  const missing = {
    identifiedRisks: 'Enter the identified risk.',
    likelihood: 'Select the likelihood.',
    impact: 'Select the impact.',
    mitigationMeasure: 'Enter the mitigation measure.'
  }
  for (const column of RISK_COLUMNS) {
    const value = row[column.key]
    if (column.key === 'likelihood' || column.key === 'impact') {
      if (!normalizeRiskLevel(value)) errors[column.key] = missing[column.key]
    } else if (isBlankText(value)) {
      errors[column.key] = missing[column.key]
    }
  }
  return errors
}

/**
 * Validate the structured plan. Returns `{ valid, hasEntries, hasIncomplete, emptyRows,
 * rowErrors, message }`.
 *   `rowErrors`  index -> per-field messages so the form can point at the exact row/field.
 *   `emptyRows`  indexes of untouched rows; not errors alone, but only-empty rows = no entries.
 * Whitespace-only counts as missing; a partially filled row blocks submission.
 */
export function validateRiskEntries(rows) {
  const list = Array.isArray(rows) ? rows : []
  const rowErrors = []
  const emptyRows = []
  let hasEntries = false
  let hasIncomplete = false

  list.forEach((row, index) => {
    if (!row || typeof row !== 'object' || isEmptyRiskEntry(row)) {
      emptyRows.push(index)
      return
    }
    hasEntries = true
    const errors = rowErrorsOf(row)
    rowErrors[index] = errors
    if (Object.keys(errors).length) hasIncomplete = true
  })

  if (hasIncomplete) {
    const rowsWithErrors = rowErrors
      .map((errors, index) => (errors && Object.keys(errors).length ? index + 1 : null))
      .filter((position) => position !== null)
    const label = rowsWithErrors.length === 1 ? 'risk entry' : 'risk entries'
    return {
      valid: false,
      hasEntries,
      hasIncomplete,
      emptyRows,
      rowErrors,
      message: `Complete ${label} #${rowsWithErrors.join(', #')}: every entry needs an identified risk, a likelihood, an impact and a mitigation measure.`
    }
  }

  if (!hasEntries) {
    return {
      valid: false,
      hasEntries,
      hasIncomplete,
      emptyRows,
      rowErrors,
      message: 'Add at least one risk entry: an identified risk, its likelihood, its impact and its mitigation measure.'
    }
  }

  return { valid: true, hasEntries, hasIncomplete, emptyRows, rowErrors, message: '' }
}

/**
 * Submission rule: a completed plan is required, but a proposal with only legacy single text
 * (no structured rows started) stays valid so older records are never blocked or rewritten.
 */
export function validateRiskPlan(rows, options = {}) {
  const result = validateRiskEntries(rows)
  if (result.valid) return result
  const legacyText = options.legacyText
  if (!result.hasEntries && !result.hasIncomplete && !isBlankText(legacyText)) {
    return { ...result, valid: true, legacyOnly: true, message: '' }
  }
  return result
}

/**
 * One-entry-per-line rendering for the preview/print; mirrors the legacy `risks` column.
 */
export function riskPlanText(rows) {
  const plan = []
  ;(Array.isArray(rows) ? rows : []).forEach((row) => {
    if (!row || isEmptyRiskEntry(row)) return
    const levels = []
    if (normalizeRiskLevel(row.likelihood)) levels.push(`Likelihood: ${normalizeRiskLevel(row.likelihood)}`)
    if (normalizeRiskLevel(row.impact)) levels.push(`Impact: ${normalizeRiskLevel(row.impact)}`)
    let line = `${plan.length + 1}. ${isBlankText(row.identifiedRisks) ? '' : String(row.identifiedRisks).trim()}`
    if (levels.length) line += ` (${levels.join(', ')})`
    if (!isBlankText(row.mitigationMeasure)) {
      line += `\n   Mitigation: ${String(row.mitigationMeasure).trim()}`
    }
    plan.push(line)
  })
  return plan.join('\n')
}
