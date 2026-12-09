/**
 * ocDashboard.test.js
 * ---------------------------------------------------------------------------
 * Guards the Chancellor dashboard's structure (src/views/Dashboard/OCDashboard.vue) after
 * its restyle to match the other role dashboards.
 *
 * The page is a Vue component, so nothing type-checks the things a redesign can break: a
 * statistic turned into a hardcoded number, a status filter dropped from either fetch, a
 * table column renamed, or the Review & Approve action losing its route. The file is read
 * as text here - the technique the other dashboard tests use - and each check states the
 * mistake it prevents.
 *
 * Run with: npm test
 */
import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'

const DASHBOARD_FILE = fileURLToPath(
  new URL('../views/Dashboard/OCDashboard.vue', import.meta.url),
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
  assert.ok(!DASHBOARD.includes('dashboard-content'), 'the dashboard must not reintroduce its own wrapper')
})

test('the dashboard reuses the shared design layer', () => {
  assert.match(DASHBOARD, /import '@\/assets\/dashboard\.css'/, 'the shared dashboard stylesheet must be imported')
  assert.match(DASHBOARD, /import '@\/assets\/endorsement\.css'/, 'the shared endorsement stylesheet must be imported')
  assert.ok(DASHBOARD.includes('dash-banner'), 'the header banner must be used')
  assert.ok(DASHBOARD.includes('dash-stats'), 'the statistic cards must be used')
  assert.ok(DASHBOARD.includes('end-table'), 'the shared table must be used')
})

