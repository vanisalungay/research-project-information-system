/**
 * Structured Terminal Report (proponent side): document shape, form sections, project-record
 * prefills, validation, save payload and renderer numbering.
 *
 * Follows the official MSUN-Naawan terminal report format: cover, front matter, body sections
 * 1-7 (Introduction through Appendix), plus RPIS-required sections 8-10 (Problems Encountered,
 * Output, Utilization). Stored on the existing terminal reporting row (report type
 * TERMINAL_REPORT of quarterly_progress_reports, column terminal_report_json), keeping the
 * existing save/submit/authorization workflow. Institutional letterhead text is fixed; only
 * data RPIS already holds is prefilled.
 */

import { PERSON_NAME_EXAMPLE, PERSON_NAME_FORMAT } from './personName.js'

/** One-page abstract limit; mirrors the backend rule. */
export const MAX_ABSTRACT_WORDS = 350

/**
 * Fixed letterhead text printed on the official MSUN-Naawan terminal report; RPIS never
 * generates a name, address, logo or document identifier.
 */
export const TERMINAL_LETTERHEAD = {
  republic: 'Republic of the Philippines',
  university: 'Mindanao State University at Naawan',
  address: '9023 Naawan, Misamis Oriental',
  website: 'www.msunaawan.edu.ph',
  contact: '+63 917 180 1677, research.division@msunaawan.edu.ph',
  badge: 'RESEARCH',
  affiliation: 'Mindanao State University at Naawan, Naawan, Misamis Oriental',
}

export const TERMINAL_COVER_FIELDS = [
  { key: 'programTitle', label: 'Program Title' },
  { key: 'projectTitle', label: 'Project Title', required: true },
  { key: 'studyTitle', label: 'Study Title (if applicable)' },
  { key: 'projectTeam', label: 'Project Team (printed as the authors)', required: true },
  { key: 'collaborators', label: 'Collaborators' },
  { key: 'implementingAgencies', label: 'Implementing Agencies' },
  { key: 'fundingAgencies', label: 'Funding Agencies' },
  { key: 'submissionMonthYear', label: 'Month and Year of Submission' },
]

/**
 * Prompt for the only cover value the proponent enters: the Project Team (printed as authors).
 * Other cover values come from project/submission records but stay in {@link TERMINAL_COVER_FIELDS}
 * so saved reports keep every value they hold. `multiline: true` renders a text area.
 */
export const TERMINAL_COVER_INPUT_FIELDS = [
  {
    key: 'projectTeam',
    label: 'Project Team (printed as the authors)',
    required: true,
    multiline: true,
    personName: true,
    hint: `One name per line as ${PERSON_NAME_FORMAT}. Example: ${PERSON_NAME_EXAMPLE}`,
  },
]

export const TERMINAL_SUMMARY_ROW_FIELDS = [
  { key: 'label', label: 'Item' },
  { key: 'detail', label: 'Details' },
]

export const TERMINAL_OBJECTIVE_FIELDS = [
  { key: 'objective', label: 'Objectives' },
  { key: 'accomplishment', label: 'Accomplishments' },
]

export const TERMINAL_FINANCIAL_FIELDS = [
  { key: 'summaryTotalBudget', label: 'Total Budget' },
  { key: 'summarySourceOfFunds', label: 'Source of Fund' },
]

export const TERMINAL_SUMMARY_HEADINGS = {
  projectInfo: 'Project Information Details',
  accomplishments: 'Major Accomplishments',
  financial: 'Financial Information Details',
}

export const TERMINAL_PROJECT_INFO_FIELDS = [
  'Program Title',
  'Project Title',
  'Project Leader/Gender',
  'Agency',
  'Address/Email',
  'Cooperating Agency',
  'Base Station',
  'Area Covered',
  'Data Collection',
  'Production Comparison',
]

