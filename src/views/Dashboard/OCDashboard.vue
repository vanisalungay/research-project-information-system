<template>
  <!--
    The Chancellor (Office of the Chancellor) dashboard.

    Only the presentation changed: the three counts and the two proposal lists are the same
    records, read from the same endpoints with the same status filters and bound to the same
    fields. The page reuses the shared design layer (assets/dashboard.css and
    assets/endorsement.css) - the same banner, cards, tables and pills the other role
    dashboards use - so every dashboard belongs to one design system.
  -->
  <div class="end-page end-page--fluid dash-page">
    <!-- ===================== HEADER ===================== -->
    <section class="dash-banner">
      <span class="dash-avatar" aria-hidden="true" v-html="icons.chancellor"></span>
      <div class="dash-banner-text">
        <h2 class="dash-banner-title">CHANCELLOR DASHBOARD</h2>
        <p class="dash-banner-sub">
          Office of the Chancellor — Final Approval, Budget Determination &amp; Special Orders (SO)
        </p>
      </div>
    </section>

    <!-- ===================== STATISTICS ===================== -->
    <section class="dash-stats">
      <div class="dash-stat dash-stat--amber">
        <div class="dash-stat-head">
          <span class="dash-stat-icon" v-html="icons.clock"></span>
          <span class="dash-stat-label">Pending Final Approval</span>
        </div>
        <div class="dash-stat-value">{{ stats.pending }}</div>
      </div>

      <div class="dash-stat dash-stat--green">
        <div class="dash-stat-head">
          <span class="dash-stat-icon" v-html="icons.check"></span>
          <span class="dash-stat-label">Approved / Released</span>
        </div>
        <div class="dash-stat-value">{{ stats.approved }}</div>
      </div>

      <div class="dash-stat dash-stat--blue">
        <div class="dash-stat-head">
          <span class="dash-stat-icon" v-html="icons.send"></span>
          <span class="dash-stat-label">Sent to OVCAF (Budget)</span>
        </div>
        <div class="dash-stat-value">{{ stats.sentToOvcaf }}</div>
      </div>
    </section>

    <!-- ===================== LOADING ===================== -->
    <section v-if="isLoading" class="dash-section">
      <div class="loading-state">
        <span class="loading-spinner"></span>
        <span>Loading proposals...</span>
      </div>
    </section>

    <template v-else>
      <!-- ===================== PROPOSALS FOR FINAL APPROVAL ===================== -->
      <section class="dash-section">
        <header class="dash-section-head">
          <span class="dash-section-icon" v-html="icons.proposals"></span>
          <h3 class="dash-section-title">Proposals for Final Approval</h3>
          <div class="dash-section-actions">
            <router-link v-if="filteredForFinalApproval.length > 5" class="end-btn is-link"
              :to="{ path: '/oc/proposals/final-approval', query: finalViewAllQuery }">
              View all
            </router-link>
          </div>
        </header>

        <!-- Search and filters apply only to this table, over its complete category. -->
        <div class="end-toolbar oc-filter-toolbar">
          <input v-model="finalFilters.search" type="text" class="end-input oc-search"
            placeholder="Search by proposal title or proponent..."
            aria-label="Search proposals for final approval" />
          <select v-model="finalFilters.college" class="end-select"
            aria-label="Filter proposals for final approval by college">
            <option value="All">All Colleges</option>
            <option v-for="college in finalColleges" :key="college" :value="college">{{ college }}</option>
          </select>
          <input v-model="finalFilters.from" type="date" class="end-input oc-date"
            aria-label="Submitted from" title="Submitted from" />
          <input v-model="finalFilters.to" type="date" class="end-input oc-date"
            aria-label="Submitted to" title="Submitted to" />
          <button type="button" class="end-btn is-link" @click="clearFinalFilters">Clear All</button>
        </div>

        <div v-if="filteredForFinalApproval.length > 0" class="end-table-scroll">
          <table class="end-table oc-table">
            <thead>
              <tr>
                <th>Proposal Title</th>
                <th>Proponent</th>
                <th>Date Submitted</th>
                <th>Status</th>
                <th class="text-right">Action</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="p in visibleForFinalApproval" :key="p.id">
                <td class="cell-title">{{ p.title }}</td>
                <td>{{ p.adviser }}</td>
                <td class="cell-id">{{ p.date }}</td>
                <td>
                  <span class="end-badge" :class="statusTone(p.status)">{{ proposalStatusLabel(p.status) }}</span>
                  <!-- An SO form saved without finalizing the approval. -->
                  <span v-if="isSoDraft(p)" class="end-badge is-draft draft-badge">SO Draft</span>
                </td>
                <td class="text-right">
                  <div class="row-actions">
                    <button class="end-btn is-view row-btn" @click="reviewProposal(p.id)">
                      Review &amp; Approve
                    </button>
                  </div>
                </td>
              </tr>
            </tbody>
          </table>
        </div>

        <p v-else class="dash-empty">
          {{ hasFinalFilters
            ? 'No proposals match your search or filters.'
            : 'No proposals currently awaiting final executive sign-off.' }}
        </p>
      </section>

      <!-- ===================== APPROVED & BUDGET-FORWARDED ===================== -->
      <section class="dash-section">
        <header class="dash-section-head">
          <span class="dash-section-icon" v-html="icons.funds"></span>
          <h3 class="dash-section-title">Approved &amp; Budget-Forwarded Proposals</h3>
          <div class="dash-section-actions">
            <router-link v-if="filteredApprovedProposals.length > 5" class="end-btn is-link"
              :to="{ path: '/oc/proposals/budget-forwarded', query: approvedViewAllQuery }">
              View all
            </router-link>
          </div>
        </header>

        <!-- Search and filters apply only to this table, over its complete category. -->
        <div class="end-toolbar oc-filter-toolbar">
          <input v-model="approvedFilters.search" type="text" class="end-input oc-search"
            placeholder="Search by proposal title or proponent..."
            aria-label="Search approved and budget-forwarded proposals" />
          <select v-model="approvedFilters.status" class="end-select"
            aria-label="Filter approved and budget-forwarded proposals by status">
            <option value="All">All Statuses</option>
            <option v-for="status in approvedStatusOptions" :key="status" :value="status">
              {{ proposalStatusLabel(status) }}
            </option>
          </select>
          <select v-model="approvedFilters.college" class="end-select"
            aria-label="Filter approved and budget-forwarded proposals by college">
            <option value="All">All Colleges</option>
            <option v-for="college in approvedColleges" :key="college" :value="college">{{ college }}</option>
          </select>
          <input v-model="approvedFilters.from" type="date" class="end-input oc-date"
            aria-label="Submitted from" title="Submitted from" />
          <input v-model="approvedFilters.to" type="date" class="end-input oc-date"
            aria-label="Submitted to" title="Submitted to" />
          <button type="button" class="end-btn is-link" @click="clearApprovedFilters">Clear All</button>
        </div>

        <div v-if="filteredApprovedProposals.length > 0" class="end-table-scroll">
          <table class="end-table oc-table">
            <thead>
              <tr>
                <th>Proposal Title</th>
                <th>Proponent</th>
                <th>Date Submitted</th>
                <th>Status</th>
                <th class="text-right">Action</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="p in visibleApprovedProposals" :key="p.id">
                <td class="cell-title">{{ p.title }}</td>
                <td>{{ p.adviser }}</td>
                <td class="cell-id">{{ p.date }}</td>
                <td>
                  <span class="end-badge" :class="statusTone(p.status)">{{ proposalStatusLabel(p.status) }}</span>
                </td>
                <td class="text-right">
                  <div class="row-actions">
                    <button class="end-btn is-view row-btn" @click="reviewProposal(p.id)">{{ proposalActionLabel(p.status) }}</button>
                  </div>
                </td>
              </tr>
            </tbody>
          </table>
        </div>

        <p v-else class="dash-empty">
          {{ hasApprovedFilters
            ? 'No proposals match your search or filters.'
            : 'Approved proposals and those forwarded to Finance/OVCAF for budget processing will appear here.' }}
        </p>
      </section>
    </template>

    <NotificationPreview
      title="Notifications"
      :limit="5"
      view-all-to="/oc-notification"
      empty-text="No notifications."
    />
  </div>
