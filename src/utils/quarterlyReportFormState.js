/**
 * Maps a saved Quarterly Progress Report to form state and back to the save/submit
 * payload. Both directions live here so the mapping is testable without a browser and
 * the form displays exactly what is saved. Field names match the entity; these rules
 * only add form defaults and keep every carried value (0, false, empty arrays included).
 */

import {
  averagePercentage,
  percentageFormValue,
} from './percentageInput.js'

/** The 6Ps output types of section C, in the order the form shows them. */
export const OUTPUT_TYPES = [
  'Publications',
  'Patents/IP',
  'Products',
  'People Services',
  'Partnerships',
  'Policy',
]

/** Twelve month columns of the Project Workplan. */
export const WORKPLAN_MONTHS = 12

/** Minimum number of objective rows the editable Project Workplan shows. */
export const MIN_WORKPLAN_ROWS = 3

/** Text of any value, without turning 0 or false into an empty string. */
function text(value) {
  if (value === null || value === undefined) return ''
  return typeof value === 'string' ? value : String(value)
}

function listOf(value) {
  return Array.isArray(value) ? value : []
}

/**
 * Six project-identification fields snapshotted from the saved proposal, so later
 * proposal changes never rewrite an already-filed report.
 */
export function proposalProjectInfo(proposal) {
  const p = proposal && typeof proposal === 'object' ? proposal : {}
  return {
    projectTitle: text(p.projectTitle),
    projectLeader: text(p.projectLeader),
    leaderGender: text(p.projectLeaderSex),
    projectDuration: text(p.duration),
    projectStartDate: text(p.startDate),
    projectEndDate: text(p.endDate),
  }
}

/**
 * Fills only snapshot fields missing from a report using its proposal. Saved report
 * values win; blank fields on legacy reports fall back to the proposal. Returns a new
 * object and never mutates the proposal.
 */
export function withProposalProjectInfo(report, proposal) {
  const info = proposalProjectInfo(proposal)
  const result = { ...(report && typeof report === 'object' ? report : {}) }
  for (const [key, value] of Object.entries(info)) {
    if (text(result[key]).trim() === '' && value !== '') result[key] = value
  }
  return result
}

/** A blank objective row of section A (objectives, accomplishments, percentages). */
export function emptyObjective() {
  return {
    objective: '',
    target: '',
    actual: '',
    percentagePeriod: '',
    percentageCumulative: '',
  }
}

/** The blank 6Ps rows of section C, one per output type. */
export function seedOutputs() {
  return OUTPUT_TYPES.map((outputType) => ({ outputType, expectedOutput: '', actualOutput: '' }))
}

/**
 * Form state of a saved report (or the Create workflow's blank report). Report values
 * win over form defaults, and rows keep unknown properties so nothing is dropped.
 */
export function reportFormState(report) {
  const r = report && typeof report === 'object' ? report : {}
  const objectives = listOf(r.objectives)
  const rows = objectives.length ? objectives : [emptyObjective()]

  return {
    period: text(r.period) || 'Q1',
    year: r.year ?? new Date().getFullYear(),
    projectTitle: text(r.projectTitle),
    projectLeader: text(r.projectLeader),
    leaderGender: text(r.leaderGender),
    baseStation: text(r.baseStation),
    sitesOfImplementation: text(r.sitesOfImplementation),
    projectDuration: text(r.projectDuration),
    projectStartDate: text(r.projectStartDate),
    projectEndDate: text(r.projectEndDate),
    catchUpPlan: text(r.catchUpPlan),
    problemsConcerns: text(r.problemsConcerns),
    suggestedSolutions: text(r.suggestedSolutions),
    objectives: rows.map((row) => ({
      ...emptyObjective(),
      ...row,
      // A legacy "80%" becomes the numeric "80"; the sign is only displayed.
      percentagePeriod: percentageFormValue(row?.percentagePeriod),
      percentageCumulative: percentageFormValue(row?.percentageCumulative),
    })),
    outputs: seedOutputs().map((seed) => {
      const found = listOf(r.outputs).find((row) => row?.outputType === seed.outputType)
      return { ...seed, ...(found || {}) }
    }),
  }
}

/** Save/submit payload built from form state as-is: nothing renamed, dropped or defaulted. */
export function reportPayload(form) {
  const f = form && typeof form === 'object' ? form : {}

  return {
    period: f.period,
    year: f.year,
    projectTitle: f.projectTitle,
    projectLeader: f.projectLeader,
    leaderGender: f.leaderGender,
    baseStation: f.baseStation,
    sitesOfImplementation: f.sitesOfImplementation,
    projectDuration: f.projectDuration,
    projectStartDate: f.projectStartDate || null,
    projectEndDate: f.projectEndDate || null,
    catchUpPlan: f.catchUpPlan,
    problemsConcerns: f.problemsConcerns,
    suggestedSolutions: f.suggestedSolutions,
    // Percentages are saved as numeric text. A legacy value that is not numeric is
    // sent as it is, so the backend reports it instead of silently discarding it.
    objectives: listOf(f.objectives).map((row) => ({
      ...row,
      percentagePeriod: percentageFormValue(row?.percentagePeriod),
      percentageCumulative: percentageFormValue(row?.percentageCumulative),
    })),
    outputs: listOf(f.outputs),
  }
}

/** A blank Project Workplan objective row (objective + twelve month cells + total). */
export function emptyWorkplanObjective() {
  return { objective: '', months: Array(WORKPLAN_MONTHS).fill(''), total: '' }
}

/**
 * Saved workplan row with twelve numeric month cells; TOTAL is recalculated so a stale
 * or manipulated stored total is never shown or sent back.
 */
export function normalizeWorkplanObjective(row) {
  const months = listOf(row?.months)
    .slice(0, WORKPLAN_MONTHS)
    .map((month) => percentageFormValue(month))
  while (months.length < WORKPLAN_MONTHS) months.push('')
  return {
    objective: text(row?.objective),
    months,
    total: averagePercentage(months),
  }
}

/**
 * Editable Project Workplan: saved workplan when present, else seeded from the proposal.
 * Saved values win, preserving entered (or copied) data.
 */
export function workplanFormState(saved, proposal) {
  const objectives = listOf(saved?.objectives).map(normalizeWorkplanObjective)
  while (objectives.length < MIN_WORKPLAN_ROWS) objectives.push(emptyWorkplanObjective())

  return {
    asOf: text(saved?.asOf),
    projectTitle: text(saved?.projectTitle) || text(proposal?.projectTitle),
    projectLeader: text(saved?.projectLeader) || text(proposal?.projectLeader),
    projectDuration: text(saved?.projectDuration) || text(proposal?.duration),
    objectives,
    remarks: text(saved?.remarks),
  }
}

/** The Project Workplan payload saved with the report (same fields, same values). */
export function workplanPayload(workplan) {
  const w = workplan && typeof workplan === 'object' ? workplan : {}

  return {
    asOf: text(w.asOf),
    projectTitle: text(w.projectTitle),
    projectLeader: text(w.projectLeader),
    projectDuration: text(w.projectDuration),
    objectives: listOf(w.objectives).map((row) => {
      const months = listOf(row?.months)
        .slice(0, WORKPLAN_MONTHS)
        .map((month) => percentageFormValue(month))
      while (months.length < WORKPLAN_MONTHS) months.push('')
      return {
        objective: text(row?.objective),
        months,
        // Derived here as well, so the saved total can never disagree with the months.
        total: averagePercentage(months),
      }
    }),
    remarks: text(w.remarks),
  }
}