export const TERMINAL_NARRATIVE_FIELDS = [
  {
    key: 'abstractText',
    label: 'ABSTRACT',
    required: true,
    maxWords: MAX_ABSTRACT_WORDS,
    hint: 'One page, single spaced, at most 350 words: rationale, methods, results and findings, conclusion and recommendations.',
  },
  {
    key: 'keywords',
    label: 'Keywords',
    hint: 'Separated by commas, e.g. swine production, gross sales, pork demand.',
  },
  { key: 'acknowledgment', label: 'ACKNOWLEDGMENT' },
]

/** Preliminary-page lists. `fields` are entry columns; page numbers are never generated. */
export const TERMINAL_LISTS = [
  {
    key: 'tableOfContents',
    label: 'TABLE OF CONTENTS',
    entryLabel: 'Entry',
    hint: 'List the sections of your report with their page number. The page number is optional - the system never generates one.',
    fields: [
      { key: 'label', label: 'Section or entry' },
      { key: 'page', label: 'Page' },
    ],
  },
  {
    key: 'listOfTables',
    label: 'LIST OF TABLES',
    entryLabel: 'Table',
    optional: true,
    fields: [
      { key: 'label', label: 'Table' },
      { key: 'page', label: 'Page' },
    ],
  },
  {
    key: 'listOfFigures',
    label: 'LIST OF FIGURES',
    entryLabel: 'Figure',
    optional: true,
    fields: [
      { key: 'label', label: 'Figure' },
      { key: 'page', label: 'Page' },
    ],
  },
  {
    key: 'listOfGraphs',
    label: 'LIST OF GRAPHS AND ILLUSTRATIONS',
    entryLabel: 'Graph',
    optional: true,
    fields: [
      { key: 'label', label: 'Graph or illustration' },
      { key: 'page', label: 'Page' },
    ],
  },
  {
    key: 'listOfAppendices',
    label: 'LIST OF APPENDICES',
    entryLabel: 'Appendix',
    optional: true,
    fields: [
      { key: 'label', label: 'Appendix' },
      { key: 'page', label: 'Page' },
    ],
  },
  {
    key: 'listOfAcronyms',
    label: 'LIST OF ACRONYMS AND ABBREVIATIONS',
    entryLabel: 'Acronym',
    optional: true,
    fields: [
      { key: 'label', label: 'Acronym' },
      { key: 'detail', label: 'Meaning' },
    ],
  },
]

export const TERMINAL_REFERENCE_FIELDS = [
  { key: 'author', label: 'Author' },
  { key: 'year', label: 'Year' },
  { key: 'title', label: 'Title' },
  { key: 'edition', label: 'Edition (book)' },
  { key: 'place', label: 'Place of publication' },
  { key: 'journal', label: 'Journal or publication' },
  { key: 'pages', label: 'Page number' },
]

export const TERMINAL_APPENDIX_FIELDS = [
  { key: 'title', label: 'Title' },
  { key: 'text', label: 'Text', multiline: true },
]

export const TERMINAL_SUBSECTION_FIELDS = [
  { key: 'heading', label: 'Subsection heading' },
  { key: 'text', label: 'Text', multiline: true },
]

export const TERMINAL_TABLE_FIELDS = [
  { key: 'caption', label: 'Caption' },
  { key: 'note', label: 'Note under the table' },
]

export const TABLE_NEW_COLUMNS = 2
export const TABLE_NEW_ROWS = 2


/**
 * Body sections in document order with renderer numbering. `kind`: 'text' (text +
 * subsections + tables), 'references' (Literature Cited), 'appendices' (entries + tables).
 * Sections 1-7 follow the official format; 8-10 are RPIS-required additions.
 */
