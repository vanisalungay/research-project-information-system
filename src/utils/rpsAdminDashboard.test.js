/**
 * Guards the RPS administrator dashboard (src/views/Dashboard/RpsAdminDashboard.vue) as
 * source text: the proposal overview, recent submissions table and quick actions panel
 * were removed because the administrator manages accounts, while the screens they pointed
 * at stay routed. The risk guarded is the opposite: a removed section creeping back, the
 * removal taking a page or route with it, or another role's dashboard being touched.
 */
import test from 'node:test'
import assert from 'node:assert/strict'
import { existsSync, readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'

const read = (path) => readFileSync(fileURLToPath(new URL(path, import.meta.url)), 'utf8')
const exists = (path) => existsSync(fileURLToPath(new URL(path, import.meta.url)))

const DASHBOARD = read('../views/Dashboard/RpsAdminDashboard.vue')
const HUB = read('../views/Dashboard/Index.vue')
const ROUTER = read('../router/index.js')

test('the three removed sections are gone from the administrator dashboard', () => {
  for (const removed of [
    'Proposal Overview',
    'Total Proposals',
    'Pending Review',
    'Endorsed',
    'Completed',
    'RECENT SUBMISSIONS',
    'Quick Actions',
    'Manage User Accounts',
    'View All Proposals',
  ]) {
    assert.ok(
      !DASHBOARD.includes(removed),
      `the administrator dashboard must not render "${removed}"`,
    )
  }

  for (const removedClass of [
    'quick-actions-panel',
    'quick-action-row',
    'hub-btn',
    'table-review-btn',
    'status-badge',
    'purple-accent',
  ]) {
    assert.ok(
      !DASHBOARD.includes(removedClass),
      `"${removedClass}" must be gone with the section that used it`,
    )
  }
})

test('the code the removed sections used is gone with them', () => {
  // Those sections were the only readers of the proposal list, so the request and its
  // rendering helpers are dead code here; the endpoint itself is untouched.
  assert.ok(
    !DASHBOARD.includes("api.get('/api/proposals')"),
    'the dashboard must not request the proposal list',
  )

  for (const dead of [
    'totalProposals',
    'pendingProposals',
    'endorsedProposals',
    'completedProposals',
    'recentProposals',
    'formatStatus',
    'getStatusClass',
  ]) {
    assert.ok(!DASHBOARD.includes(dead), `${dead} must not be left behind`)
  }
})

test('what the administrator dashboard still does is intact', () => {
  for (const kept of [
    'Total Users',
    'Pending Approvals',
    'Active Users',
    'Rejected Users',
    'id="pending-approvals-title"',
    'Refresh Data',
    'view-all-btn',
    'to="/user-accounts"',
    'approveUser',
    'rejectUser',
    "api.get('/api/users')",
    'toast',
  ]) {
    assert.ok(DASHBOARD.includes(kept), `${kept} must still be part of the dashboard`)
  }
})

test('the pages the removed sections pointed at are all still routed', () => {
  for (const route of ['/user-accounts', 'rps-subproposal', 'notifications', 'rpsadmin-dash']) {
    assert.ok(ROUTER.includes(route), `the ${route} route must still exist`)
  }

  for (const view of [
    '../views/Admin/UserAccounts.vue',
    '../views/Rps/RpsSubmittedProposals.vue',
    '../views/Notifications/NotificationPage.vue',
  ]) {
    assert.ok(exists(view), `${view} must still exist`)
  }
})

test('every other role keeps its own dashboard', () => {
  for (const [role, component] of [
    ['OVCRIGE', 'OvcrigeDashboard'],
    ['PROPONENT', 'ProponentDashboard'],
    ['REC', 'RecDashboard'],
    ['RPS_STAFF', 'RpsStaffDashboard'],
    ['RPS_ADMIN', 'RpsAdminDashboard'],
    ['OVCAF', 'OvcafDashboard'],
    ['OC', 'OCDashboard'],
    ['DEAN', 'DeanDashboard'],
  ]) {
    assert.ok(
      HUB.includes(`<${component} v-if="loggedInUser.role === UserRole.${role}">`),
      `${role} must still render its own dashboard`,
    )
    assert.ok(
      exists(`../views/Dashboard/${component}.vue`),
      `${component}.vue must still exist`,
    )
  }
})
