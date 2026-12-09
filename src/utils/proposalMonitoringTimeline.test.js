/**
 * proposalMonitoringTimeline.test.js
 * ---------------------------------------------------------------------------
 * The monitoring timeline must follow the real PRIS trail:
 *
 *   Proponent -> ORPS -> OVCRIGE -> REC -> OVCRIGE -> OVCAF -> OC
 *
 * OVCRIGE occurs twice and each occurrence is its own stage. A return or
 * rejection marks the exact office and occurrence that stopped the proposal and
 * never pretends the proposal is still in Draft. A resubmission restarts the
 * cycle at ORPS without erasing the earlier return.
 *
 * Run with: npm test
 */
import test from 'node:test'
import assert from 'node:assert/strict'

import { buildMonitoringTimeline } from './proposalMonitoringTimeline.js'

const proposal = (extra = {}) => ({
  status: 'DRAFT',
  needsBudget: true,
  ...extra,
})

const row = (id, fromStatus, toStatus, changedAt, extra = {}) => ({
  id,
  fromStatus,
  toStatus,
  changedAt,
  source: 'APPLICATION',
  ...extra,
})

const states = (timeline) => timeline.stages.map((stage) => stage.state)
const keys = (timeline) => timeline.stages.map((stage) => stage.key)
const stage = (timeline, key) => timeline.stages.find((entry) => entry.key === key)

test('renders the corrected trail with OVCRIGE twice, OC last and no Dean stage', () => {
  const timeline = buildMonitoringTimeline(proposal())

  assert.deepEqual(keys(timeline), [
    'DRAFT',
    'ORPS_REVIEW',
    'OVCRIGE_REVIEW',
    'REC_REVIEW',
    'OVCRIGE_FINAL',
    'OVCAF_APPROVAL',
    'OC_APPROVAL',
    'IMPLEMENTATION',
    'MONITORING',
    'COMPLETED',
  ])
  assert.equal(stage(timeline, 'ORPS_REVIEW').label, 'ORPS Review')
  assert.equal(stage(timeline, 'OVCRIGE_REVIEW').label, 'OVCRIGE Review')
  assert.equal(stage(timeline, 'REC_REVIEW').label, 'Under Review by REC')
  assert.equal(stage(timeline, 'OVCRIGE_FINAL').label, 'OVCRIGE Final Review')
  assert.equal(stage(timeline, 'OVCAF_APPROVAL').label, 'For OVCAF Approval')
  assert.equal(stage(timeline, 'OC_APPROVAL').label, 'For OC Approval')
  assert.equal(stage(timeline, 'IMPLEMENTATION').label, 'Implementation Approved')
  assert.equal(stage(timeline, 'MONITORING').label, 'Project Monitoring and Reporting')
  assert.equal(stage(timeline, 'COMPLETED').label, 'Completed')
})

test('the two OVCRIGE occurrences are separate stages with distinct labels', () => {
  const timeline = buildMonitoringTimeline(proposal())

  assert.equal(
    timeline.stages.filter((entry) => entry.key.startsWith('OVCRIGE')).length,
    2,
  )
  assert.notEqual(stage(timeline, 'OVCRIGE_REVIEW').label, stage(timeline, 'OVCRIGE_FINAL').label)
})

test('Draft is the only stage that is 0% complete', () => {
  const timeline = buildMonitoringTimeline(proposal())

  assert.equal(timeline.progress, 0)
  assert.deepEqual(states(timeline), [
    'current',
    'pending',
    'pending',
    'pending',
    'pending',
    'pending',
    'pending',
    'pending',
    'pending',
    'pending',
  ])
  assert.equal(timeline.blocked, null)
  assert.equal(timeline.lastReturn, null)
})

test('each stored status advances to its real stage in the corrected order', () => {
  const expected = [
    ['FOR_REVIEW', 'ORPS_REVIEW', 11],
    ['SUBMITTED', 'ORPS_REVIEW', 11],
    ['ENDORSED', 'OVCRIGE_REVIEW', 22],
    ['UNDER_REVIEW', 'REC_REVIEW', 33],
    ['REC_APPROVED', 'OVCRIGE_FINAL', 44],
    ['OVC_APPROVED', 'OVCRIGE_FINAL', 44],
    ['FOR_OVCAF_APPROVAL', 'OVCAF_APPROVAL', 56],
    ['FOR_OC_APPROVAL', 'OC_APPROVAL', 67],
    ['READY_FOR_RELEASE', 'IMPLEMENTATION', 78],
    ['APPROVED', 'MONITORING', 89],
    ['COMPLETED', 'COMPLETED', 100],
  ]

  for (const [status, key, progress] of expected) {
    const timeline = buildMonitoringTimeline(proposal({ status }))
    assert.equal(stage(timeline, key).state === 'pending', false, `${status} -> ${key}`)
    assert.equal(timeline.progress, progress, `${status} -> ${progress}%`)
  }
})