export const TERMINAL_BODY_SECTIONS = [
  {
    key: 'introduction',
    number: 1,
    title: 'INTRODUCTION',
    kind: 'text',
    required: true,
    hint: 'Rationale or background, significance of the research, and the objectives of the study.',
  },
  {
    key: 'reviewOfLiterature',
    number: 2,
    title: 'REVIEW OF RELATED LITERATURE',
    kind: 'text',
    hint: 'Relevant literature and technical works. Cover the scientific basis or conceptual framework in a subsection where it applies.',
  },
  {
    key: 'methodology',
    number: 3,
    title: 'METHODOLOGY',
    kind: 'text',
    hint: 'Procedures, materials, sampling, statistical analysis, scope and limitations, time and seasonality, and place of study.',
  },
  {
    key: 'resultsAndDiscussion',
    number: 4,
    title: 'RESULTS AND DISCUSSION',
    kind: 'text',
    required: true,
    hint: 'Present the collected data, the analysis and its interpretation. Add a table for each set of figures, with its caption.',
  },
  {
    key: 'conclusions',
    number: 5,
    title: 'CONCLUSIONS AND RECOMMENDATIONS',
    kind: 'text',
    hint: 'The conclusions based on the findings and the recommendations that follow from them.',
  },
  {
    key: 'literatureCited',
    number: 6,
    title: 'LITERATURE CITED',
    kind: 'references',
    hint: 'Listed alphabetically by author. Only the reference information you enter is printed.',
  },
  {
    key: 'appendix',
    number: 7,
    title: 'APPENDIX',
    kind: 'appendices',
    hint: 'Describe each appendix (sample questionnaires, survey forms, interview schedules and other supporting materials) and add its tables.',
  },
  {
    key: 'problems',
    number: 8,
    title: 'PROBLEMS ENCOUNTERED',
    kind: 'text',
    hint: 'Technical and administrative problems encountered, and the recommended solutions.',
  },
  {
    key: 'outputs',
    number: 9,
    title: 'OUTPUT',
    kind: 'text',
    hint: 'The products, processes, methods and technologies the project produced.',
  },
  {
    key: 'utilization',
    number: 10,
    title: 'UTILIZATION',
    kind: 'text',
    hint: 'Who benefits from the research output and how it is or will be utilized.',
  },
]

/**
 * Expected subsection headings offered as defaults; the proponent may rename, remove or
 * extend them, and untouched entries are not stored.
 */
export const TERMINAL_STARTER_SUBSECTIONS = {
  reviewOfLiterature: ['Scientific Basis / Conceptual Framework'],
  methodology: [
    'Procedures Involved',
    'Materials Used',
    'Sampling Procedures',
    'Statistical Analysis',
    'Scope and Limitations',
    'Time and Seasonality',
    'Place of Study',
  ],
  conclusions: ['Conclusions', 'Recommendations'],
  problems: [
    'Technical problems encountered',
    'Administrative problems encountered',
    'Recommended solutions',
  ],
}

/** Expected tables offered as defaults; an untouched table is not stored. */
export const TERMINAL_STARTER_TABLES = {
  outputs: {
    caption: 'Outputs of the project',
    columns: ['Product Name', 'Process', 'Methods', 'Technology'],
  },
  utilization: {
    caption: 'Utilization of the results',
    columns: ['Beneficiary', 'Partner Industry', 'Community', 'Description of utilization'],
  },
}

/** Form steps in document order; each edits one or more sheets of the document. */
export const TERMINAL_SECTIONS = [
  { key: 'cover', label: 'Cover Page', sheets: ['cover'] },
  { key: 'summary', label: 'Summary Sheet', sheets: ['summary'] },
  { key: 'preliminary', label: 'Acknowledgment & Abstract', sheets: ['acknowledgment', 'abstract'] },
  {
    key: 'contents',
    label: 'Table of Contents & Lists',
    sheets: ['contents', 'listOfTables', 'listOfFigures', 'listOfGraphs', 'listOfAppendices', 'listOfAcronyms'],
  },
  { key: 'introduction', label: '1. Introduction', sheets: ['introduction'] },
  { key: 'reviewOfLiterature', label: '2. Review of Related Literature', sheets: ['reviewOfLiterature'] },
  { key: 'methodology', label: '3. Methodology', sheets: ['methodology'] },
  { key: 'resultsAndDiscussion', label: '4. Results and Discussion', sheets: ['resultsAndDiscussion'] },
  { key: 'conclusions', label: '5. Conclusions & Recommendations', sheets: ['conclusions'] },
  { key: 'literatureCited', label: '6. Literature Cited', sheets: ['literatureCited'] },
  { key: 'appendix', label: '7. Appendix', sheets: ['appendix'] },
  { key: 'problems', label: '8. Problems Encountered', sheets: ['problems'] },
  { key: 'outputs', label: '9. Output', sheets: ['outputs'] },
  { key: 'utilization', label: '10. Utilization', sheets: ['utilization'] },
]

