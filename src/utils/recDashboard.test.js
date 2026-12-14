/**
 * Guards the REC dashboard's structure as source text (nothing type-checks the template):
 * statistics stay bound to data, status labels/tones stay shared, and buttons/routes keep
 * their handlers and targets.
 */
import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'

const DASHBOARD_FILE = fileURLToPath(
  new URL('../views/Dashboard/RecDashboard.vue', import.meta.url),
)
const ROUTER_FILE = fileURLToPath(new URL('../router/index.js', import.meta.url))

const read = (file) => readFileSync(file, 'utf8')
const DASHBOARD = read(DASHBOARD_FILE)
const ROUTER = read(ROUTER_FILE)

/** Every route path declared by the router, normalized to a leading slash. */
function routePaths() {
  return new Set(
    [...ROUTER.matchAll(/path:\s*'([^']+)'/g)].map((match) =>
      match[1].startsWith('/') ? match[1] : `/${match[1]}`,
    ),
  )
}

/** Every named route declared by the router. */
function routeNames() {
  return new Set([...ROUTER.matchAll(/name:\s*'([^']+)'/g)].map((match) => match[1]))
}

test('the dashboard fills the width the shell gives it', () => {
  // Regression: an inner .dashboard-layout (height: 100vh) inside the shell's content area
  // padded and scrolled the page twice; the fluid modifier avoids that.
  assert.match(
    DASHBOARD,
    /class="end-page end-page--fluid dash-page"/,
    'the dashboard root must keep the full-width modifier',
  )
})

test('the dashboard reuses the shared design layer', () => {
  assert.match(
    DASHBOARD,
    /import '@\/assets\/dashboard\.css'/,
    'the dashboard must import the shared dashboard stylesheet',
  )
  assert.match(
    DASHBOARD,
    /import '@\/assets\/endorsement\.css'/,
    'the dashboard must import the shared endorsement stylesheet',
  )

  assert.ok(
    !DASHBOARD.includes('dashboard-layout'),
    'the dashboard must not reintroduce its own layout wrapper',
  )
})

test('every statistic is bound to real data, never typed into the template', () => {
  const values = [...DASHBOARD.matchAll(/dash-stat-value">\s*([^\n<]+)/g)].map((m) => m[1].trim())
  assert.equal(values.length, 3, 'the dashboard must render its three statistic values')

  for (const value of values) {
    assert.ok(value.startsWith('{{'), `a statistic is hardcoded instead of counted: "${value}"`)
  }

  for (const [label, binding] of [
    ['Submitted Proposals', 'totalAssigned'],
    ['Completed Reviews', 'completedReviews'],
    ['Pending Evaluation', 'pendingEvaluation'],
  ]) {
    assert.ok(DASHBOARD.includes(label), `the "${label}" card label must be kept`)
    assert.ok(DASHBOARD.includes(`{{ ${binding} }}`), `the "${label}" card must use ${binding}`)
  }
})

test('the dashboard reads its proposals and leaves notifications to the shared store', () => {
  assert.match(DASHBOARD, /api\.get\('\/api\/proposals'\)/, 'proposals come from the same endpoint')
  assert.ok(
    !DASHBOARD.includes('/api/notifications'),
    'notifications are read once by the shared store, not fetched again here',
  )
  assert.match(
    DASHBOARD,
    /import NotificationPreview from '@\/components\/NotificationPreview\.vue'/,
    'the dashboard uses the shared notification preview',
  )
})

test('the dashboard keeps every route it links to', () => {
  const paths = routePaths()
  const names = routeNames()

  // "View all" is a preview prop, not a push in this component.
  assert.ok(
    DASHBOARD.includes('view-all-to="/rec-notif"'),
    'the preview must still link to the REC notifications page',
  )
  assert.ok(paths.has('/rec-notif'), '/rec-notif is not a route in router/index.js')
  assert.ok(DASHBOARD.includes("router.push('/assigned-proposals')"))
  assert.ok(paths.has('/assigned-proposals'), '/assigned-proposals is not a route')

  for (const name of ['RecReviewForm', 'RecMeetingDetails']) {
    assert.ok(DASHBOARD.includes(`name: '${name}'`), `the dashboard must still open ${name}`)
    assert.ok(names.has(name), `${name} is not a named route in router/index.js`)
  }
})

test('the proposal table keeps its columns, cells and formatted status text', () => {
  for (const header of ['Title', 'Proponent', 'Date Submitted', 'Status', 'Actions']) {
    assert.ok(
      DASHBOARD.includes(`<th>${header}</th>`) || DASHBOARD.includes(`>${header}</th>`),
      `the "${header}" column must be kept`,
    )
  }

  assert.match(DASHBOARD, /\{\{ proposal\.projectTitle \}\}/, 'the title cell must be kept')
  assert.match(DASHBOARD, /\{\{ proposal\.proponent\?\.name \}\}/, 'the proponent cell must be kept')
  assert.match(
    DASHBOARD,
    /\{\{ proposal\.createdAt\?\.substring\(0, 10\) \}\}/,
    'the submission date cell must be kept',
  )

  assert.match(
    DASHBOARD,
    /class="end-badge"[^>]*>\s*\{\{ proposalStatusLabel\(proposal\.status\) \}\}/,
    'the status pill must use the shared status label',
  )

  assert.match(
    DASHBOARD,
    /v-if="proposal\.status === 'UNDER_REVIEW'"/,
    'the Review condition must be kept',
  )
  assert.match(DASHBOARD, /@click="goToReview\(proposal\.id\)"/, 'the Review action must be kept')
  assert.match(DASHBOARD, /@click="goToMeeting\(proposal\.id\)"/, 'the View action must be kept')

  assert.ok(DASHBOARD.includes('No submitted proposals.'), 'the table needs its empty state')
})

test('the notifications use the shared, live preview', () => {
  assert.match(
    DASHBOARD,
    /<NotificationPreview[\s\S]{0,200}view-all-to="\/rec-notif"[\s\S]{0,200}empty-text="No notifications\."/,
    'the preview must keep its route and empty state',
  )
  assert.ok(
    !DASHBOARD.includes('formatDate(notification.createdAt)'),
    'the timestamp is rendered by the shared RelativeTime component',
  )
})

test('the status pill tones are chosen from the record status', () => {
  assert.match(DASHBOARD, /statusTone\(proposal\.status\)/, 'the pill must use the status tone')
  assert.match(
    DASHBOARD,
    /import \{ statusTone \} from '@\/utils\/statusTone\.js'/,
    'the tone must come from the shared status mapping',
  )
  assert.doesNotMatch(
    DASHBOARD,
    /if \(status === 'UNDER_REVIEW'\) return 'is-pending'/,
    'the page must not keep its own status -> tone map',
  )
})
