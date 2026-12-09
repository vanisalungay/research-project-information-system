/**
 * ovcafDashboard.test.js
 * ---------------------------------------------------------------------------
 * Guards the OVCAF dashboard's structure (src/views/Dashboard/OvcafDashboard.vue)
 * under the corrected approval workflow.
 *
 * OVCRIGE - not OVCAF and not the Chancellor's Office - decides the budget route.
 * OVCAF validates the budget of a proposal OVCRIGE forwarded to it, then forwards it
 * to the Chancellor's Office, which makes the final approval. Two mistakes this file
 * must catch are the ones the old dashboard made: queueing proposals only after an OC
 * approval and Special Order existed (OVCAF acts before either), and describing the
 * queue as if the Chancellor had forwarded it.
 *
 * The page is a Vue component, so nothing type-checks the things a redesign can break:
 * a statistic turned into a hardcoded number, a status filter dropped from the fetch, a
 * table column renamed, or a row action that loses its route. The file is read as text
 * here - the technique the other dashboard tests use - and each check states the
 * mistake it prevents.
 *
 * Run with: npm test
 */
import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'

const DASHBOARD_FILE = fileURLToPath(
  new URL('../views/Dashboard/OvcafDashboard.vue', import.meta.url),
)
const ROUTER_FILE = fileURLToPath(new URL('../router/index.js', import.meta.url))

const read = (file) => readFileSync(file, 'utf8')
const DASHBOARD = read(DASHBOARD_FILE)
const ROUTER = read(ROUTER_FILE)

test('the dashboard fills the width the shell gives it', () => {
  assert.match(
    DASHBOARD,
    /class="end-page end-page--fluid dash-page"/,
    'the dashboard root must keep the full-width modifier',
  )
  // The bespoke, page-only wrapper may not come back.
  assert.ok(!DASHBOARD.includes('dashboard-wrapper'), 'the dashboard must not reintroduce its own wrapper')
})

test('the dashboard reuses the shared design layer', () => {
  assert.match(DASHBOARD, /import '@\/assets\/dashboard\.css'/, 'the shared dashboard stylesheet must be imported')
  assert.match(DASHBOARD, /import '@\/assets\/endorsement\.css'/, 'the shared endorsement stylesheet must be imported')
  assert.ok(DASHBOARD.includes('dash-banner'), 'the header banner must be used')
  assert.ok(DASHBOARD.includes('dash-stats'), 'the statistic cards must be used')
  assert.ok(DASHBOARD.includes('end-table'), 'the shared table must be used')
})