test('ORPS marks Draft completed and ORPS current', () => {
  const timeline = buildMonitoringTimeline(proposal({ status: 'FOR_REVIEW' }))

  assert.equal(stage(timeline, 'DRAFT').state, 'completed')
  assert.equal(stage(timeline, 'ORPS_REVIEW').state, 'current')
  assert.equal(stage(timeline, 'OVCRIGE_REVIEW').state, 'pending')
})

test('after REC the proposal is at the second OVCRIGE occurrence', () => {
  const approved = buildMonitoringTimeline(proposal({ status: 'REC_APPROVED' }))

  assert.equal(stage(approved, 'OVCRIGE_REVIEW').state, 'completed')
  assert.equal(stage(approved, 'REC_REVIEW').state, 'completed')
  assert.equal(stage(approved, 'OVCRIGE_FINAL').state, 'current')
  assert.equal(stage(approved, 'OVCAF_APPROVAL').state, 'pending')
  assert.equal(approved.progress, 44)

  const ovcApproved = buildMonitoringTimeline(proposal({ status: 'OVC_APPROVED' }))
  assert.equal(stage(ovcApproved, 'OVCRIGE_FINAL').state, 'approved')
  assert.equal(stage(ovcApproved, 'OVCAF_APPROVAL').state, 'pending')
})

test('OVCAF precedes OC and is its own stage only when budget is required', () => {
  const withBudget = buildMonitoringTimeline(proposal({ status: 'FOR_OVCAF_APPROVAL' }))
  assert.equal(stage(withBudget, 'OVCRIGE_FINAL').state, 'approved')
  assert.equal(stage(withBudget, 'OVCAF_APPROVAL').state, 'current')
  assert.equal(stage(withBudget, 'OC_APPROVAL').state, 'pending')
  assert.equal(withBudget.progress, 56)

  const atOc = buildMonitoringTimeline(proposal({ status: 'FOR_OC_APPROVAL' }))
  assert.equal(stage(atOc, 'OVCAF_APPROVAL').state, 'completed')
  assert.equal(stage(atOc, 'OC_APPROVAL').state, 'current')
  assert.equal(atOc.progress, 67)

  const withoutBudget = buildMonitoringTimeline(
    proposal({ status: 'FOR_OC_APPROVAL', needsBudget: false }),
  )
  assert.equal(stage(withoutBudget, 'OVCAF_APPROVAL'), undefined)
  assert.equal(withoutBudget.stages.length, 9)
  assert.equal(stage(withoutBudget, 'OC_APPROVAL').state, 'current')
  assert.equal(withoutBudget.progress, 63)
})

test('a real OVCAF flow keeps the stage even if needsBudget is unset', () => {
  const timeline = buildMonitoringTimeline(proposal({ status: 'READY_FOR_RELEASE', needsBudget: null }))

  assert.ok(stage(timeline, 'OVCAF_APPROVAL'))
  assert.equal(stage(timeline, 'IMPLEMENTATION').state, 'current')
})

test('Implementation Approved, Monitoring and Completed follow the stored statuses', () => {
  const implementation = buildMonitoringTimeline(proposal({ status: 'READY_FOR_RELEASE' }))
  assert.equal(stage(implementation, 'OC_APPROVAL').state, 'approved')
  assert.equal(stage(implementation, 'IMPLEMENTATION').state, 'current')
  assert.equal(stage(implementation, 'MONITORING').state, 'pending')
  assert.equal(implementation.progress, 78)

  const monitoring = buildMonitoringTimeline(proposal({ status: 'APPROVED' }))
  assert.equal(stage(monitoring, 'IMPLEMENTATION').state, 'approved')
  assert.equal(stage(monitoring, 'MONITORING').state, 'current')
  assert.equal(monitoring.progress, 89)

  const completed = buildMonitoringTimeline(proposal({ status: 'COMPLETED' }))
  assert.equal(stage(completed, 'IMPLEMENTATION').state, 'approved')
  assert.equal(stage(completed, 'MONITORING').state, 'completed')
  assert.equal(stage(completed, 'COMPLETED').state, 'completed')
  assert.equal(completed.progress, 100)
  assert.equal(completed.blocked, null)
})