export const TERMINAL_BODY_KEYS = TERMINAL_BODY_SECTIONS.map((section) => section.key)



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

function normalizeRow(row, fields) {
  const result = {}
  for (const field of fields) result[field.key] = text(row?.[field.key])
  return result
}

function rowHasContent(row) {
  return Object.values(row || {}).some((value) => hasText(value))
}

export function currentMonthYear(now = new Date()) {
  return now
    .toLocaleDateString('en-US', { month: 'long', year: 'numeric' })
    .toUpperCase()
}

export function emptySection() {
  return { text: '', subsections: [], tables: [] }
}

/** Blank table: column headings plus two empty rows ready for typing. */
export function emptyTable(columns = []) {
  const headers = columns.length ? columns.slice() : ['Column 1', 'Column 2']
  return {
    caption: '',
    note: '',
    columns: headers,
    rows: [headers.map(() => ''), headers.map(() => '')],
  }
}

export function emptySubsection(heading = '') {
  return { heading, text: '' }
}

export function emptyAppendix() {
  return { title: '', text: '' }
}

export function emptyTerminalReport() {
  const report = {}
  for (const field of TERMINAL_COVER_FIELDS) report[field.key] = ''
  for (const field of TERMINAL_FINANCIAL_FIELDS) report[field.key] = ''
  report.summaryRows = []
  report.summaryAccomplishmentsTitle = ''
  report.summaryObjectives = []
  for (const field of TERMINAL_NARRATIVE_FIELDS) report[field.key] = ''
  for (const list of TERMINAL_LISTS) report[list.key] = []
  for (const section of TERMINAL_BODY_SECTIONS) {
    if (section.kind === 'text') report[section.key] = emptySection()
  }
  report.literatureCited = []
  report.appendices = []
  report.appendixTables = []
  return report
}


function normalizeTable(table) {
  const source = table && typeof table === 'object' ? table : {}
  const columns = listOf(source.columns).map((column) => text(column))
  const headers = columns.length ? columns : ['Column 1', 'Column 2']
  const rows = listOf(source.rows).map((row) => {
    const cells = listOf(row).slice(0, headers.length).map((cell) => text(cell))
    while (cells.length < headers.length) cells.push('')
    return cells
  })
  return { caption: text(source.caption), note: text(source.note), columns: headers, rows }
}

function normalizeSection(section) {
  const source = section && typeof section === 'object' ? section : {}
  return {
    text: text(source.text),
    subsections: listOf(source.subsections).map((subsection) =>
      normalizeRow(subsection, TERMINAL_SUBSECTION_FIELDS)
    ),
    tables: listOf(source.tables).map(normalizeTable),
  }
}

export function tableHasContent(table) {
  return listOf(table?.rows).some((row) => listOf(row).some((cell) => hasText(cell)))
}

export function sectionHasText(section) {
  if (hasText(section?.text)) return true
  return listOf(section?.subsections).some((subsection) => hasText(subsection?.text))
}

export function summaryRowHasValue(row) {
  return hasText(row?.detail)
}

/**
 * Report with every field in stored shape, keeping everything, so the viewer renders
 * reports saved before newer fields existed.
 */
