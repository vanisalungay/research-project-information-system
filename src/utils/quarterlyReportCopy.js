/**
 * Starting values a "Create a Copy" carries from a previous Quarterly Progress Report
 * into the existing Create workflow (which still creates its own draft, id and period).
 * EXCLUDE-list copy: every field travels except EXCLUDED_REPORT_FIELDS (identity/period,
 * audit/submission metadata, attachments, copy-source reference). Nested objects and
 * arrays are deep-copied so edits never affect the source report.
 */

/** System-managed fields that must never travel to the copy. */
export const EXCLUDED_REPORT_FIELDS = [
  // Identity and reporting stage: the new report gets its own.
  'id',
  'proposalId',
  'period',
  'year',
  'reportType',
  'status',
  // Audit and submission metadata.
  'createdBy',
  'createdAt',
  'updatedAt',
  'submittedBy',
  'submittedAt',
  // Attachments: a new report attaches its own files.
  'workplanFileName',
  'workplanFilePath',
  'terminalReportFileName',
  'terminalReportFilePath',
  // Recorded by the new save, never inherited from the source report.
  'copiedFromReportId',
]

/** Fields of one objective row: the whole repeated row is editable report content. */
export const OBJECTIVE_FIELDS = [
  'objective',
  'target',
  'actual',
  'percentagePeriod',
  'percentageCumulative',
]

/** Fields of one 6Ps output row. */
export const OUTPUT_FIELDS = ['outputType', 'expectedOutput', 'actualOutput']

/** Header and narrative fields of the Project Workplan. */
export const WORKPLAN_FIELDS = [
  'asOf',
  'projectTitle',
  'projectLeader',
  'projectDuration',
  'remarks',
]

/** Fields of one Project Workplan objective row (plus its month cells). */
export const WORKPLAN_OBJECTIVE_FIELDS = ['objective', 'months', 'total']

/** Number of month columns of the Project Workplan (mirrors ProjectWorkplanForm). */
export const WORKPLAN_MONTHS = 12

/** The report id in a `?copyFrom=` query value, or null when there is none/unusable. */
export function copySourceId(value) {
  if (value === null || value === undefined || value === '') return null
  const id = Number(value)
  return Number.isInteger(id) && id > 0 ? id : null
}

function text(value) {
  if (value === null || value === undefined) return ''
  return typeof value === 'string' ? value : String(value)
}

function hasText(value) {
  return text(value).trim() !== ''
}

function listOf(value) {
  return Array.isArray(value) ? value : []
}

/** True when a value carries content; 0, false and non-empty arrays/objects count. */
function hasContent(value) {
  if (value === null || value === undefined) return false
  if (typeof value === 'string') return value.trim() !== ''
  if (Array.isArray(value)) return value.length > 0
  if (typeof value === 'object') return Object.keys(value).length > 0
  return true
}

/** Deep-copies plain JSON structures so the new draft never aliases the source report. */
function deepCopy(value) {
  if (value === null || typeof value !== 'object') return value
  return JSON.parse(JSON.stringify(value))
}

/**
 * Copies a whole row (all fields are editable content). Text columns become strings,
 * preserving 0/false in text form.
 */
function copyRow(row, fields) {
  const copy = { ...(row && typeof row === 'object' ? row : {}) }
  for (const field of fields) copy[field] = text(copy[field])
  return copy
}

/**
 * Objective rows of the new report. With `fillEmptyOnly`, an existing draft's own
 * objective rows win; only a draft without a plan starts from the previous report.
 */
function copyObjectives(source, target, fillEmptyOnly) {
  const targetRows = listOf(target?.objectives)
  const rows = listOf(source?.objectives)
    .map((row) => copyRow(row, OBJECTIVE_FIELDS))
    .filter((row) => OBJECTIVE_FIELDS.some((field) => hasText(row[field])))

  if (!rows.length) return targetRows
  if (fillEmptyOnly && targetRows.some((row) => hasText(row?.objective))) return targetRows
  return rows
}

/** The 6Ps rows of the new report: the expected output and the reported actual output. */
function copyOutputs(source, target, fillEmptyOnly) {
  const targetRows = listOf(target?.outputs)
  const filled = targetRows.some(
    (row) => hasText(row?.expectedOutput) || hasText(row?.actualOutput),
  )
  if (fillEmptyOnly && filled) return targetRows

  const rows = listOf(source?.outputs)
    .map((row) => copyRow(row, OUTPUT_FIELDS))
    .filter((row) => OUTPUT_FIELDS.some((field) => hasText(row[field])))
  return rows.length ? rows : targetRows
}

/**
 * Starting values of the new report: non-excluded source fields laid over the workflow's
 * prepared `target` values. With `fillEmptyOnly`, target fields already carrying a value
 * are kept.
 */
export function copyReportValues(source, target = {}, { fillEmptyOnly = false } = {}) {
  const result = { ...(target && typeof target === 'object' ? target : {}) }
  if (!source || typeof source !== 'object') return result

  for (const [field, value] of Object.entries(source)) {
    if (EXCLUDED_REPORT_FIELDS.includes(field)) continue

    if (field === 'objectives') {
      result.objectives = copyObjectives(source, target, fillEmptyOnly)
      continue
    }
    if (field === 'outputs') {
      result.outputs = copyOutputs(source, target, fillEmptyOnly)
      continue
    }
    if (field === 'workplan') {
      // The structured workplan is deep-copied through its own rules, so the new report
      // never shares its rows or month cells with the source report.
      result.workplan = copyWorkplanValues(value, target?.workplan, { fillEmptyOnly })
      continue
    }

    if (!hasContent(value)) continue
    if (fillEmptyOnly && hasContent(result[field])) continue
    // Any nested structure is deep-copied rather than shared with the source report.
    result[field] = deepCopy(value)
  }
  return result
}

/** One copied workplan objective row: objective, its twelve month cells and the total. */
function copyWorkplanObjective(row) {
  const copy = copyRow(row, ['objective', 'total'])
  const months = listOf(row?.months)
    .slice(0, WORKPLAN_MONTHS)
    .map((month) => text(month))
  while (months.length < WORKPLAN_MONTHS) months.push('')
  copy.months = months
  return copy
}

/** True when a workplan row carries anything the proponent entered. */
function workplanRowHasContent(row) {
  return hasText(row.objective) || hasText(row.total) || row.months.some((month) => hasText(month))
}

/**
 * Project Workplan of the new report. With `fillEmptyOnly`, an existing draft's workplan
 * is never replaced and every value the draft carries wins.
 */
export function copyWorkplanValues(source, target = {}, { fillEmptyOnly = false } = {}) {
  const result = { ...(target && typeof target === 'object' ? target : {}) }
  if (!source || typeof source !== 'object') return result

  for (const field of WORKPLAN_FIELDS) {
    if (!hasContent(source[field])) continue
    if (fillEmptyOnly && hasContent(result[field])) continue
    result[field] = text(source[field])
  }

  const targetRows = listOf(target?.objectives)
  const rows = listOf(source?.objectives).map(copyWorkplanObjective).filter(workplanRowHasContent)

  if (!rows.length) return result
  if (fillEmptyOnly && targetRows.some((row) => hasText(row?.objective))) return result
  result.objectives = rows
  return result
}