test('a return from ORPS stops at ORPS review, never at Draft', () => {
  const timeline = buildMonitoringTimeline(
    proposal({ status: 'RPS_RETURNED', returnedByOffice: 'RPS_ADMIN' }),
    [row(1, 'FOR_REVIEW', 'RPS_RETURNED', '2026-11-02T10:00:00')],
  )

  assert.equal(stage(timeline, 'DRAFT').state, 'completed')
  assert.equal(stage(timeline, 'ORPS_REVIEW').state, 'returned')
  assert.equal(stage(timeline, 'OVCRIGE_REVIEW').state, 'pending')
  assert.deepEqual(timeline.blocked, {
    stageKey: 'ORPS_REVIEW',
    stageLabel: 'ORPS Review',
    kind: 'returned',
    office: 'ORPS',
  })
  assert.equal(timeline.progress, 11)
})

test('a rejected Dean endorsement stops at the ORPS stage before OVCRIGE', () => {
  const timeline = buildMonitoringTimeline(
    proposal({ status: 'ENDORSED', endorsementRequestId: 3 }),
    [],
    { endorsement: { id: 3, status: 'REJECTED' } },
  )

  assert.equal(stage(timeline, 'ORPS_REVIEW').state, 'rejected')
  assert.equal(stage(timeline, 'OVCRIGE_REVIEW').state, 'pending')
  assert.deepEqual(timeline.blocked, {
    stageKey: 'ORPS_REVIEW',
    stageLabel: 'ORPS Review',
    kind: 'rejected',
    office: 'the Dean',
  })
  assert.equal(timeline.progress, 11)
})

test('a return before REC stops at the first OVCRIGE occurrence', () => {
  const timeline = buildMonitoringTimeline(
    proposal({ status: 'RETURNED_TO_RPS', returnedByOffice: 'OVCRIGE', returnKind: 'REJECTION' }),
    [row(1, 'ENDORSED', 'RETURNED_TO_RPS', '2026-11-03T10:00:00')],
  )

  assert.equal(stage(timeline, 'ORPS_REVIEW').state, 'completed')
  assert.equal(stage(timeline, 'OVCRIGE_REVIEW').state, 'rejected')
  assert.equal(stage(timeline, 'REC_REVIEW').state, 'pending')
  assert.equal(stage(timeline, 'OVCRIGE_FINAL').state, 'pending')
  assert.equal(timeline.blocked.stageKey, 'OVCRIGE_REVIEW')
  assert.equal(timeline.blocked.office, 'OVCRIGE')
  assert.equal(timeline.progress, 22)
})

test('a return after REC stops at the second OVCRIGE occurrence', () => {
  for (const fromStatus of ['REC_APPROVED', 'OVC_APPROVED']) {
    const timeline = buildMonitoringTimeline(
      proposal({ status: 'RETURNED_TO_RPS', returnedByOffice: 'OVCRIGE' }),
      [row(1, fromStatus, 'RETURNED_TO_RPS', '2026-11-04T10:00:00')],
    )

    assert.equal(stage(timeline, 'OVCRIGE_REVIEW').state, 'completed', fromStatus)
    assert.equal(stage(timeline, 'REC_REVIEW').state, 'completed', fromStatus)
    assert.equal(stage(timeline, 'OVCRIGE_FINAL').state, 'returned', fromStatus)
    assert.equal(stage(timeline, 'OVCAF_APPROVAL').state, 'pending', fromStatus)
    assert.equal(timeline.blocked.stageKey, 'OVCRIGE_FINAL', fromStatus)
    assert.equal(timeline.progress, 44, fromStatus)
  }
})

test('an OVCRIGE return without a usable fromStatus uses the reached REC evidence', () => {
  const timeline = buildMonitoringTimeline(
    proposal({ status: 'RETURNED_TO_RPS', returnedByOffice: 'OVCRIGE', returnKind: 'REJECTION' }),
    [
      row(1, 'ENDORSED', 'UNDER_REVIEW', '2026-11-03T10:00:00'),
      row(2, 'UNDER_REVIEW', 'RETURNED_TO_RPS', '2026-11-04T10:00:00'),
    ],
  )

  assert.equal(timeline.blocked.stageKey, 'OVCRIGE_FINAL')
  assert.equal(timeline.blocked.kind, 'rejected')
})