test('the three statistics are bound to real data, never typed in', () => {
  const values = [...DASHBOARD.matchAll(/dash-stat-value">\s*([^\n<]+)/g)].map((m) => m[1].trim())
  assert.equal(values.length, 3, 'the dashboard must render its three statistics')
  for (const value of values) {
    assert.ok(value.startsWith('{{'), `a statistic is hardcoded instead of counted: "${value}"`)
  }

  for (const [label, binding] of [
    ['Awaiting Budget Validation', '{{ stats.forReview }}'],
    ['Forwarded to OC', '{{ stats.forwardedToOc }}'],
    ['Approved for Implementation', '{{ stats.completed }}'],
  ]) {
    assert.ok(DASHBOARD.includes(label), `the "${label}" card label must be kept`)
    assert.ok(DASHBOARD.includes(binding), `the "${label}" card must use ${binding}`)
  }

  // OVCAF validates the budget and forwards; it never issues the implementation
  // approval, which is the Chancellor's decision alone.
  assert.ok(!DASHBOARD.includes('stats.approvedByOvcaf'), 'OVCAF must not claim an approval count')
  assert.ok(!DASHBOARD.includes('Endorsed to OC'), 'the old endorses-to-OC count is gone')
})

test('the queue is opened by the budget route, not by an OC approval', () => {
  // The old dashboard required a recorded OC approval and Special Order before OVCAF
  // could act. Under the corrected workflow OVCAF acts first; an OC approval exists
  // only after OVCAF forwards, so such a gate would always empty the queue.
  assert.ok(!DASHBOARD.includes('hasOcApproval'), 'the OC-approval gate must not come back')
  assert.ok(!DASHBOARD.includes('soUploadedAt'), 'OVCAF must not wait for the Special Order')
  assert.ok(!DASHBOARD.includes('soNumber'), 'OVCAF must not wait for the Special Order number')

  // The budget route is decided by OVCRIGE. A proposal it forwarded to OC directly
  // (needsBudget false) is never OVCAF's.
  assert.ok(
    DASHBOARD.includes("['FOR_OVCAF_APPROVAL', 'READY_FOR_RELEASE', 'RELEASED']"),
    'the budget-route statuses must mirror the backend rule',
  )
  assert.ok(
    DASHBOARD.includes('proposal?.needsBudget !== false'),
    'a record with no routing decision is treated as the budget route',
  )
  assert.match(DASHBOARD, /\.filter\(isBudgetRouteProposal\)/, 'the queue must be filtered by the route')
})

test('the header wording and the endpoint are unchanged', () => {
  assert.match(DASHBOARD, /class="dash-banner-title">OVCAF DASHBOARD</, 'the header title must be kept')
  assert.ok(
    DASHBOARD.includes('Office of the Vice Chancellor for Admin and Finance'),
    'the header subtitle must be kept',
  )
  assert.match(DASHBOARD, /api\.get\('\/api\/proposals'\)/, 'proposals come from the same endpoint')
})

test('the status filters behind every count are unchanged', () => {
  // These are the statuses the page's own counts and lists filter on. The pill colours are
  // no longer chosen here, so they are not evidence that the filters exist.
  for (const status of [
    'FOR_OVCAF_APPROVAL',
    'FOR_OC_APPROVAL',
    'APPROVED',
    'READY_FOR_RELEASE',
    'RELEASED',
  ]) {
    assert.ok(DASHBOARD.includes(`'${status}'`), `the ${status} filter must be kept`)
  }
})

test('the tables keep their columns, cells and actions', () => {
  // The name column is labelled Project Leader: the value is the person named on the
  // proposal form, not the generic account that owns the record.
  for (const header of ['Proposal Title', 'Project Leader', 'Status', 'Action']) {
    assert.ok(DASHBOARD.includes(`>${header}</th>`), `the "${header}" column must be kept`)
  }
  assert.ok(DASHBOARD.includes('p.projectLeader'), 'the column is filled from the form value')
  for (const binding of ['{{ proposal.title }}', '{{ proposal.proponent }}', '{{ proposalStatusLabel(proposal.status) }}']) {
    assert.ok(DASHBOARD.includes(binding), `the cell ${binding} must be kept`)
  }
  assert.match(DASHBOARD, /statusTone\(proposal\.status\)/, 'the status pill tone must be used')
  assert.match(
    DASHBOARD,
    /@click="\$router\.push\(`\/ovcaf\/validate\/\$\{proposal\.id\}`\)"/,
    'the Review action must open the validation page',
  )
  assert.match(
    DASHBOARD,
    /@click="\$router\.push\(`\/ovcaf\/proposals\/\$\{proposal\.id\}`\)"/,
    'the forwarded rows open the proposal details',
  )
  assert.ok(ROUTER.includes("path: 'ovcaf/validate/:id?'"), 'the /ovcaf/validate/:id route must exist')
})

test('the forwarded queue names the Chancellor as the deciding office', () => {
  assert.ok(
    DASHBOARD.includes("FORWARDED TO THE CHANCELLOR'S OFFICE"),
    'the second queue holds the proposals OVCAF forwarded on',
  )
  const emptyState = DASHBOARD.match(/<p v-else class="dash-empty">([\s\S]*?)<\/p>/g) || []
  const forwardedEmpty = emptyState.find((block) => block.includes('Chancellor'))
  assert.ok(forwardedEmpty, 'the forwarded empty state must explain who decides next')
  assert.ok(forwardedEmpty.includes('OVCAF forwards'), 'it must say OVCAF does the forwarding')
  assert.ok(forwardedEmpty.includes('final approval'), 'and that the final approval is the Chancellor\'s')
  // OVCAF acts on the budget only. It never sits between an approval and its funds.
  assert.ok(!DASHBOARD.includes('APPROVED PROPOSALS REQUESTING FUNDS'), 'the old funds section is gone')
})

test('the empty states are the real ones, not placeholder text', () => {
  assert.ok(DASHBOARD.includes('No proposals awaiting OVCAF review.'), 'the review empty state must be kept')
  assert.ok(
    DASHBOARD.includes('No proposals forwarded to the Chancellor'),
    'the forwarded empty state must describe the forwarding step',
  )
})