export function normalizeTerminalReport(report) {
  const state = emptyTerminalReport()
  const source = report && typeof report === 'object' ? report : {}

  for (const field of TERMINAL_COVER_FIELDS) state[field.key] = text(source[field.key])
  for (const field of TERMINAL_FINANCIAL_FIELDS) state[field.key] = text(source[field.key])
  state.summaryAccomplishmentsTitle = text(source.summaryAccomplishmentsTitle)
  state.summaryRows = normalizeSummaryRows(source.summaryRows)
  state.summaryObjectives = listOf(source.summaryObjectives).map((row) =>
    normalizeRow(row, TERMINAL_OBJECTIVE_FIELDS)
  )
  for (const field of TERMINAL_NARRATIVE_FIELDS) state[field.key] = text(source[field.key])
  for (const list of TERMINAL_LISTS) {
    state[list.key] = listOf(source[list.key]).map((row) => normalizeRow(row, list.fields))
  }
  for (const section of TERMINAL_BODY_SECTIONS) {
    if (section.kind === 'text') state[section.key] = normalizeSection(source[section.key])
  }
  state.literatureCited = listOf(source.literatureCited).map((row) =>
    normalizeRow(row, TERMINAL_REFERENCE_FIELDS)
  )
  state.appendices = listOf(source.appendices).map((row) =>
    normalizeRow(row, TERMINAL_APPENDIX_FIELDS)
  )
  state.appendixTables = listOf(source.appendixTables).map(normalizeTable)
  return state
}

/**
 * Stored report: same shape with empty subsections, cell-less tables, list entries, summary
 * items and appendices removed. Nothing is added; payload is exactly what the form holds.
 */
export function terminalReportPayload(report) {
  const state = normalizeTerminalReport(report)

  state.summaryRows = state.summaryRows.filter(summaryRowHasValue)
  state.summaryObjectives = state.summaryObjectives.filter(rowHasContent)
  for (const list of TERMINAL_LISTS) state[list.key] = state[list.key].filter(rowHasContent)
  state.literatureCited = state.literatureCited.filter(rowHasContent)
  state.appendices = state.appendices.filter(rowHasContent)

  for (const section of TERMINAL_BODY_SECTIONS) {
    if (section.kind !== 'text') continue
    const value = state[section.key]
    value.subsections = value.subsections.filter((subsection) => hasText(subsection.text))
    value.tables = value.tables.filter(tableHasContent)
  }
  state.appendixTables = state.appendixTables.filter(tableHasContent)
  return state
}


/**
 * Form state: saved content, otherwise blank report prefilled from reliable project data
 * (title, leader/gender, agency, address/email, cooperating agency, duration) plus expected
 * subsection/table defaults. Saved values always win. Budget figures, base station, area
 * covered and results are never invented and left to the proponent.
 */
export function terminalReportFormState(saved, proposal, { today = new Date() } = {}) {
  const state = normalizeTerminalReport(saved)
  const hasSaved = saved && typeof saved === 'object'
  const p = proposal && typeof proposal === 'object' ? proposal : {}

  // Cover titles/date come from project/submission records; Project Team (authors) is never
  // auto-populated so the proponent chooses which members appear.
  const prefill = {
    programTitle: text(p.programTitle),
    projectTitle: text(p.projectTitle),
    collaborators: text(p.cooperatingAgencies),
    submissionMonthYear: currentMonthYear(today),
  }
  for (const [key, value] of Object.entries(prefill)) {
    if (!hasText(state[key])) state[key] = value
  }

  // Missing fixed summary rows are filled from the project record; saved values win.
  const summaryPrefill = new Map(standardSummaryRows(p).map((row) => [row.label, row.detail]))
  for (const row of state.summaryRows) {
    const value = summaryPrefill.get(row.label)
    if (value && !hasText(row.detail)) row.detail = value
  }
  if (!state.summaryAccomplishmentsTitle) {
    state.summaryAccomplishmentsTitle = ''
  }

  for (const section of TERMINAL_BODY_SECTIONS) {
    if (section.kind !== 'text') continue
    const value = state[section.key]
    const starters = TERMINAL_STARTER_SUBSECTIONS[section.key] || []
    if (!value.subsections.length && starters.length) {
      value.subsections = starters.map((heading) => emptySubsection(heading))
    }
    const starterTable = TERMINAL_STARTER_TABLES[section.key]
    if (!value.tables.length && starterTable) {
      const table = emptyTable(starterTable.columns)
      table.caption = starterTable.caption
      value.tables = [table]
    }
  }
  return state
}

/**
 * Summary "Project Information" rows: official items plus RPIS-required items; filled only
 * when RPIS already holds the value.
 */