test('a return by REC stops at REC review', () => {
  const timeline = buildMonitoringTimeline(
    proposal({ status: 'RETURNED_TO_RPS', returnedByOffice: 'REC' }),
    [row(1, 'UNDER_REVIEW', 'RETURNED_TO_RPS', '2026-11-04T10:00:00')],
  )

  assert.equal(stage(timeline, 'OVCRIGE_REVIEW').state, 'completed')
  assert.equal(stage(timeline, 'REC_REVIEW').state, 'returned')
  assert.equal(stage(timeline, 'OVCRIGE_FINAL').state, 'pending')
  assert.equal(timeline.blocked.stageKey, 'REC_REVIEW')
  assert.equal(timeline.blocked.office, 'REC')
  assert.equal(timeline.progress, 33)
})

test('a return by OVCAF stops at OVCAF approval', () => {
  const timeline = buildMonitoringTimeline(
    proposal({ status: 'RETURNED_TO_RPS', returnedByOffice: 'OVCAF' }),
    [row(1, 'FOR_OVCAF_APPROVAL', 'RETURNED_TO_RPS', '2026-11-06T10:00:00')],
  )

  assert.equal(stage(timeline, 'OVCRIGE_FINAL').state, 'approved')
  assert.equal(stage(timeline, 'OVCAF_APPROVAL').state, 'returned')
  assert.equal(stage(timeline, 'OC_APPROVAL').state, 'pending')
  assert.equal(timeline.blocked.stageKey, 'OVCAF_APPROVAL')
  assert.equal(timeline.blocked.office, 'OVCAF')
  assert.equal(timeline.progress, 56)
})

test('a return by OC stops at the final approval stage', () => {
  const timeline = buildMonitoringTimeline(
    proposal({ status: 'RETURNED_TO_RPS', returnedByOffice: 'OC' }),
    [row(1, 'FOR_OC_APPROVAL', 'RETURNED_TO_RPS', '2026-11-05T10:00:00')],
  )

  assert.equal(stage(timeline, 'OVCAF_APPROVAL').state, 'completed')
  assert.equal(stage(timeline, 'OC_APPROVAL').state, 'returned')
  assert.equal(stage(timeline, 'IMPLEMENTATION').state, 'pending')
  assert.equal(timeline.blocked.stageKey, 'OC_APPROVAL')
  assert.equal(timeline.blocked.office, 'OC')
  assert.equal(timeline.progress, 67)
})

test('a REJECTED status with a rejection return kind reads as rejected', () => {
  const timeline = buildMonitoringTimeline(
    proposal({ status: 'REJECTED', returnedByOffice: 'REC', returnKind: 'REJECTION' }),
  )

  assert.equal(stage(timeline, 'REC_REVIEW').state, 'rejected')
  assert.equal(timeline.blocked.kind, 'rejected')
})

test('without returnedByOffice the history fromStatus identifies the office and occurrence', () => {
  const timeline = buildMonitoringTimeline(proposal({ status: 'RETURNED_TO_RPS' }), [
    row(2, 'UNDER_REVIEW', 'RETURNED_TO_RPS', '2026-11-04T10:00:00'),
  ])

  assert.equal(timeline.blocked.stageKey, 'REC_REVIEW')
})

test('without either, the rejecting actor role identifies the office', () => {
  const timeline = buildMonitoringTimeline(proposal({ status: 'REJECTED' }), [
    row(1, 'DRAFT', 'REJECTED', '2026-11-02T10:00:00', { actorRole: 'RPS_ADMIN' }),
  ])

  assert.equal(timeline.blocked.stageKey, 'ORPS_REVIEW')
  assert.equal(timeline.blocked.kind, 'rejected')
})

test('BASELINE_SEED rows never decide a stage or a last return', () => {
  const timeline = buildMonitoringTimeline(proposal({ status: 'FOR_REVIEW' }), [
    row(9, 'DRAFT', 'RETURNED_TO_RPS', '2026-11-05T10:00:00', { source: 'BASELINE_SEED' }),
    row(1, 'DRAFT', 'FOR_REVIEW', '2026-11-01T10:00:00'),
  ])

  assert.equal(stage(timeline, 'ORPS_REVIEW').state, 'current')
  assert.equal(timeline.lastReturn, null)
})