test('the two statistics are bound to real data, never typed in', () => {
  const values = [...DASHBOARD.matchAll(/dash-stat-value">\s*([^\n<]+)/g)].map((m) => m[1].trim())
  assert.equal(values.length, 2, 'the dashboard must render its two statistics')
  for (const value of values) {
    assert.ok(value.startsWith('{{'), `a statistic is hardcoded instead of counted: "${value}"`)
  }

  for (const [label, binding] of [
    ['Pending Final Approval', '{{ stats.pending }}'],
    ['Approved / Released', '{{ stats.approved }}'],
  ]) {
    assert.ok(DASHBOARD.includes(label), `the "${label}" card label must be kept`)
    assert.ok(DASHBOARD.includes(binding), `the "${label}" card must use ${binding}`)
  }

  // OC no longer decides the budget route, so it no longer counts proposals forwarded to
  // OVCAF: that queue belongs to OVCAF from the moment OVCRIGE routes it there.
  assert.ok(!DASHBOARD.includes('Sent to OVCAF'), 'the OVCAF budget card is not the Chancellor\'s')
  assert.ok(!DASHBOARD.includes('sentToOvcaf'), 'and no dead binding is left behind')
})

test('the title, subtitle and both endpoints are unchanged', () => {
  assert.match(DASHBOARD, /class="dash-banner-title">CHANCELLOR DASHBOARD</, 'the title must be kept')
  // The Chancellor makes the final approval and issues the Special Order - never the budget
  // determination, which is OVCAF's responsibility.
  assert.ok(
    DASHBOARD.includes('Office of the Chancellor — Final Approval &amp; Special Orders (SO)'),
    'the subtitle must describe the Chancellor\'s own responsibility',
  )
  assert.ok(!DASHBOARD.includes('Budget Determination'), 'the budget responsibility is not the Chancellor\'s')

  assert.ok(
    DASHBOARD.includes("api.get('/api/proposals?statusIn=FOR_OC_APPROVAL&sort=submittedAt')"),
    'the pending fetch must contain only the status the Chancellor can act on, sorted by submission',
  )
  assert.ok(
    DASHBOARD.includes(
      "api.get('/api/proposals?statusIn=APPROVED&statusIn=READY_FOR_RELEASE&statusIn=RELEASED&sort=submittedAt')",
    ),
    'the approved fetch keeps the legacy approved statuses and sorts by submission',
  )
  // FOR_OVCAF_APPROVAL belongs to OVCAF's budget queue. OC can never act on it, so it must
  // not appear on the Chancellor's dashboard at all.
  assert.ok(
    !DASHBOARD.includes('statusIn=FOR_OVCAF_APPROVAL'),
    'the OVCAF budget queue must not be pulled into the Chancellor\'s lists',
  )
  assert.ok(
    !DASHBOARD.includes('statusIn=REC_APPROVED') && !DASHBOARD.includes('statusIn=OVC_APPROVED'),
    'the OVCRIGE routing statuses belong to OVCRIGE',
  )
})

test('both lists order by the actual submission date, newest first', () => {
  // The server owns the order: the API is asked to sort by submittedAt, and the
  // displayed date is that same field - never the last-modified time.
  assert.equal(
    (DASHBOARD.match(/&sort=submittedAt'\)/g) || []).length,
    2,
    'both list requests must ask the API to sort by submittedAt',
  )
  assert.ok(DASHBOARD.includes("date: p.submittedAt?.substring(0, 10) || 'N/A'"),
    'the displayed date must be the actual submission date')
  assert.ok(!DASHBOARD.includes('date: p.updatedAt'),
    'the last-modified time must not be shown as the submission date')
  assert.equal(
    (DASHBOARD.match(/dateField: 'submittedAt', fallbackDateFields: \[\]/g) || []).length,
    1,
    'the shared ordering rule must be configured once with only the submission field',
  )
  assert.ok(DASHBOARD.includes('sortProposalsNewestFirst(pendingData.map(p => ({'),
    'the pending list must be ordered newest first')
})

test('the tables keep their columns, cells and actions', () => {
  assert.equal((DASHBOARD.match(/>Date Submitted<\/th>/g) || []).length, 2,
    'both tables must label the column with the date they actually show')
  for (const header of ['Proposal Title', 'Proponent', 'Status', 'Action']) {
    assert.ok(DASHBOARD.includes(`>${header}</th>`), `the "${header}" column must be kept`)
  }
  for (const binding of ['{{ p.title }}', '{{ p.adviser }}', '{{ p.date }}', '{{ proposalStatusLabel(p.status) }}']) {
    assert.ok(DASHBOARD.includes(binding), `the cell ${binding} must be kept`)
  }
  assert.match(DASHBOARD, /statusTone\(p\.status\)/, 'the status pill tone must be used')
  assert.match(DASHBOARD, /@click="reviewProposal\(p\.id\)"/, 'the Review & Approve / View action must be kept')
  assert.match(DASHBOARD, /router\.push\(`\/oc\/final-approval\/\$\{id\}`\)/, 'the action must open the final-approval page')
  assert.ok(ROUTER.includes("path: 'oc/final-approval/:id'"), 'the /oc/final-approval/:id route must exist')
})

test('the empty states are the real ones, not placeholder text', () => {
  assert.ok(
    DASHBOARD.includes('No proposals currently awaiting final executive sign-off.'),
    'the final-approval empty state must be kept',
  )
  assert.ok(
    DASHBOARD.includes('Proposals the Office of the Chancellor has approved for implementation will appear here.'),
    'the approved empty state must describe the Chancellor\'s own decision',
  )
})

test('downloads live inside Proposal Details, not on the dashboard', () => {
  // The request is explicit: the Chancellor downloads from the proposal's own page,
  // after opening it, so no row may offer a Download action.
  assert.ok(!DASHBOARD.includes('is-download'), 'the dashboard must not render a Download button')
  assert.ok(!DASHBOARD.includes('downloadProposal'), 'the dashboard must not carry a download handler')
  assert.ok(
    !DASHBOARD.includes('proposalDetailsDocument'),
    'the dashboard must not import the document generator',
  )
  assert.match(DASHBOARD, /@click="reviewProposal\(p\.id\)"/, 'the row action opens the details page instead')
})

test('a saved SO draft is visible in the pending table', () => {
  assert.match(DASHBOARD, /import \{ isSoDraft \} from '@\/utils\/soDraft\.js'/,
    'the shared draft rule must be used')
  assert.ok(DASHBOARD.includes('v-if="isSoDraft(p)"'), 'the pending row must show the draft state')
  assert.ok(DASHBOARD.includes('end-badge is-draft'), 'the shared draft badge tone must be used')
  assert.ok(DASHBOARD.includes('>SO Draft<'), 'the badge must name the draft')
  assert.ok(DASHBOARD.includes('soFilePath: p.soFilePath'), 'the row must carry the fields the rule reads')
  assert.ok(DASHBOARD.includes('soUploadedAt: p.soUploadedAt'), 'the row must carry the SO date')
})