function standardSummaryRows(proposal) {
  const p = proposal && typeof proposal === 'object' ? proposal : {}
  const address =
    text(p.address) ||
    [text(p.addressMunicipality), text(p.addressProvince)].filter(hasText).join(', ')
  const email = text(p.proponent?.email) || text(p.contactValue)

  return [
    { label: 'Program Title', detail: text(p.programTitle) },
    { label: 'Project Title', detail: text(p.projectTitle) },
    { label: 'Project Leader/Gender', detail: joinedValue(text(p.projectLeader), text(p.projectLeaderSex)) },
    { label: 'Agency', detail: text(p.college) },
    { label: 'Address/Email', detail: joinedValue(address, email) },
    { label: 'Cooperating Agency', detail: text(p.cooperatingAgencies) },
    { label: 'Base Station', detail: '' },
    { label: 'Area Covered', detail: '' },
    { label: 'Data Collection', detail: '' },
    { label: 'Production Comparison', detail: '' },
  ].map((row) => normalizeRow(row, TERMINAL_SUMMARY_ROW_FIELDS))
}

function joinedValue(...parts) {
  return parts
    .map((part) => text(part).trim())
    .filter((part) => part !== '')
    .join(' / ')
}

const SUMMARY_FIXED_LABELS = TERMINAL_PROJECT_INFO_FIELDS

const SUMMARY_LEGACY_LABELS = ['Project Leader', 'Gender', 'Address', 'Email']

/**
 * Normalize summary rows to the fixed details table; legacy split rows ("Project Leader" /
 * "Gender", "Address" / "Email") are folded into combined rows. Unknown rows are preserved.
 * Edits apply only to the report copy, never the original project record.
 */
function normalizeSummaryRows(sourceRows) {
  const stored = listOf(sourceRows).map((row) => normalizeRow(row, TERMINAL_SUMMARY_ROW_FIELDS))
  const at = (label) => {
    const wanted = label.toLowerCase()
    const found = stored.find((row) => row.label.trim().toLowerCase() === wanted)
    return found ? found.detail : ''
  }
  const values = {
    'Program Title': at('Program Title'),
    'Project Title': at('Project Title'),
    'Project Leader/Gender':
      at('Project Leader/Gender') || joinedValue(at('Project Leader'), at('Gender')),
    'Agency': at('Agency'),
    'Address/Email': at('Address/Email') || joinedValue(at('Address'), at('Email')),
    'Cooperating Agency': at('Cooperating Agency'),
    'Base Station': at('Base Station'),
    'Area Covered': at('Area Covered'),
    'Data Collection': at('Data Collection'),
    'Production Comparison': at('Production Comparison'),
  }
  const fixed = SUMMARY_FIXED_LABELS.map((label) => ({ label, detail: values[label] }))
  const consumed = new Set(
    [...SUMMARY_FIXED_LABELS, ...SUMMARY_LEGACY_LABELS].map((label) => label.toLowerCase()),
  )
  const extras = stored.filter((row) => row.label && !consumed.has(row.label.trim().toLowerCase()))
  return [...fixed, ...extras]
}

export function terminalSummaryRows(rows) {
  return normalizeSummaryRows(rows)
}

/**
 * Money format "PHP 1,234.00"; values naming a currency or non-numeric values stay as-is.
 */