test('a resubmitted proposal restarts at ORPS and reports the earlier return', () => {
  const timeline = buildMonitoringTimeline(
    proposal({ status: 'FOR_REVIEW', returnedByOffice: 'REC' }),
    [
      row(1, 'DRAFT', 'FOR_REVIEW', '2026-10-01T10:00:00'),
      row(2, 'FOR_REVIEW', 'ENDORSED', '2026-10-02T10:00:00'),
      row(3, 'ENDORSED', 'UNDER_REVIEW', '2026-10-03T10:00:00'),
      row(4, 'UNDER_REVIEW', 'RETURNED_TO_RPS', '2026-10-04T10:00:00', { actorRole: 'REC' }),
      row(5, 'RETURNED_TO_RPS', 'FOR_REVIEW', '2026-10-10T10:00:00'),
    ],
  )

  assert.equal(stage(timeline, 'DRAFT').state, 'completed')
  assert.equal(stage(timeline, 'ORPS_REVIEW').state, 'current')
  assert.equal(stage(timeline, 'OVCRIGE_REVIEW').state, 'pending')
  assert.equal(timeline.blocked, null)
  assert.deepEqual(timeline.lastReturn, {
    office: 'REC',
    kind: 'returned',
    stageKey: 'REC_REVIEW',
    stageLabel: 'Under Review by REC',
    at: '2026-10-04T10:00:00',
  })
})

test('lastReturn keeps the exact OVCRIGE occurrence of an earlier return', () => {
  const first = buildMonitoringTimeline(
    proposal({ status: 'FOR_REVIEW' }),
    [
      row(1, 'ENDORSED', 'RETURNED_TO_RPS', '2026-10-04T10:00:00', { actorRole: 'OVCRIGE' }),
      row(2, 'RETURNED_TO_RPS', 'FOR_REVIEW', '2026-10-10T10:00:00'),
    ],
  )
  assert.equal(first.lastReturn.stageKey, 'OVCRIGE_REVIEW')
  assert.equal(first.lastReturn.stageLabel, 'OVCRIGE Review')

  const second = buildMonitoringTimeline(
    proposal({ status: 'FOR_REVIEW' }),
    [
      row(1, 'ENDORSED', 'UNDER_REVIEW', '2026-10-03T10:00:00'),
      row(2, 'REC_APPROVED', 'RETURNED_TO_RPS', '2026-10-04T10:00:00', { actorRole: 'OVCRIGE' }),
      row(3, 'RETURNED_TO_RPS', 'FOR_REVIEW', '2026-10-10T10:00:00'),
    ],
  )
  assert.equal(second.lastReturn.stageKey, 'OVCRIGE_FINAL')
  assert.equal(second.lastReturn.stageLabel, 'OVCRIGE Final Review')
})

test('history is ordered by its own timestamps, not by the API order', () => {
  const timeline = buildMonitoringTimeline(proposal({ status: 'FOR_REVIEW' }), [
    row(5, 'RETURNED_TO_RPS', 'FOR_REVIEW', '2026-10-10T10:00:00'),
    row(4, 'UNDER_REVIEW', 'RETURNED_TO_RPS', '2026-10-04T10:00:00', { actorRole: 'REC' }),
    row(3, 'ENDORSED', 'UNDER_REVIEW', '2026-10-03T10:00:00'),
  ])

  assert.equal(timeline.lastReturn.office, 'REC')
})

test('an unknown status falls back to the furthest stage proven by history', () => {
  const timeline = buildMonitoringTimeline(proposal({ status: 'FOR_IMPLEMENTATION' }), [
    row(1, 'UNDER_REVIEW', 'FOR_IMPLEMENTATION', '2026-11-04T10:00:00'),
  ])

  assert.equal(stage(timeline, 'REC_REVIEW').state, 'current')
})

test('no stage after the current or blocked stage is ever complete', () => {
  const cases = [
    buildMonitoringTimeline(proposal({ status: 'FOR_OC_APPROVAL' })),
    buildMonitoringTimeline(proposal({ status: 'RETURNED_TO_RPS', returnedByOffice: 'REC' })),
    buildMonitoringTimeline(proposal({ status: 'COMPLETED' })),
  ]

  for (const timeline of cases) {
    const firstUnfinished = timeline.stages.findIndex(
      (entry) =>
        entry.state === 'current' || entry.state === 'returned' || entry.state === 'rejected',
    )
    if (firstUnfinished === -1) continue
    const later = timeline.stages.slice(firstUnfinished + 1)
    assert.ok(later.every((entry) => entry.state === 'pending'))
  }
})
