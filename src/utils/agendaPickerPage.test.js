/**
 * Source-text guard for the agenda picker wiring in PriorityAgendas.vue: options must be
 * derived from API data (never a static list), and the surrounding workflows stay intact.
 */
import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'

const read = (path) => readFileSync(fileURLToPath(new URL(path, import.meta.url)), 'utf8')

const PAGE = read('../views/Admin/PriorityAgendas.vue')
const PICKER = read('../components/AgendaPicker.vue')

test('the Add Agenda modal offers the picker, fed from the records the API returned', () => {
  assert.ok(PAGE.includes("import AgendaPicker from '@/components/AgendaPicker.vue'"))
  assert.ok(PAGE.includes(':agendas="agendaOptions"'), 'the options come from the loaded sets')
  assert.ok(PAGE.includes('agendaCatalogue(sets.value)'), 'built from the API data, not a literal')

  // The options must be derived, never a hard-coded list. (The page's own input
  // placeholder "e.g., DAGAT Program" is only a hint, not an option.)
  assert.ok(!/agendaOptions\s*=\s*\[/.test(PAGE), 'the options are never a literal list')
  for (const file of [['page', PAGE], ['picker', PICKER]]) {
    assert.ok(
      !/name:\s*'(DAGAT|PUNLA|KALIKASAN|TANGLAW)/.test(file[1]),
      'the ' + file[0] + ' must not contain hard-coded agenda records',
    )
  }
})

test('the picker is offered only while creating an agenda', () => {
  assert.ok(
    PAGE.includes('v-if="!editingItemId"'),
    'an existing agenda is edited in place, and its stable key can never change',
  )
})

test('selecting an existing agenda only prefills the form, through the shared rules', () => {
  assert.ok(PAGE.includes('agendaPrefill(record'), 'the prefill rule is shared, not reimplemented')
  assert.ok(PAGE.includes('frameworkKeys(sets.value, itemForm.value.setId)'))
  assert.ok(PICKER.includes('searchAgendas'), 'the search rule is shared, not reimplemented')
  assert.ok(PICKER.includes('createAgendaLabel'), 'the create action names what it creates')
})

test('the existing create, edit, activate and toggle workflows are untouched', () => {
  for (const kept of [
    "api.get('/api/priority-agendas/sets')",
    "api.post('/api/priority-agendas/sets', payload)",
    '/api/priority-agendas/sets/',
    '/api/priority-agendas/items/',
    'Agenda name is required.',
    'Agenda Added',
    'Agenda Updated',
  ]) {
    assert.ok(PAGE.includes(kept), kept + ' must still be part of the page')
  }
})

test('the picker itself never calls the API', () => {
  assert.ok(!/api\.(get|post|put|delete)/.test(PICKER), 'the picker only searches and emits')
})
