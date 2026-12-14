<template>
  <div class="tr-doc">
    <!-- The cover prints only the institutional letterhead, project title, authors
         (project team), document title and report date. Other project and submission details
         live on records RPIS already holds and are not repeated here. -->
    <TerminalReportSheet v-if="shows('cover')" cover :page-label="pageLabel('cover')">
      <p class="tr-cover-title">{{ model.projectTitle }}</p>
      <p v-if="coverTeamMembers.length" class="tr-cover-team">
        <span
          v-for="(member, index) in coverTeamMembers"
          :key="index"
          class="tr-team-member"
        >{{ member }}</span>
      </p>
      <p class="tr-cover-report">Terminal Report</p>
      <p v-if="model.submissionMonthYear" class="tr-cover-month">{{ model.submissionMonthYear }}</p>

      <!-- Project team is the one editable cover value, printed as authors; one name per line. -->
      <div v-if="!readonly" class="tr-cover-fields">
        <div v-for="field in coverInputFields" :key="field.key" class="tr-field">
          <span class="tr-field-label">
            {{ field.label }}<span v-if="field.required" class="tr-required">Required</span>
          </span>
          <textarea
            v-if="field.multiline"
            v-model="model[field.key]"
            class="tr-input tr-textarea"
            rows="4"
            :placeholder="field.hint"
            @blur="formatCoverField(field)"
          ></textarea>
          <input
            v-else
            v-model="model[field.key]"
            type="text"
            class="tr-input"
            :class="{ 'tr-input--error': errors[field.key] }"
            @blur="formatCoverField(field)"
          />
          <PersonNameHint v-if="field.personName" />
          <p v-if="errors[field.key]" class="tr-error">{{ errors[field.key] }}</p>
        </div>
      </div>
    </TerminalReportSheet>

    <TerminalReportSheet v-if="shows('summary')" :page-label="pageLabel('summary')">
      <h2 class="tr-front-heading">SUMMARY FOR THE TERMINAL REPORT</h2>

      <!-- Edits go to the report's own copy, never the original project record. -->
      <h3 class="tr-summary-heading">Project Information Details</h3>
      <table class="tr-grid tr-summary-table">
        <thead>
          <tr>
            <th>Field</th>
            <th>Details</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="row in projectInfoRows" :key="row.label">
            <th scope="row">{{ row.label }}</th>
            <td>
              <textarea
                v-if="!readonly && isLongSummaryRow(row.label)"
                v-model="row.detail"
                class="tr-input tr-textarea"
                rows="2"
              ></textarea>
              <input v-else-if="!readonly" v-model="row.detail" type="text" class="tr-input" />
              <span v-else>{{ row.detail || '—' }}</span>
            </td>
          </tr>
        </tbody>
      </table>

      <h3 class="tr-summary-heading">Major Accomplishments</h3>
      <TerminalReportEntries
        v-if="!readonly"
        v-model="model.summaryObjectives"
        :fields="TERMINAL_OBJECTIVE_FIELDS"
        entry-label="Objective"
        hint="One row per objective of the project and what was accomplished."
      />
      <table v-else-if="summaryObjectives.length" class="tr-grid tr-summary-table">
        <thead>
          <tr>
            <th v-for="field in TERMINAL_OBJECTIVE_FIELDS" :key="field.key">{{ field.label }}</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="(row, index) in summaryObjectives" :key="index">
            <td v-for="field in TERMINAL_OBJECTIVE_FIELDS" :key="field.key">{{ row[field.key] }}</td>
          </tr>
        </tbody>
      </table>
      <p v-else class="tr-paragraph tr-paragraph--flush tr-paragraph--empty">No objectives recorded.</p>

      <!-- Editable on the report's own copy, so the approved financial record is untouched. -->
      <h3 class="tr-summary-heading">Financial Information Details</h3>
      <table class="tr-grid tr-summary-table">
        <thead>
          <tr>
            <th>Field</th>
            <th>Details</th>
          </tr>
        </thead>
        <tbody>
          <tr>
            <th scope="row">Total Budget</th>
            <td>
              <input
                v-if="!readonly"
                v-model="model.summaryTotalBudget"
                type="text"
                inputmode="decimal"
                class="tr-input"
                placeholder="PHP 0.00"
              />
              <span v-else>{{ formatPhpAmount(model.summaryTotalBudget) || '—' }}</span>
            </td>
          </tr>
          <tr>
            <th scope="row">Source of Fund</th>
            <td>
              <input
                v-if="!readonly"
                v-model="model.summarySourceOfFunds"
                type="text"
                class="tr-input"
              />
              <span v-else>{{ model.summarySourceOfFunds || '—' }}</span>
            </td>
          </tr>
        </tbody>
      </table>
    </TerminalReportSheet>

    <TerminalReportSheet v-if="shows('acknowledgment')" :page-label="pageLabel('acknowledgment')">
      <h2 class="tr-front-heading">ACKNOWLEDGMENT</h2>
      <template v-if="readonly">
        <p
          v-for="(paragraph, index) in textParagraphs(model.acknowledgment)"
          :key="index"
          class="tr-paragraph"
        >
          {{ paragraph }}
        </p>
      </template>
      <div v-else class="tr-field">
        <textarea
          v-model="model.acknowledgment"
          class="tr-area"
          rows="10"
          placeholder="Key persons, institutions and other entities that contributed to the research."
        ></textarea>
      </div>
    </TerminalReportSheet>

    <TerminalReportSheet v-if="shows('abstract')" :page-label="pageLabel('abstract')">
      <h2 class="tr-front-heading">ABSTRACT</h2>
      <template v-if="readonly">
        <p
          v-for="(paragraph, index) in textParagraphs(model.abstractText)"
          :key="index"
          class="tr-paragraph"
        >
          {{ paragraph }}
        </p>
        <p v-if="model.keywords" class="tr-paragraph tr-keywords">
          <strong>Keywords:</strong> <em>{{ model.keywords }}</em>
        </p>
      </template>
      <template v-else>
        <div v-for="field in narrativeFields" :key="field.key" class="tr-field">
          <span class="tr-field-label">
            {{ field.label }}<span v-if="field.required" class="tr-required">Required</span>
          </span>
          <p v-if="field.hint" class="tr-hint">{{ field.hint }}</p>
          <textarea
            v-model="model[field.key]"
            class="tr-area"
            :class="{ 'tr-area--error': errors[field.key] }"
            :rows="field.key === 'abstractText' ? 12 : 5"
          ></textarea>
          <p
            v-if="field.maxWords"
            class="tr-counter"
            :class="{ 'tr-counter--over': abstractWords > field.maxWords }"
          >
            {{ abstractWords }} / {{ field.maxWords }} words
            <template v-if="abstractWords > field.maxWords">
              — shorten the abstract before submitting.
            </template>
          </p>
          <p v-if="errors[field.key]" class="tr-error">{{ errors[field.key] }}</p>
        </div>
      </template>
    </TerminalReportSheet>

    <TerminalReportSheet v-if="shows('contents')" :page-label="pageLabel('contents')">
      <h2 class="tr-front-heading">TABLE OF CONTENTS</h2>
      <TerminalReportEntries
        v-if="!readonly"
        v-model="model.tableOfContents"
        :fields="listOf('tableOfContents').fields"
        :entry-label="listOf('tableOfContents').entryLabel"
        :hint="listOf('tableOfContents').hint"
        :wide-fields="['label']"
      />
      <div v-else class="tr-list-entries">
        <div v-for="(row, index) in listRows('tableOfContents')" :key="index" class="tr-list-entry">
          <span class="tr-list-entry-text">{{ row.label }}</span>
          <span class="tr-list-leader" aria-hidden="true"></span>
          <span class="tr-list-page">{{ row.page }}</span>
        </div>
      </div>
    </TerminalReportSheet>

    <template v-for="list in TERMINAL_LISTS.slice(1)" :key="list.key">
      <TerminalReportSheet v-if="shows(list.key)" :page-label="pageLabel(list.key)">
        <h2 class="tr-front-heading">{{ list.label }}</h2>
        <template v-if="readonly">
          <div v-if="hasPageColumn(list)" class="tr-list-entries">
            <div v-for="(row, index) in listRows(list.key)" :key="index" class="tr-list-entry">
              <span class="tr-list-entry-text">{{ row.label }}</span>
              <span class="tr-list-leader" aria-hidden="true"></span>
              <span class="tr-list-page">{{ row.page }}</span>
            </div>
          </div>
          <TerminalReportEntries
            v-else
            :model-value="model[list.key]"
            :fields="list.fields"
            readonly
          />
        </template>
        <TerminalReportEntries
          v-else
          v-model="model[list.key]"
          :fields="list.fields"
          :entry-label="list.entryLabel"
          :optional="list.optional"
          :wide-fields="[list.fields[0].key]"
        />
      </TerminalReportSheet>
    </template>

    <template v-for="(section, index) in TERMINAL_BODY_SECTIONS" :key="section.key">
      <TerminalReportSheet v-if="shows(section.key)" :page-label="pageLabel(section.key)">
        <!-- The first body page repeats the report title, the project team and the
             affiliation, exactly as the official format does. -->
        <template v-if="index === 0">
          <p class="tr-body-title">{{ model.projectTitle }}</p>
          <p v-if="coverTeamMembers.length" class="tr-body-team">
            <span
              v-for="(member, index) in coverTeamMembers"
              :key="index"
              class="tr-team-member"
            >{{ member }}</span>
          </p>
          <p class="tr-body-affiliation">{{ letterhead.affiliation }}</p>
        </template>

        <h2 class="tr-section-heading">{{ section.number }}. {{ section.title }}</h2>

        <template v-if="section.kind === 'text'">
          <template v-if="readonly">
            <p
              v-for="(paragraph, paragraphIndex) in textParagraphs(model[section.key].text)"
              :key="paragraphIndex"
              class="tr-paragraph"
            >
              {{ paragraph }}
            </p>
            <template v-for="entry in subsectionNumbers(section)" :key="entry.number">
              <h3 class="tr-subsection-heading">{{ entry.number }} {{ entry.subsection.heading }}</h3>
              <p
                v-for="(paragraph, paragraphIndex) in textParagraphs(entry.subsection.text)"
                :key="paragraphIndex"
                class="tr-paragraph"
              >
                {{ paragraph }}
              </p>
            </template>
            <TerminalReportTables
              :model-value="model[section.key].tables"
              :numbered="tablesOf(section.key)"
              readonly
            />
          </template>

          <template v-else>
            <p class="tr-hint">{{ section.hint }}</p>
            <div class="tr-field">
              <span class="tr-field-label">Section text</span>
              <textarea
                v-model="model[section.key].text"
                class="tr-area"
                :class="{ 'tr-area--error': errors[section.key] }"
                rows="8"
                placeholder="Write the text of this section. Leave it empty when the section is written as subsections below."
              ></textarea>
              <p v-if="errors[section.key]" class="tr-error">{{ errors[section.key] }}</p>
            </div>
            <TerminalReportEntries
              v-model="model[section.key].subsections"
              :fields="TERMINAL_SUBSECTION_FIELDS"
              entry-label="Subsection"
              hint="Subsections are numbered automatically in the report (for example 3.1, 3.2)."
              :wide-fields="['text']"
            />
            <TerminalReportTables
              v-model="model[section.key].tables"
              hint="Tables are numbered automatically in the report (Table 1, Table 2, ...)."
            />
          </template>
        </template>

        <template v-else-if="section.kind === 'references'">
          <template v-if="readonly">
            <p v-for="(row, rowIndex) in referenceRows" :key="rowIndex" class="tr-reference">
              {{ referenceLine(row) }}
            </p>
          </template>
          <TerminalReportEntries
            v-else
            v-model="model.literatureCited"
            :fields="TERMINAL_REFERENCE_FIELDS"
            entry-label="Reference"
            :hint="section.hint"
            :wide-fields="['title']"
          />
        </template>

        <template v-else>
          <template v-if="readonly">
            <template v-for="entry in appendixNumbers(model)" :key="entry.number">
              <h3 class="tr-subsection-heading">
                Appendix {{ entry.number }}. {{ entry.appendix.title }}
              </h3>
              <p
                v-for="(paragraph, paragraphIndex) in textParagraphs(entry.appendix.text)"
                :key="paragraphIndex"
                class="tr-paragraph"
              >
                {{ paragraph }}
              </p>
            </template>
            <TerminalReportTables
              :model-value="model.appendixTables"
              :numbered="appendixTablesOf()"
              readonly
            />
          </template>
          <template v-else>
            <p class="tr-hint">{{ section.hint }}</p>
            <TerminalReportEntries
              v-model="model.appendices"
              :fields="TERMINAL_APPENDIX_FIELDS"
              entry-label="Appendix"
              :wide-fields="['text']"
            />
            <TerminalReportTables
              v-model="model.appendixTables"
              hint="Tables of the appendix are numbered automatically (Table A1, Table A2, ...)."
            />
          </template>
          <slot name="attachment" />
        </template>
      </TerminalReportSheet>
    </template>

  </div>
