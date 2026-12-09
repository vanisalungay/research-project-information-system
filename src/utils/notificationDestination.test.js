/**
 * notificationDestination.test.js
 * Every notification type resolves to the page the signed-in role owns - or to null,
 * never to the Dashboard.
 */
import test from 'node:test'
import assert from 'node:assert/strict'

import {
  proposalDestinationForRole,
  resolveNotificationDestination,
} from './notificationDestination.js'

const PROPOSAL_ID = 42

test('each role opens its own proposal page', () => {
  const expected = {
    PROPONENT: { path: '/detailed-proposal', query: { id: PROPOSAL_ID } },
    RPS_ADMIN: { name: 'ProposalDetails', params: { id: PROPOSAL_ID } },
    RPS_STAFF: { name: 'ProposalDetails', params: { id: PROPOSAL_ID } },
    REC: { path: '/rec-prop', query: { id: PROPOSAL_ID } },
    OVCRIGE: { name: 'OvcReviewProposal', params: { id: PROPOSAL_ID } },
    OVCAF: { path: `/ovcaf/proposals/${PROPOSAL_ID}` },
    OC: { name: 'OCFinalApproval', params: { id: PROPOSAL_ID } },
  }
  for (const [role, destination] of Object.entries(expected)) {
    assert.deepEqual(proposalDestinationForRole(PROPOSAL_ID, role), destination, role)
  }
  assert.equal(proposalDestinationForRole(PROPOSAL_ID, 'DEAN'), null)
})

test('every proposal-workflow type resolves for every role that has a proposal page', () => {
  for (const type of [
    'PROPOSAL_UPDATE',
    'REVIEW_REQUEST',
    'APPROVAL',
    'REVISION',
    'REJECTION',
    'FUNDING',
    'PROPOSAL_ENDORSED',
    'PROPOSAL_SUBMISSION',
    'SOMETHING_NEW',
  ]) {
    for (const role of ['PROPONENT', 'RPS_ADMIN', 'RPS_STAFF', 'REC', 'OVCRIGE', 'OVCAF', 'OC']) {
      const destination = resolveNotificationDestination(
        { type, proposalId: PROPOSAL_ID },
        role,
      )
      assert.ok(destination, `${type} must resolve for ${role}`)
      assert.notEqual(destination.path, '/home')
      assert.notEqual(destination.path, '/dashboard')
    }
  }
})

test('an untyped legacy row with a proposal id still opens the proposal', () => {
  assert.deepEqual(
    resolveNotificationDestination({ type: null, proposalId: 9 }, 'PROPONENT'),
    { path: '/detailed-proposal', query: { id: 9 } },
  )
})

test('a Dean endorsement request opens the endorsement screens', () => {
  const notification = { type: 'ENDORSEMENT', proposalId: 7 }
  assert.deepEqual(resolveNotificationDestination(notification, 'DEAN'), {
    name: 'DeanEndorsementReview',
    params: { id: 7 },
  })
  assert.deepEqual(resolveNotificationDestination(notification, 'PROPONENT'), {
    name: 'ProponentEndorsementDetails',
    params: { id: 7 },
  })
  for (const role of ['RPS_ADMIN', 'RPS_STAFF', 'REC', 'OC']) {
    assert.equal(resolveNotificationDestination(notification, role), null)
  }
})

test('a historical ENDORSEMENT row for OVCRIGE/OVCAF opens the proposal', () => {
  const notification = { type: 'ENDORSEMENT', proposalId: 7 }
  assert.deepEqual(resolveNotificationDestination(notification, 'OVCRIGE'), {
    name: 'OvcReviewProposal',
    params: { id: 7 },
  })
  assert.deepEqual(resolveNotificationDestination(notification, 'OVCAF'), {
    path: '/ovcaf/proposals/7',
  })
})

