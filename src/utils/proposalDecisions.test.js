/**
 * proposalDecisions.test.js
 * ---------------------------------------------------------------------------
 * The Detailed Proposal page must show each office's real decision and remarks, never
 * invented ones. This verifies the builder only reads the stored workflow records, keeps
 * their office/actor/remarks/time intact, orders them newest first, and surfaces the one
 * decision that lives outside the status history (the Dean's endorsement rejection).
 *
 * Source checks keep the component wired to the real endpoints and the shared timeline
 * builder, and keep the detail page rendering it.
 *
 * Run with: npm test
 */
import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'

import { buildProposalDecisions, officeLabelForRole } from './proposalDecisions.js'

const read = (file) => readFileSync(fileURLToPath(new URL(file, import.meta.url)), 'utf8')
const DETAIL_PAGE = read('../views/Proponent/ProponentDetiailedProp.vue')
const COMPONENT = read('../components/ProposalWorkflowHistory.vue')

test('every stored role is displayed as the office that acted', () => {
  const expected = {
    PROPONENT: 'the Proponent',
    RPS_ADMIN: 'ORPS',
    RPS_STAFF: 'ORPS',
    DEAN: 'the Dean',
    OVCRIGE: 'OVCRIGE',
    REC: 'REC',
    OVCAF: 'OVCAF',
    OC: 'OC',
  }
  for (const [role, office] of Object.entries(expected)) {
    assert.equal(officeLabelForRole(role), office, role)
    assert.equal(officeLabelForRole(role.toLowerCase()), office, `${role} in lowercase`)
  }

  // An unknown or missing role is never attributed to another office.
  assert.equal(officeLabelForRole('SOMETHING_ELSE'), 'SOMETHING_ELSE')
  assert.equal(officeLabelForRole(''), 'an unspecified office')
  assert.equal(officeLabelForRole(null), 'an unspecified office')
})

test('a decision keeps the office, actor, action, time and remarks that were stored', () => {
  const [decision, ...rest] = buildProposalDecisions([
    {
      id: 8,
      fromStatus: 'ENDORSED',
      toStatus: 'RETURNED_TO_RPS',
      actorRole: 'REC',
      actorName: 'Ana Reyes',
      remarks: 'Borrowed equipment is not included in the budget.',
      changedAt: '2026-03-02T09:15:00Z',
      source: 'APPLICATION',
    },
  ])

  assert.equal(rest.length, 0)
  assert.deepEqual(
    {
      office: decision.office,
      role: decision.role,
      action: decision.action,
      fromLabel: decision.fromLabel,
      status: decision.status,
      tone: decision.tone,
      actor: decision.actor,
      at: decision.at,
      remarks: decision.remarks,
      kind: decision.kind,
    },
    {
      office: 'REC',
      role: 'REC',
      action: 'Returned to RPS',
      fromLabel: 'Endorsed to OVCRIGE',
      status: 'RETURNED_TO_RPS',
      tone: 'warn',
      actor: 'Ana Reyes',
      at: '2026-03-02T09:15:00Z',
      remarks: 'Borrowed equipment is not included in the budget.',
      kind: 'history',
    },
  )
})

test('decisions are newest first, then by record id', () => {
  const decisions = buildProposalDecisions([
    { id: 3, toStatus: 'REC_APPROVED', actorRole: 'REC', changedAt: '2026-02-01T10:00:00Z' },
    { id: 9, toStatus: 'OVC_APPROVED', actorRole: 'OVCRIGE', changedAt: '2026-02-03T10:00:00Z' },
    // Same instant as row 9: the later record wins.
    { id: 10, toStatus: 'OVC_APPROVED', actorRole: 'OVCRIGE', changedAt: '2026-02-03T10:00:00Z' },
    { id: 1, toStatus: 'ENDORSED', actorRole: 'RPS_STAFF', changedAt: '2026-01-20T08:00:00Z' },
    // No time at all: it cannot claim to be the latest decision.
    { id: 99, toStatus: 'REJECTED', actorRole: 'OC' },
  ])

  assert.deepEqual(
    decisions.map((decision) => decision.id),
    [10, 9, 3, 1, 99],
  )
})