export function formatPhpAmount(value) {
  const raw = text(value).trim()
  if (raw === '') return ''
  if (/php/i.test(raw)) return raw
  const number = Number(raw.replace(/,/g, ''))
  if (Number.isFinite(number)) {
    return (
      'PHP ' + number.toLocaleString('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
    )
  }
  return raw
}

export function abstractWordCount(value) {
  const trimmed = text(value).trim()
  return trimmed === '' ? 0 : trimmed.split(/\s+/).length
}

/** Paragraphs as printed: blank lines split, single line breaks kept within a paragraph. */
export function textParagraphs(value) {
  return text(value)
    .split(/\n\s*\n/)
    .map((paragraph) => paragraph.trim())
    .filter((paragraph) => paragraph !== '')
}

/**
 * Project-team members split on line breaks only (never spaces/commas, so "Last, First"
 * stays one member); blank lines skipped.
 */
export function projectTeamMembers(value) {
  return text(value)
    .split(/\r\n|\r|\n/)
    .map((line) => line.trim())
    .filter((line) => line !== '')
}

/**
 * Mirrors the backend submission gate: title, abstract, introduction and results/discussion
 * are required; everything else is optional.
 */
export function hasTerminalReportContent(report) {
  return (
    hasText(report?.projectTitle) &&
    hasText(report?.abstractText) &&
    sectionHasText(report?.introduction) &&
    sectionHasText(report?.resultsAndDiscussion)
  )
}

/** True when the report holds anything; used to offer the document view for drafts. */
export function hasAnyTerminalContent(report) {
  if (!report || typeof report !== 'object') return false
  return Object.entries(report).some(([key, value]) => {
    if (key === 'summaryRows') return listOf(value).some(summaryRowHasValue)
    if (Array.isArray(value)) return listOf(value).some(rowHasContent)
    if (value && typeof value === 'object') {
      return sectionHasText(value) || listOf(value.tables).some(tableHasContent)
    }
    return hasText(value)
  })
}


/**
 * Field-keyed errors plus a one-line summary. `forSubmission` applies required core sections
 * and the one-page abstract limit; drafts may be saved incomplete, and the abstract counter
 * is always available.
 */
export function terminalReportValidation(report, { forSubmission = false } = {}) {
  const errors = {}
  if (!forSubmission) {
    return { errors, summary: '' }
  }

  if (!hasText(report?.projectTitle)) {
    errors.projectTitle = 'Project Title is required.'
  }
  for (const field of TERMINAL_NARRATIVE_FIELDS) {
    if (field.required && !hasText(report?.[field.key])) {
      errors[field.key] = `${field.label.replace(/^[A-Z\s/]+/, (match) => match.trim())} is required.`
    }
  }
  for (const section of TERMINAL_BODY_SECTIONS) {
    if (section.kind !== 'text') continue
    if (!section.required) continue
    if (!sectionHasText(report?.[section.key])) {
      errors[section.key] = `Section ${section.number} (${section.title}) is required.`
    }
  }
  const words = abstractWordCount(report?.abstractText)
  if (words > MAX_ABSTRACT_WORDS) {
    errors.abstractText = `The abstract must not exceed ${MAX_ABSTRACT_WORDS} words (currently ${words} words). Please shorten it before submitting.`
  }

  return {
    errors,
    summary: Object.keys(errors).length
      ? 'Please complete the required sections before submitting the Terminal Report.'
      : '',
  }
}

/** Form step owning a field/section, so blocked submission opens the right step. */
export function terminalSectionOf(key) {
  for (const section of TERMINAL_SECTIONS) {
    if (section.key === key) return key
    if (section.sheets.includes(key)) return section.key
  }
  if (TERMINAL_COVER_FIELDS.some((field) => field.key === key)) return 'cover'
  if (TERMINAL_NARRATIVE_FIELDS.some((field) => field.key === key)) return 'preliminary'
  if (TERMINAL_FINANCIAL_FIELDS.some((field) => field.key === key)) return 'summary'
  if (TERMINAL_LISTS.some((list) => list.key === key)) return 'contents'
  return null
}

/**
 * Required cover values; the RPIS-prefilled project title alone is not enough for completion.
 */
function requiredCoverFields() {
  return TERMINAL_COVER_FIELDS.filter((field) => field.required)
}

function requiredNarrativeFields() {
  return TERMINAL_NARRATIVE_FIELDS.filter((field) => field.required)
}

/**
 * Summary rows only the proponent can fill, so prefilled project-record rows alone do not
 * count as complete.
 */
const SUMMARY_ENTERED_LABELS = new Set([
  'Base Station',
  'Area Covered',
  'Data Collection',
  'Production Comparison',
])

function summaryHasOwnContent(report) {
  return (
    TERMINAL_FINANCIAL_FIELDS.some((field) => hasText(report[field.key])) ||
    listOf(report.summaryObjectives).some(rowHasContent) ||
    listOf(report.summaryRows).some(
      (row) => SUMMARY_ENTERED_LABELS.has(text(row?.label).trim()) && summaryRowHasValue(row)
    ) ||
    hasText(report.summaryAccomplishmentsTitle)
  )
}

/**
 * True when a step has every required part and passes validation. Prefilled project-record
 * values alone never count; optional entries never block completion.
 */
export function terminalSectionFilled(report, sectionKey) {
  if (!report) return false
  const section = TERMINAL_SECTIONS.find((entry) => entry.key === sectionKey)
  if (!section) return false

  return section.sheets.some((sheet) => {
    if (sheet === 'cover') {
      // All required cover values including manually entered Project Team; prefilled title is not enough.
      return requiredCoverFields().every((field) => hasText(report[field.key]))
    }
    if (sheet === 'summary') {
      return summaryHasOwnContent(report)
    }
    if (sheet === 'acknowledgment' || sheet === 'abstract') {
      // Abstract required; keywords and acknowledgment optional.
      const required = requiredNarrativeFields()
      return required.length > 0 && required.every((field) => hasText(report[field.key]))
    }
    if (sheet === 'contents') {
      return listOf(report.tableOfContents).some(rowHasContent)
    }
    if (TERMINAL_LISTS.some((list) => list.key === sheet)) {
      return listOf(report[sheet]).some(rowHasContent)
    }
    if (sheet === 'literatureCited') return listOf(report.literatureCited).some(rowHasContent)
    if (sheet === 'appendix') {
      return (
        listOf(report.appendices).some(rowHasContent) ||
        listOf(report.appendixTables).some(tableHasContent)
      )
    }
    const bodySection = TERMINAL_BODY_SECTIONS.find((entry) => entry.key === sheet)
    if (bodySection?.required) {
      // Required sections need text; a table alone does not satisfy validation.
      return sectionHasText(report[sheet])
    }
    const value = report[sheet]
    return sectionHasText(value) || listOf(value?.tables).some(tableHasContent)
  })
}

/**
 * One "Literature Cited" entry as a line from proponent-entered fields only (author, year,
 * title, edition, place, journal/publication, pages); missing parts are skipped.
 */
export function referenceLine(reference) {
  const author = text(reference?.author).trim()
  const year = text(reference?.year).trim()
  const parts = []
  if (author) parts.push(year ? `${author} (${year})` : author)
  else if (year) parts.push(`(${year})`)
  if (hasText(reference?.title)) parts.push(text(reference.title).trim())
  if (hasText(reference?.edition)) parts.push(text(reference.edition).trim())
  if (hasText(reference?.place)) parts.push(text(reference.place).trim())
  const journal = text(reference?.journal).trim()
  const pages = text(reference?.pages).trim()
  if (journal) parts.push(pages ? `${journal}, ${pages}` : journal)
  else if (pages) parts.push(pages)
  if (!parts.length) return ''
  const line = parts.join('. ')
  // Preserve proponent punctuation; add a period only when missing at line end.
  return line.endsWith('.') ? line : `${line}.`
}


/**
 * Body tables grouped by section with generated "Table 1", "Table 2", ... numbers from
 * document position (never stored).
 */
export function bodyTableNumbers(report) {
  const result = {}
  let number = 1
  for (const section of TERMINAL_BODY_SECTIONS) {
    if (section.kind !== 'text') continue
    const tables = listOf(report?.[section.key]?.tables).filter(tableHasContent)
    if (!tables.length) continue
    result[section.key] = tables.map((table) => ({ table, number: String(number++) }))
  }
  return result
}

export function appendixTableNumbers(report) {
  return listOf(report?.appendixTables)
    .filter(tableHasContent)
    .map((table, index) => ({ table, number: `A${index + 1}` }))
}

export function sectionSubsectionNumbers(section, sectionNumber) {
  return listOf(section?.subsections)
    .filter((subsection) => hasText(subsection?.text))
    .map((subsection, index) => ({
      subsection,
      number: `${sectionNumber}.${index + 1}`,
    }))
}

export function appendixNumbers(report) {
  return listOf(report?.appendices)
    .filter(rowHasContent)
    .map((appendix, index) => ({ appendix, number: index + 1 }))
}