test('the backend-resolved proposal link wins over the polymorphic id', () => {
  // An ENDORSEMENT row whose proposalId is an endorsement-request id: the backend says
  // which proposal the request belongs to, and that is what must open.
  const notification = {
    type: 'ENDORSEMENT',
    proposalId: 91,
    linkedProposalId: 42,
  }
  assert.deepEqual(resolveNotificationDestination(notification, 'OVCRIGE'), {
    name: 'OvcReviewProposal',
    params: { id: 42 },
  })
  assert.deepEqual(resolveNotificationDestination(notification, 'OVCAF'), {
    path: '/ovcaf/proposals/42',
  })
  // The Proponent sees the same Detailed Proposal page, not the endorsement request,
  // so the office decision and its remarks are on the page the notification describes.
  assert.deepEqual(resolveNotificationDestination(notification, 'PROPONENT'), {
    path: '/detailed-proposal',
    query: { id: 42 },
  })

  // A proposal-workflow row resolves the same way for every role.
  for (const role of ['PROPONENT', 'RPS_ADMIN', 'REC', 'OVCRIGE', 'OVCAF', 'OC']) {
    const destination = resolveNotificationDestination(
      { type: 'APPROVAL', proposalId: 91, linkedProposalId: 42 },
      role,
    )
    assert.ok(destination, role)
    assert.ok(JSON.stringify(destination).includes('42'), role)
  }
})

test('an explicitly missing linked proposal opens nothing, never a dangling id', () => {
  // The backend sends null when the referenced proposal no longer exists. Falling back
  // to proposalId here would open a deleted record (or an unrelated one).
  const notification = { type: 'PROPOSAL_ENDORSED', proposalId: 5, linkedProposalId: null }
  for (const role of ['PROPONENT', 'RPS_ADMIN', 'REC', 'OVCRIGE', 'OVCAF', 'OC']) {
    assert.equal(resolveNotificationDestination(notification, role), null, role)
  }
  assert.equal(
    resolveNotificationDestination(
      { type: 'ENDORSEMENT', proposalId: 91, linkedProposalId: null },
      'OVCRIGE',
    ),
    null,
  )
})

test('an endorsement request without a linked proposal falls back only for Dean/Proponent', () => {
  const notification = { type: 'ENDORSEMENT', proposalId: 91, linkedProposalId: null }
  assert.deepEqual(resolveNotificationDestination(notification, 'DEAN'), {
    name: 'DeanEndorsementReview',
    params: { id: 91 },
  })
  assert.deepEqual(resolveNotificationDestination(notification, 'PROPONENT'), {
    name: 'ProponentEndorsementDetails',
    params: { id: 91 },
  })
})

test('an endorsement notification without a request opens the endorsement list', () => {
  assert.deepEqual(
    resolveNotificationDestination({ type: 'ENDORSEMENT', proposalId: null }, 'DEAN'),
    { name: 'DeanEndorsementRequests' },
  )
  assert.deepEqual(
    resolveNotificationDestination({ type: 'ENDORSEMENT', proposalId: null }, 'PROPONENT'),
    { name: 'ProponentEndorsements' },
  )
})

test('a Call for Proposals notification opens the Proponent announcement', () => {
  const notification = { type: 'PROPOSAL_ANNOUNCEMENT', proposalAnnouncementId: 14 }
  assert.deepEqual(resolveNotificationDestination(notification, 'PROPONENT'), {
    name: 'ProponentAnnouncementDetails',
    params: { id: 14 },
  })
  for (const role of ['DEAN', 'RPS_ADMIN', 'OVCRIGE', 'OVCAF', 'REC', 'OC']) {
    assert.equal(resolveNotificationDestination(notification, role), null)
  }
})

test('an OVCRIGE rejection notification opens the ORPS return screen', () => {
  const notification = { type: 'REJECTION', proposalId: 9, linkedProposalId: 9 }
  assert.deepEqual(resolveNotificationDestination(notification, 'RPS_STAFF'), {
    name: 'RpsForwardRevision',
    params: { id: 9 },
  })
  assert.deepEqual(resolveNotificationDestination(notification, 'RPS_ADMIN'), {
    name: 'RpsForwardRevision',
    params: { id: 9 },
  })
  // The Proponent still opens the proposal details where the rejection is shown.
  assert.deepEqual(resolveNotificationDestination(notification, 'PROPONENT'), {
    path: '/detailed-proposal',
    query: { id: 9 },
  })
})