test('a rejection is a danger tone and an approval is an ok tone', () => {
  const tones = {}
  for (const status of ['REJECTED', 'REC_REJECTED', 'RETURNED_TO_RPS', 'RPS_RETURNED']) {
    tones[status] = buildProposalDecisions([{ toStatus: status, actorRole: 'REC' }])[0].tone
  }
  for (const status of ['APPROVED', 'REC_APPROVED', 'OVC_APPROVED', 'ENDORSED']) {
    tones[status] = buildProposalDecisions([{ toStatus: status, actorRole: 'OVCRIGE' }])[0].tone
  }

  assert.deepEqual(tones, {
    REJECTED: 'danger',
    REC_REJECTED: 'danger',
    RETURNED_TO_RPS: 'warn',
    RPS_RETURNED: 'warn',
    APPROVED: 'ok',
    REC_APPROVED: 'ok',
    OVC_APPROVED: 'ok',
    ENDORSED: 'ok',
  })
})

test('no real record means no decision - nothing is invented', () => {
  assert.deepEqual(buildProposalDecisions(), [])
  assert.deepEqual(buildProposalDecisions([]), [])
  assert.deepEqual(buildProposalDecisions(null), [])

  // BASELINE_SEED rows were derived from an arbitrary timestamp, and a row with no
  // destination status is not an event, so neither is shown as a decision.
  assert.deepEqual(
    buildProposalDecisions([
      { id: 1, toStatus: 'ENDORSED', actorRole: 'RPS_ADMIN', source: 'BASELINE_SEED' },
      { id: 2, toStatus: '', actorRole: 'REC', remarks: 'not an event' },
      null,
      'junk',
    ]),
    [],
  )

  // A pending endorsement decision was never taken, so it adds nothing either.
  assert.deepEqual(buildProposalDecisions([], { endorsement: { status: 'PENDING' } }), [])
})

test('the Dean endorsement rejection comes from the endorsement record', () => {
  const decisions = buildProposalDecisions([], {
    endorsement: {
      id: 55,
      status: 'REJECTED',
      rejectionReason: 'The methodology is not detailed enough.',
      decidedByName: 'Maria Santos',
      decidedByDesignation: 'Dean, College of Engineering',
      decidedAt: '2026-02-10T14:30:00Z',
    },
  })

  assert.equal(decisions.length, 1)
  assert.deepEqual(
    {
      office: decisions[0].office,
      role: decisions[0].role,
      action: decisions[0].action,
      tone: decisions[0].tone,
      actor: decisions[0].actor,
      at: decisions[0].at,
      remarks: decisions[0].remarks,
      kind: decisions[0].kind,
    },
    {
      office: 'the Dean',
      role: 'DEAN',
      action: 'Endorsement Rejected',
      tone: 'danger',
      actor: 'Maria Santos',
      at: '2026-02-10T14:30:00Z',
      remarks: 'The methodology is not detailed enough.',
      kind: 'endorsement',
    },
  )

  // It joins the status history in one newest-first list.
  const combined = buildProposalDecisions(
    [
      {
        id: 6,
        toStatus: 'RPS_RETURNED',
        actorRole: 'RPS_STAFF',
        remarks: 'Missing budget annex.',
        changedAt: '2026-02-01T09:00:00Z',
      },
    ],
    { endorsement: { status: 'REJECTED', decidedAt: '2026-02-10T14:30:00Z' } },
  )
  assert.equal(combined[0].kind, 'endorsement')
  assert.equal(combined[1].kind, 'history')
})

test('the detailed proposal page renders the workflow history for its own proposal', () => {
  assert.match(
    DETAIL_PAGE,
    /<ProposalWorkflowHistory\s+v-if="proposal\.id"\s+:proposal="proposal"\s*\/>/,
    'the details page must render the workflow history for the loaded proposal',
  )
  assert.match(
    DETAIL_PAGE,
    /import ProposalWorkflowHistory from '@\/components\/ProposalWorkflowHistory\.vue'/,
    'the details page must import the component it renders',
  )
})

test('the component reads the stored workflow, never a fixed proposal', () => {
  assert.match(
    COMPONENT,
    /api\.get\(`\/api\/proposals\/\$\{proposalId\}\/status-history`\)/,
    'the status history must be fetched for the loaded proposal',
  )
  assert.match(
    COMPONENT,
    /buildMonitoringTimeline\(\s*props\.proposal/,
    'the timeline must come from the shared builder',
  )
  assert.match(
    COMPONENT,
    /buildProposalDecisions\(history\.value,\s*\{\s*endorsement: endorsement\.value\s*\}\)/,
    'the decisions must come from the stored records via the shared builder',
  )
  assert.ok(
    !/\/api\/proposals\/\d+\/status-history/.test(COMPONENT),
    'the proposal id must never be hardcoded',
  )
})