</template>

<script setup>
import { computed, watch } from 'vue'
// Terminal Report document styling; the print export inlines this same file, so the
// document on screen and the printed / PDF report stay identical.
import '@/assets/terminalReportDocument.css'
import PersonNameHint from '@/components/PersonNameHint.vue'
import TerminalReportEntries from '@/components/TerminalReportEntries.vue'
import TerminalReportSheet from '@/components/TerminalReportSheet.vue'
import TerminalReportTables from '@/components/TerminalReportTables.vue'
import {
  TERMINAL_APPENDIX_FIELDS,
  TERMINAL_BODY_KEYS,
  TERMINAL_BODY_SECTIONS,
  TERMINAL_COVER_INPUT_FIELDS,
  TERMINAL_LETTERHEAD,
  TERMINAL_LISTS,
  TERMINAL_NARRATIVE_FIELDS,
  TERMINAL_OBJECTIVE_FIELDS,
  TERMINAL_PROJECT_INFO_FIELDS,
  TERMINAL_REFERENCE_FIELDS,
  TERMINAL_SECTIONS,
  TERMINAL_SUBSECTION_FIELDS,
  abstractWordCount,
  appendixNumbers,
  appendixTableNumbers,
  bodyTableNumbers,
  formatPhpAmount,
  normalizeTerminalReport,
  projectTeamMembers,
  referenceLine,
  sectionHasText,
  sectionSubsectionNumbers,
  terminalSummaryRows,
  textParagraphs,
} from '@/utils/terminalReport'
import { formatPersonName, formatPersonNameLines } from '@/utils/personName'