test('report notifications open the report page each role owns', () => {
  assert.deepEqual(
    resolveNotificationDestination({ type: 'QUARTERLY_REPORT', proposalId: 3 }, 'PROPONENT'),
    { name: 'ProponentQuarterlyReports', params: { proposalId: 3 } },
  )
  assert.deepEqual(
    resolveNotificationDestination({ type: 'QUARTERLY_REPORT', proposalId: 3 }, 'RPS_STAFF'),
    { name: 'RpsQuarterlyReports', query: { proposalId: 3 } },
  )
  assert.deepEqual(
    resolveNotificationDestination({ type: 'PROJECT_COMPLETION', proposalId: 3 }, 'OVCRIGE'),
    { name: 'OvcQuarterlyReports', query: { proposalId: 3 } },
  )
  assert.equal(
    resolveNotificationDestination({ type: 'QUARTERLY_REPORT', proposalId: 3 }, 'DEAN'),
    null,
  )
})

test('a Dean account notification opens the profile that shows the role', () => {
  assert.deepEqual(
    resolveNotificationDestination({ type: 'DEAN_ASSIGNMENT' }, 'DEAN'),
    { path: '/manage-profile' },
  )
})

test('a revision notification opens the Detailed Proposal page for the Proponent', () => {
  // Every office action on a proposal - including a return for revision - opens the
  // proposal itself, where the return, its office and its remarks are recorded. The
  // revision form stays reachable from the proposal, not from the notification.
  for (const type of ['REVISION', 'REVISION_DEADLINE_REMINDER']) {
    assert.deepEqual(
      resolveNotificationDestination({ type, proposalId: 12, linkedProposalId: 12 }, 'PROPONENT'),
      { path: '/detailed-proposal', query: { id: 12 } },
    )
  }
  // A payload without the resolved link still opens the same page for that id.
  assert.deepEqual(
    resolveNotificationDestination({ type: 'REVISION', proposalId: 12 }, 'PROPONENT'),
    { path: '/detailed-proposal', query: { id: 12 } },
  )
  // The same row for an office still opens that office's proposal page.
  assert.deepEqual(
    resolveNotificationDestination({ type: 'REVISION', proposalId: 12 }, 'RPS_STAFF'),
    { name: 'ProposalDetails', params: { id: 12 } },
  )
  // A budget return is a FUNDING row, so it still opens the proposal details.
  assert.deepEqual(
    resolveNotificationDestination({ type: 'FUNDING', proposalId: 12 }, 'PROPONENT'),
    { path: '/detailed-proposal', query: { id: 12 } },
  )
})

test('a Special Order draft has no reachable detail page yet', () => {
  // A draft is the Chancellor's Office's own work in progress at FOR_OC_APPROVAL and
  // not an approval, so no office opens it; a null destination makes the client show
  // the honest "nothing to open" message.
  for (const role of ['OVCAF', 'OC', 'PROPONENT', 'RPS_ADMIN']) {
    assert.equal(
      resolveNotificationDestination({ type: 'SPECIAL_ORDER_DRAFT', proposalId: 12 }, role),
      null,
    )
  }
})

test('a missing reference never falls back to the Dashboard', () => {
  for (const notification of [
    { type: 'APPROVAL', proposalId: null },
    { type: 'REVISION', proposalId: 'abc' },
    { type: 'FUNDING', proposalId: 0 },
    {},
    null,
    undefined,
  ]) {
    assert.equal(resolveNotificationDestination(notification, 'PROPONENT'), null)
    assert.equal(resolveNotificationDestination(notification, 'RPS_STAFF'), null)
  }
})
