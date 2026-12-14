/**
 * Validation and payload rules of the ORPS Call for Proposal modal: creates require a name;
 * updates never do and never send restricted fields; the submission window rules are shared.
 */
import test from 'node:test'
import assert from 'node:assert/strict'

import {
  ANNOUNCEMENT_UPDATE_FIELDS,
  announcementCreatePayload,
  announcementFormError,
  announcementUpdatePayload,
} from './announcementForm.js'

/** Agenda keys of the active framework, now master data passed in by the caller. */
const AGENDA_KEYS = ['dagat', 'punla', 'kalikasan', 'negosyo', 'tanglaw']

/** The state of the modal when an existing call is being updated. */
const updateForm = {
  name: 'FY 2026 - 1st Call for Proposals',
  startDate: '2026-10-01',
  endDate: '2026-10-31',
  status: 'ACTIVE',
  priorityAgendas: ['dagat'],
  reminderIds: ['research-plan'],
  additionalAnnouncement: 'Original body.',
}

test('a new call still requires an announcement name', () => {
  const form = { ...updateForm, name: '' }

  assert.equal(announcementFormError(form, { isEditing: false }), 'Announcement name is required.')
  assert.equal(
    announcementFormError({ ...form, name: '   ' }, { isEditing: false }),
    'Announcement name is required.',
  )
  assert.equal(
    announcementFormError({ ...form, name: undefined }, { isEditing: false }),
    'Announcement name is required.',
  )
  assert.equal(announcementFormError(updateForm, { isEditing: false }), '')
})

test('updating an existing call never requires the announcement name', () => {
  for (const name of ['', '   ', undefined, null, 0]) {
    assert.equal(
      announcementFormError({ ...updateForm, name }, { isEditing: true }),
      '',
      `an update must not ask for the name (${String(name)})`,
    )
  }
  // The default (no options) is the create rule.
  assert.equal(announcementFormError({ ...updateForm, name: '' }), 'Announcement name is required.')
})

test('the submission window rules are the same for both flows', () => {
  assert.equal(
    announcementFormError({ ...updateForm, startDate: '' }, { isEditing: true }),
    'Start date and end date are required.',
  )
  assert.equal(
    announcementFormError({ ...updateForm, endDate: undefined }, { isEditing: true }),
    'Start date and end date are required.',
  )
  assert.equal(
    announcementFormError(
      { ...updateForm, startDate: '2026-10-31', endDate: '2026-10-01' },
      { isEditing: true },
    ),
    'End date cannot be earlier than the start date.',
  )
  assert.equal(announcementFormError(updateForm, { isEditing: true }), '')
})

test('an update payload carries the submission window, the status and the funding program', () => {
  const payload = announcementUpdatePayload(updateForm)

  assert.deepEqual(payload, {
    startDate: '2026-10-01',
    endDate: '2026-10-31',
    status: 'ACTIVE',
    // The funding program decides which official endorsement letter the call may use,
    // so it is part of the allow-list of an update as well.
    fundingProgram: 'IFP',
  })
  assert.deepEqual(Object.keys(payload).sort(), [...ANNOUNCEMENT_UPDATE_FIELDS].sort())
})

test('an update payload can never replace a restricted field', () => {
  const payload = announcementUpdatePayload({
    ...updateForm,
    name: '',
    priorityAgendas: [],
    reminderIds: [],
    additionalAnnouncement: '',
    updateExplanation: 'Should never be sent.',
  })

  for (const field of [
    'name',
    'priorityAgendas',
    'reminderIds',
    'additionalAnnouncement',
    'updateExplanation',
  ]) {
    assert.equal(Object.prototype.hasOwnProperty.call(payload, field), false, field)
  }
})

test('a create payload carries the complete announcement', () => {
  const payload = announcementCreatePayload(updateForm, AGENDA_KEYS)

  assert.deepEqual(payload, {
    name: 'FY 2026 - 1st Call for Proposals',
    startDate: '2026-10-01',
    endDate: '2026-10-31',
    status: 'ACTIVE',
    priorityAgendas: ['dagat'],
    reminderIds: ['research-plan'],
    additionalAnnouncement: 'Original body.',
    // The funding program (call type) of the call; IFP is the only program whose
    // official endorsement letter exists, so it is the default.
    fundingProgram: 'IFP',
  })
})

test('a create payload trims the name and normalises the selections', () => {
  const payload = announcementCreatePayload(
    {
      name: '  Trimmed Call  ',
      startDate: '2026-10-01',
      endDate: '2026-10-31',
      status: 'ACTIVE',
      priorityAgendas: ['DAGAT', 'dagat', 'not-a-program'],
      reminderIds: ['COLLABORATION', 'bogus-reminder'],
      additionalAnnouncement: '  Body.  ',
    },
    AGENDA_KEYS,
  )

  assert.equal(payload.name, 'Trimmed Call')
  assert.deepEqual(payload.priorityAgendas, ['dagat'])
  assert.deepEqual(payload.reminderIds, ['collaboration'])
  assert.equal(payload.additionalAnnouncement, 'Body.')
})

test('a create payload keeps only the agendas of the active framework', () => {
  // An agenda the administrator has not configured (or has deactivated) is dropped,
  // never silently persisted on a new call.
  const payload = announcementCreatePayload(
    { ...updateForm, priorityAgendas: ['dagat', 'blue-economy'] },
    ['blue-economy'],
  )

  assert.deepEqual(payload.priorityAgendas, ['blue-economy'])

  // Without the master data loaded yet, nothing is accepted rather than everything.
  assert.deepEqual(announcementCreatePayload(updateForm).priorityAgendas, [])
})

test('a missing form state is handled without throwing', () => {
  assert.equal(
    announcementFormError(null, { isEditing: true }),
    'Start date and end date are required.',
  )
  assert.equal(
    announcementFormError(undefined, { isEditing: false }),
    'Announcement name is required.',
  )
  assert.deepEqual(announcementUpdatePayload(null), {
    startDate: undefined,
    endDate: undefined,
    status: undefined,
    fundingProgram: 'IFP',
  })
})