/**
 * The structured Terminal Report (reporting stage 4), following the official format plus
 * the additional RPIS sections 8-10. Proponents complete it one step at a time; the reviewer,
 * review step and document viewer render it read-only. Data is bound with v-model and
 * persisted only through the existing terminal reporting workflow.
 */
const model = defineModel({ type: Object, default: () => normalizeTerminalReport(null) })

const props = defineProps({
  readonly: { type: Boolean, default: false },
  /** Step being edited; null renders the whole document (review step and viewer). */
  section: { type: String, default: null },
  /** Field errors keyed by field name (see terminalReportValidation). */
  errors: { type: Object, default: () => ({}) },
})

const ROMAN = ['i', 'ii', 'iii', 'iv', 'v', 'vi', 'vii', 'viii', 'ix', 'x', 'xi', 'xii']
const FRONT_SHEETS = [
  'summary',
  'acknowledgment',
  'abstract',
  'contents',
  ...TERMINAL_LISTS.slice(1).map((list) => list.key),
]
const SHEET_KEYS = ['cover', ...FRONT_SHEETS, ...TERMINAL_BODY_KEYS]

const letterhead = TERMINAL_LETTERHEAD
/** Abstract-sheet narrative fields; acknowledgment is edited in its own sheet. */
const narrativeFields = TERMINAL_NARRATIVE_FIELDS.filter((field) => field.key !== 'acknowledgment')
const coverInputFields = TERMINAL_COVER_INPUT_FIELDS

