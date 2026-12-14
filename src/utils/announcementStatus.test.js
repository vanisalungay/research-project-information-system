/**
 * Status label and tone for a Call for Proposal: Open green, Scheduled blue, Draft/Closed
 * gray; a label is always available so status never depends on colour alone.
 */
import test from 'node:test'
import assert from 'node:assert/strict'

import {
  announcementStatus,
  announcementStatusLabel,
  announcementStatusTone,
} from './announcementStatus.js'

test('the status codes a notification carries map to a label and a tone', () => {
  assert.equal(announcementStatusLabel('OPEN'), 'Open')
  assert.equal(announcementStatusTone('OPEN'), 'is-approved')

  assert.equal(announcementStatusLabel('CLOSED'), 'Closed')
  assert.equal(announcementStatusTone('CLOSED'), 'is-gray')

  assert.equal(announcementStatusLabel('SCHEDULED'), 'Scheduled')
  assert.equal(announcementStatusTone('SCHEDULED'), 'is-blue')

  assert.equal(announcementStatusLabel('DRAFT'), 'Draft')
  assert.equal(announcementStatusTone('DRAFT'), 'is-gray')
})

test('the labels the status helper returns map to the same badge', () => {
  const call = { status: 'ACTIVE', startDate: '2026-10-01', endDate: '2026-11-15' }
  const label = announcementStatus(call, '2026-10-10')

  assert.equal(label, 'Open')
  assert.equal(announcementStatusLabel(label), 'Open')
  assert.equal(announcementStatusTone(label), 'is-approved')
})

test('open is green, closed is gray and scheduled is blue', () => {
  assert.deepEqual(
    [
      announcementStatusTone(
        announcementStatus(
          { status: 'ACTIVE', startDate: '2026-10-01', endDate: '2026-11-15' },
          '2026-10-10',
        ),
      ),
      announcementStatusTone(
        announcementStatus(
          { status: 'CLOSED', startDate: '2026-10-01', endDate: '2026-11-15' },
          '2026-10-10',
        ),
      ),
      announcementStatusTone(
        announcementStatus(
          { status: 'ACTIVE', startDate: '2026-12-01', endDate: '2026-12-20' },
          '2026-10-10',
        ),
      ),
    ],
    ['is-approved', 'is-gray', 'is-blue'],
  )
})

test('an unknown or missing status has no label and no tone', () => {
  assert.equal(announcementStatusLabel(null), '')
  assert.equal(announcementStatusLabel(undefined), '')
  assert.equal(announcementStatusLabel(''), '')
  assert.equal(announcementStatusTone(null), '')
  assert.equal(announcementStatusTone('PENDING'), '')
})
