/**
 * budgetTemplate.test.js
 * ---------------------------------------------------------------------------
 * Covers the Line-Item Budget template of the Create Proposal form (section 25):
 * the exact instruction the proponent must see, the label of the button that
 * opens the viewer, and the fact that the template is now read from the
 * backend - never from a static file shipped with the frontend - so replacing it
 * needs no rebuild or redeploy.
 *
 * Run with: npm test
 */
import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'

import {
  LINE_ITEM_BUDGET_INSTRUCTION,
  LINE_ITEM_BUDGET_TEMPLATE_BUTTON_LABEL,
  LINE_ITEM_BUDGET_TEMPLATE_FALLBACK_FILE_NAME,
  LINE_ITEM_BUDGET_TEMPLATE_TITLE,
} from './budgetTemplate.js'

const read = (path) => readFileSync(fileURLToPath(new URL(path, import.meta.url)), 'utf8')

test('the instruction tells the proponent to follow the official template', () => {
  assert.equal(
    LINE_ITEM_BUDGET_INSTRUCTION,
    'Please use and follow the official Line-Item Budget Template provided above when preparing your proposed budget. Once completed, upload your filled-out budget file below.',
  )
})

test('the template is opened with the "View Line-Item Budget Template" button', () => {
  assert.equal(LINE_ITEM_BUDGET_TEMPLATE_BUTTON_LABEL, 'View Line-Item Budget Template')
  assert.equal(LINE_ITEM_BUDGET_TEMPLATE_TITLE, 'Line-Item Budget Template')
})

test('the template is read from the backend, never from a file shipped with the frontend', () => {
  const source = read('./budgetTemplate.js')
  assert.ok(
    !source.includes('/templates/'),
    'no static template URL may remain in budgetTemplate.js',
  )
  assert.ok(
    !source.includes('LINE_ITEM_BUDGET_TEMPLATE_URL'),
    'the static URL constant must be gone',
  )
  // The only name kept is a fallback for when the backend metadata cannot be read.
  assert.equal(LINE_ITEM_BUDGET_TEMPLATE_FALLBACK_FILE_NAME, 'Line-Item Budget Template.pdf')

  const modal = read('../components/LineItemBudgetTemplateModal.vue')
  assert.ok(
    modal.includes('fetchDocumentTemplateBlob(DOCUMENT_TEMPLATE_TYPE.LIB'),
    'the viewer must fetch the active template through the document-template API',
  )

  const form = read('../views/Proponent/ProponentSubmitProp.vue')
  assert.ok(
    !form.includes('LINE_ITEM_BUDGET_TEMPLATE_URL'),
    'the Create Proposal form must not open a static template URL',
  )
})

test('an active record whose file is missing is a retrieval error, not the empty state', () => {
  // Situation C: the backend reports activeVersion plus activeFileMissing. The
  // viewer must name the missing file and point to the administrator, never render
  // "No active template available." while a version is still recorded as active.
  const viewer = read('../components/LineItemBudgetTemplateModal.vue')
  assert.ok(viewer.includes('activeFileMissing'), 'the viewer reads the missing-file flag')
  assert.match(viewer, /File missing on server/, 'the header reports the missing file')
  assert.match(viewer, /Contact the RPS Administrator/, 'the proponent is told who can fix it')
  assert.ok(
    viewer.includes('v-else-if="!activeVersion"'),
    'the empty state is still reserved for a scope with no active version at all',
  )

  // The manager's modal keeps Replace available and says how to recover.
  const manager = read('../components/DocumentTemplateModal.vue')
  assert.ok(manager.includes('activeFileMissing'))
  assert.match(manager, /File missing on server/)
  assert.match(manager, /Replace the template to restore it/)

  // The administrator's Line-Item Budget card shows the same retrieval error.
  const card = read('../views/Admin/PriorityAgendas.vue')
  assert.ok(card.includes('libFileMissing'))
  assert.match(card, /template file is missing from the server/)
})