/**
 * Formats a cover field on blur. Project Team holds one name per line, so each line uses
 * the single-name rule; non-name fields are untouched.
 */
function formatCoverField(field) {
  if (!field.personName) return
  model.value[field.key] = field.multiline
    ? formatPersonNameLines(model.value[field.key])
    : formatPersonName(model.value[field.key])
}

function hasText(value) {
  return String(value ?? '').trim() !== ''
}

function hasAnyField(row, fields) {
  return fields.some((field) => hasText(row?.[field.key]))
}

const abstractWords = computed(() => abstractWordCount(model.value?.abstractText))

const coverTeamMembers = computed(() => projectTeamMembers(model.value?.projectTeam))

/** Rows edited in a text area instead of a single line. */
const SUMMARY_LONG_ROWS = new Set(['Project Title', 'Agency', 'Area Covered', 'Production Comparison'])

function isLongSummaryRow(label) {
  return SUMMARY_LONG_ROWS.has(label)
}

/** Summary rows are the report's own copies, never the original project record. */
const projectInfoRows = computed(() => {
  const rows = model.value?.summaryRows || []
  return TERMINAL_PROJECT_INFO_FIELDS.map(
    (label) => rows.find((row) => row.label === label) || { label, detail: '' }
  )
})

const summaryObjectives = computed(() =>
  (model.value?.summaryObjectives || []).filter((row) => hasAnyField(row, TERMINAL_OBJECTIVE_FIELDS))
)