</template>

<script setup>
import { computed, reactive, ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import '@/assets/dashboard.css'
import '@/assets/endorsement.css'
import api from '@/utils/api'
import { latestProposalSnippets, sortProposalsNewestFirst } from '@/utils/dashboardProposals'
import NotificationPreview from '@/components/NotificationPreview.vue'
import { statusTone } from '@/utils/statusTone.js'
import { proposalActionLabel, proposalStatusLabel } from '@/utils/proposalStatus.js'
import { isSoDraft } from '@/utils/soDraft.js'

const router = useRouter()

/**
 * The icons of the page. They are inline SVGs on purpose: the application ships no icon
 * dependency, and one helper keeps every icon the same size, stroke and alignment. The map
 * is presentation only - no count or proposal depends on it.
 */
const svg = (paths) =>
  `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" ` +
  `stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${paths}</svg>`

const icons = {
  chancellor: svg(
    '<path d="M3 21h18"/><path d="M5 21V9l7-4 7 4v12"/>' +
      '<path d="M9 21v-4h6v4"/><path d="M10 12h4"/>',
  ),
  clock: svg('<circle cx="12" cy="12" r="9"/><path d="M12 7.5V12l3 2"/>'),
  check: svg('<circle cx="12" cy="12" r="9"/><path d="m8.5 12.5 2.5 2.5 4.5-5"/>'),
  send: svg('<path d="M22 2 11 13"/><path d="M22 2 15 22l-4-9-9-4z"/>'),
  proposals: svg(
    '<path d="M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8z"/>' +
      '<path d="M14 3v5h5"/><path d="M9 13h6M9 17h4"/>',
  ),
  funds: svg(
    '<circle cx="12" cy="12" r="9"/><path d="M12 7v10"/>' +
      '<path d="M14.5 9.5a2.5 2.5 0 0 0-2.5-2h-1a2 2 0 0 0 0 4h2a2 2 0 0 1 0 4h-1a2.5 2.5 0 0 1-2.5-2"/>',
  ),
}

/**
 * The status pill tone comes from the one shared mapping (utils/statusTone.js); the status
 * text shown stays exactly what the record carries.
 */

const stats = ref({ pending: 0, approved: 0, sentToOvcaf: 0 })
const forFinalApproval = ref([])
const approvedProposals = ref([])
const isLoading = ref(true)

/**
 * Each section has its own search and filters. They narrow the complete category array
 * already loaded for that section - not only the five rows on screen - and the preview is
 * then taken from the filtered result. "View all" opens the section's own listing route
 * and carries the active filters, so the listing starts on the same subset. The statistic
 * cards always use the complete lists.
 *
 * Both sections order by the actual submission date. `fallbackDateFields: []` makes the
 * order fall back only to the submission field itself: a record without one sorts last
 * instead of silently being ordered by an unrelated timestamp such as the last edit.
 */
const SUBMITTED_DATE_OPTIONS = { dateField: 'submittedAt', fallbackDateFields: [] }

const finalFilters = reactive({ search: '', college: 'All', from: '', to: '' })
const approvedFilters = reactive({ search: '', status: 'All', college: 'All', from: '', to: '' })

/** Matches the proposal title or the proponent (project leader) name. */
const searchMatches = (row, keyword) => {
  const needle = keyword.trim().toLowerCase()
  if (!needle) return true
  return [row.title, row.adviser].some(
    (value) => typeof value === 'string' && value.toLowerCase().includes(needle),
  )
}

/** Inclusive `yyyy-MM-dd` range over the actual submission date. */
const dateMatches = (row, from, to) => {
  const submitted = typeof row.submittedAt === 'string' ? row.submittedAt.substring(0, 10) : ''
  if (!submitted) return !from && !to
  if (from && submitted < from) return false
  if (to && submitted > to) return false
  return true
}

const filterRows = (rows, filters, { withStatus = false } = {}) =>
  rows.filter((row) => {
    if (!searchMatches(row, filters.search)) return false
    if (withStatus && filters.status !== 'All' && row.status !== filters.status) return false
    if (filters.college !== 'All' && row.college !== filters.college) return false
    return dateMatches(row, filters.from, filters.to)
  })

const distinctColleges = (rows) =>
  [
    ...new Set(
      rows
        .map((row) => row.college)
        .filter((value) => value && value.trim() && value !== 'Not specified'),
    ),
  ].sort((a, b) => a.localeCompare(b))

const filteredForFinalApproval = computed(() => filterRows(forFinalApproval.value, finalFilters))
const filteredApprovedProposals = computed(() =>
  filterRows(approvedProposals.value, approvedFilters, { withStatus: true }),
)

const finalColleges = computed(() => distinctColleges(forFinalApproval.value))
const approvedColleges = computed(() => distinctColleges(approvedProposals.value))
const approvedStatusOptions = computed(() => [
  ...new Set(approvedProposals.value.map((row) => row.status).filter(Boolean)),
])

const hasFinalFilters = computed(
  () =>
    Boolean(finalFilters.search.trim()) ||
    finalFilters.college !== 'All' ||
    Boolean(finalFilters.from) ||
    Boolean(finalFilters.to),
)
const hasApprovedFilters = computed(
  () =>
    Boolean(approvedFilters.search.trim()) ||
    approvedFilters.status !== 'All' ||
    approvedFilters.college !== 'All' ||
    Boolean(approvedFilters.from) ||
    Boolean(approvedFilters.to),
)

/** The query carried by each "View all" link: only the filters that are set. */
const finalViewAllQuery = computed(() => {
  const query = {}
  if (finalFilters.search.trim()) query.search = finalFilters.search.trim()
  if (finalFilters.college !== 'All') query.college = finalFilters.college
  if (finalFilters.from) query.from = finalFilters.from
  if (finalFilters.to) query.to = finalFilters.to
  return query
})
const approvedViewAllQuery = computed(() => {
  const query = {}
  if (approvedFilters.search.trim()) query.search = approvedFilters.search.trim()
  if (approvedFilters.status !== 'All') query.status = approvedFilters.status
  if (approvedFilters.college !== 'All') query.college = approvedFilters.college
  if (approvedFilters.from) query.from = approvedFilters.from
  if (approvedFilters.to) query.to = approvedFilters.to
  return query
})

const visibleForFinalApproval = computed(() =>
  latestProposalSnippets(filteredForFinalApproval.value, SUBMITTED_DATE_OPTIONS),
)
const visibleApprovedProposals = computed(() =>
  latestProposalSnippets(filteredApprovedProposals.value, SUBMITTED_DATE_OPTIONS),
)

const clearFinalFilters = () => {
  finalFilters.search = ''
  finalFilters.college = 'All'
  finalFilters.from = ''
  finalFilters.to = ''
}
const clearApprovedFilters = () => {
  approvedFilters.search = ''
  approvedFilters.status = 'All'
  approvedFilters.college = 'All'
  approvedFilters.from = ''
  approvedFilters.to = ''
}

/** The fields the draft badge and the document generator read from a list row. */
const soFields = (p) => ({
  soNumber: p.soNumber,
  soFileName: p.soFileName,
  soFilePath: p.soFilePath,
  soUploadedAt: p.soUploadedAt,
  needsBudget: p.needsBudget,
})

const loadDashboard = async () => {
  try {
    isLoading.value = true

    // Only proposals that are actually awaiting the Chancellor can be acted on.
    // REC_APPROVED and OVC_APPROVED belong to OVCRIGE's queue - listing them here
    // produced rows whose action buttons could only fail.
    //
    // `sort=submittedAt` is applied by the API before the response is returned, so the
    // order is the same for the five-item preview and for the full listing. The
    // frontend sort below repeats the same rule on the raw timestamps; it is not a
    // substitute for the server order.
    const [pendingRes, approvedRes] = await Promise.all([
      api.get('/api/proposals?statusIn=FOR_OC_APPROVAL&sort=submittedAt'),
      api.get('/api/proposals?statusIn=FOR_OVCAF_APPROVAL&statusIn=APPROVED&statusIn=READY_FOR_RELEASE&statusIn=RELEASED&sort=submittedAt'),
    ])

    const pendingData = Array.isArray(pendingRes.data) ? pendingRes.data : []
    const approvedData = Array.isArray(approvedRes.data) ? approvedRes.data : []

    stats.value.pending = pendingData.length
    stats.value.sentToOvcaf = approvedData.filter(p => p.status === 'FOR_OVCAF_APPROVAL').length
    stats.value.approved = approvedData.length

    // Keep the raw submission timestamp alongside the display date: the five-item
    // preview and the full-listing view both order by the moment the proposal was
    // actually submitted.
    forFinalApproval.value = sortProposalsNewestFirst(pendingData.map(p => ({
      id: p.id,
      title: p.projectTitle || 'Untitled Proposal',
      adviser: p.projectLeader || p.proponent?.name || 'Unknown',
      date: p.submittedAt?.substring(0, 10) || 'N/A',
      status: p.status,
      college: p.college || 'Not specified',
      submittedAt: p.submittedAt,
      ...soFields(p),
    })), SUBMITTED_DATE_OPTIONS)

    approvedProposals.value = sortProposalsNewestFirst(approvedData.map(p => ({
      id: p.id,
      title: p.projectTitle || 'Untitled Proposal',
      adviser: p.projectLeader || p.proponent?.name || 'Unknown',
      date: p.submittedAt?.substring(0, 10) || 'N/A',
      status: p.status,
      badgeClass: p.status === 'FOR_OVCAF_APPROVAL' ? 'budget' : 'approved',
      college: p.college || 'Not specified',
      submittedAt: p.submittedAt,
      ...soFields(p),
    })), SUBMITTED_DATE_OPTIONS)
  } catch (error) {
    console.error('Failed to load Chancellor dashboard:', error)
  } finally {
    isLoading.value = false
  }
}

const reviewProposal = (id) => {
  router.push(`/oc/final-approval/${id}`)
}

onMounted(loadDashboard)
</script>

<style scoped>
/* ============================================================================
   Chancellor dashboard presentation.

   The page reuses the shared design layer: assets/dashboard.css provides the welcome
   banner, the statistic cards and the section cards, and assets/endorsement.css provides
   the table, the status pills and the buttons. Only what is specific to this screen is
   declared here, so nothing can leak into another page.
   ============================================================================ */

/* The banner avatar carries an icon injected with v-html, so it is reached through :deep(). */
.dash-avatar :deep(svg) {
  width: 26px;
  height: 26px;
  stroke-width: 1.8;
}

/* ===== Status pills =====
   The tone colours are shared (assets/status.css); this page adds no palette of its own. */

/* ===== Tables =====
   The shared .end-table is used as it is; only the header band, the row alignment and the
   compact row action are set here so the table lines up with the button beside it. */
.oc-table th {
  background: #f6f7fd;
  color: #1c1a3c;
  font-weight: var(--ui-weight-semibold);
  white-space: nowrap;
}

.oc-table td {
  vertical-align: middle;
}

.oc-table tbody tr:hover td {
  background: #fafbff;
}

.oc-table th.text-right,
.oc-table td.text-right {
  text-align: right;
}

.cell-title {
  font-weight: var(--ui-weight-semibold);
  color: #1c1a3c;
}

.cell-id {
  font-size: var(--ui-font-small);
  color: #5b6484;
  white-space: nowrap;
}

/* ===== Section toolbars =====
   Each section owns its own search bar and filters (shared .end-toolbar layout). Only
   the widths differ from the shared defaults: the search field takes the remaining
   space and the two date fields size to their content. */
.oc-filter-toolbar {
  margin-bottom: 14px;
}

.oc-filter-toolbar .oc-search {
  flex: 1 1 260px;
  min-width: 220px;
  width: auto;
}

.oc-filter-toolbar .oc-date {
  width: auto;
  min-width: 150px;
}

/* A table row action is smaller than a page action. */
.row-btn {
  padding: 7px 14px;
  font-size: var(--ui-control-font-md);
}

/* The two row actions sit side by side and wrap on a narrow screen. */
.row-actions {
  display: inline-flex;
  align-items: center;
  justify-content: flex-end;
  gap: 8px;
  flex-wrap: wrap;
}

/* A draft badge sits beside the status pill. */
.draft-badge {
  margin-left: 8px;
}

/* A failed download is reported once, above the tables. */
.dash-error {
  margin: 0 0 16px;
  padding: 10px 14px;
  border-radius: 8px;
  background: #fef2f2;
  border: 1px solid #fecaca;
  color: #b91c1c;
  font-size: var(--ui-font-small);
  font-weight: var(--ui-weight-medium);
}

/* ===== Loading ===== */
.loading-state {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px 4px;
  color: var(--ui-text-muted);
  font-size: var(--ui-font-body);
}

.loading-spinner {
  width: 18px;
  height: 18px;
  border: 2px solid rgba(49, 91, 255, 0.25);
  border-top-color: #315bff;
  border-radius: 50%;
  animation: spin 0.8s linear infinite;
}

@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}

/* On a phone the toolbar fields stack instead of squeezing. */
@media (max-width: 720px) {
  .oc-filter-toolbar .oc-search,
  .oc-filter-toolbar .oc-date {
    flex: 1 1 100%;
    min-width: 0;
  }
}
</style>