const referenceRows = computed(() =>
  (model.value?.literatureCited || []).filter((row) => hasAnyField(row, TERMINAL_REFERENCE_FIELDS))
)

function listOf(key) {
  return TERMINAL_LISTS.find((list) => list.key === key)
}

function listRows(key) {
  const list = listOf(key)
  if (!list) return []
  return (model.value?.[key] || []).filter((row) => hasAnyField(row, list.fields))
}

function hasPageColumn(list) {
  return list.fields.some((field) => field.key === 'page')
}

function sectionOf(key) {
  return TERMINAL_BODY_SECTIONS.find((section) => section.key === key)
}

function subsectionNumbers(section) {
  return sectionSubsectionNumbers(model.value?.[section.key], section.number)
}

function tablesOf(sectionKey) {
  return bodyTableNumbers(model.value)[sectionKey] || []
}

function appendixTablesOf() {
  return appendixTableNumbers(model.value)
}

function sheetHasContent(key) {
  const current = model.value
  if (key === 'cover') return true
  if (key === 'summary') {
    return (
      (current.summaryRows || []).some((row) => hasText(row.detail)) ||
      summaryObjectives.value.length > 0 ||
      hasText(current.summaryTotalBudget) ||
      hasText(current.summarySourceOfFunds) ||
      hasText(current.summaryAccomplishmentsTitle)
    )
  }
  if (key === 'acknowledgment') return hasText(current.acknowledgment)
  if (key === 'abstract') return hasText(current.abstractText) || hasText(current.keywords)
  if (key === 'contents') return listRows('tableOfContents').length > 0
  if (TERMINAL_LISTS.some((list) => list.key === key)) return listRows(key).length > 0
  if (key === 'literatureCited') return referenceRows.value.length > 0
  if (key === 'appendix') {
    return appendixNumbers(current).length > 0 || appendixTablesOf().length > 0
  }
  return sectionHasText(current[key]) || tablesOf(key).length > 0
}

/**
 * Editing shows only the current step's sheets; read-only shows only sheets with content,
 * matching the printed document.
 */
function shows(key) {
  if (props.section) {
    const step = TERMINAL_SECTIONS.find((entry) => entry.key === props.section)
    return !!step && step.sheets.includes(key)
  }
  return !props.readonly || sheetHasContent(key)
}

const visibleSheets = computed(() => SHEET_KEYS.filter((key) => shows(key)))

/** Lowercase Roman for front matter, Arabic for body; the cover has no page number. */
function pageLabel(key) {
  if (key === 'cover') return ''
  const visible = visibleSheets.value
  const front = FRONT_SHEETS.filter((sheet) => visible.includes(sheet))
  const frontIndex = front.indexOf(key)
  if (frontIndex >= 0) return ROMAN[frontIndex] || String(frontIndex + 1)
  const body = TERMINAL_BODY_KEYS.filter((sheet) => visible.includes(sheet))
  const bodyIndex = body.indexOf(key)
  return bodyIndex >= 0 ? String(bodyIndex + 1) : ''
}

// Keep the bound object structurally valid without discarding entered data.
function normalizeModel() {
  const current = model.value
  if (!current) return
  const shape = normalizeTerminalReport(current)
  // Ensure summary rows exist on the report's own copy so edits persist with terminal_report_json.
  if (Array.isArray(current.summaryRows)) {
    current.summaryRows = terminalSummaryRows(current.summaryRows)
  }
  for (const [key, value] of Object.entries(shape)) {
    if (Array.isArray(value)) {
      if (!Array.isArray(current[key])) current[key] = value
    } else if (value && typeof value === 'object') {
      if (!current[key] || typeof current[key] !== 'object') current[key] = value
    } else if (typeof current[key] !== 'string') {
      current[key] = value
    }
  }
}

watch(model, normalizeModel, { immediate: true })
</script>
