<template>
  <!--
    The OVCAF (Office of the Vice Chancellor for Admin and Finance) dashboard.

    OVCAF's responsibility under the corrected workflow is budget validation only:
    OVCRIGE decides whether a proposal carries a budget and forwards it here, OVCAF
    validates or returns it, and then forwards it to the Chancellor's Office. OVCAF
    never issues the implementation approval and never chooses the route, so the page
    shows only the budget-route proposals and names the Chancellor's Office as the
    office that owns the next step.
  -->
  <div class="end-page end-page--fluid dash-page">
    <!-- ===================== HEADER ===================== -->
    <section class="dash-banner">
      <span class="dash-avatar" aria-hidden="true" v-html="icons.office"></span>
      <div class="dash-banner-text">
        <h2 class="dash-banner-title">OVCAF DASHBOARD</h2>
        <p class="dash-banner-sub">Office of the Vice Chancellor for Admin and Finance</p>
      </div>
    </section>

    <!-- ===================== STATISTICS ===================== -->
    <section class="dash-stats">
      <div class="dash-stat dash-stat--amber">
        <div class="dash-stat-head">
          <span class="dash-stat-icon" v-html="icons.clock"></span>
          <span class="dash-stat-label">Awaiting Budget Validation</span>
        </div>
        <div class="dash-stat-value">{{ stats.forReview }}</div>
      </div>

      <div class="dash-stat dash-stat--blue">
        <div class="dash-stat-head">
          <span class="dash-stat-icon" v-html="icons.send"></span>
          <span class="dash-stat-label">Forwarded to OC</span>
        </div>
        <div class="dash-stat-value">{{ stats.forwardedToOc }}</div>
      </div>

      <div class="dash-stat dash-stat--green">
        <div class="dash-stat-head">
          <span class="dash-stat-icon" v-html="icons.check"></span>
          <span class="dash-stat-label">Approved for Implementation</span>
        </div>
        <div class="dash-stat-value">{{ stats.completed }}</div>
      </div>
    </section>

    <!-- ===================== PROPOSALS AWAITING OVCAF REVIEW ===================== -->
    <section class="dash-section">
      <header class="dash-section-head">
        <span class="dash-section-icon" v-html="icons.proposals"></span>
        <h3 class="dash-section-title">PROPOSALS AWAITING OVCAF REVIEW</h3>
        <div class="dash-section-actions">
          <router-link class="end-btn is-link" to="/ovcaf/proposals">View all</router-link>
        </div>
      </header>

      <div v-if="isLoading" class="loading-state">
        <span class="loading-spinner"></span>
        <span>Loading proposals...</span>
      </div>

      <div v-else-if="forReview.length > 0" class="end-table-scroll">
        <table class="end-table ovcaf-table">
          <thead>
            <tr>
              <th>Proposal Title</th>
              <th>Project Leader</th>
              <th>Status</th>
              <th class="text-right">Action</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="proposal in forReviewPreview" :key="proposal.id">
              <td class="cell-title">{{ proposal.title }}</td>
              <td>{{ proposal.proponent }}</td>
              <td>
                <span class="end-badge" :class="statusTone(proposal.status)">
                  {{ proposalStatusLabel(proposal.status) }}
                </span>
              </td>
              <td class="text-right">
                <button class="end-btn is-view row-btn" @click="$router.push(`/ovcaf/validate/${proposal.id}`)">
                  Review
                </button>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <p v-else class="dash-empty">No proposals awaiting OVCAF review.</p>
    </section>

    <!-- ===================== FORWARDED TO THE CHANCELLOR'S OFFICE ===================== -->
    <section class="dash-section">
      <header class="dash-section-head">
        <span class="dash-section-icon" v-html="icons.funds"></span>
        <h3 class="dash-section-title">FORWARDED TO THE CHANCELLOR'S OFFICE</h3>
        <div class="dash-section-actions">
          <router-link class="end-btn is-link" to="/ovcaf/proposals">View all</router-link>
        </div>
      </header>

      <div v-if="forwardedToOc.length > 0" class="end-table-scroll">
        <table class="end-table ovcaf-table">
          <thead>
            <tr>
              <th>Proposal Title</th>
              <th>Project Leader</th>
              <th>Status</th>
              <th class="text-right">Action</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="proposal in forwardedPreview" :key="proposal.id">
              <td class="cell-title">{{ proposal.title }}</td>
              <td>{{ proposal.proponent }}</td>
              <td>
                <span class="end-badge" :class="statusTone(proposal.status)">
                  {{ proposalStatusLabel(proposal.status) }}
                </span>
              </td>
              <td class="text-right">
                <button class="end-btn is-view row-btn" @click="$router.push(`/ovcaf/proposals/${proposal.id}`)">
                  {{ proposalActionLabel(proposal.status) }}
                </button>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <p v-else class="dash-empty">
        No proposals forwarded to the Chancellor's Office. OVCAF forwards a proposal there only
        after validating its budget; the Chancellor's Office makes the final approval.
      </p>
    </section>

    <NotificationPreview
      title="Notifications"
      :limit="5"
      view-all-to="/ovcaf-notification"
      empty-text="No notifications."
    />
  </div>
</template>

<script setup>
import { computed, ref, onMounted } from 'vue'
import '@/assets/dashboard.css'
import '@/assets/endorsement.css'
import api from '@/utils/api'
import { latestProposalSnippets, sortProposalsNewestFirst } from '@/utils/dashboardProposals'
import NotificationPreview from '@/components/NotificationPreview.vue'
import { statusTone } from '@/utils/statusTone.js'
import { proposalActionLabel, proposalStatusLabel } from '@/utils/proposalStatus.js'

/**
 * The icons of the page. They are inline SVGs on purpose: the application ships no icon
 * dependency, and one helper keeps every icon the same size, stroke and alignment. The map
 * is presentation only - no count or proposal depends on it.
 */
const svg = (paths) =>
  `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" ` +
  `stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${paths}</svg>`

const icons = {
  office: svg(
    '<path d="M3 21h18"/><path d="M5 21V7l7-4 7 4v14"/>' +
      '<path d="M9 21v-5h6v5"/><path d="M9 10h.01M15 10h.01M9 13h.01M15 13h.01"/>',
  ),
  clock: svg('<circle cx="12" cy="12" r="9"/><path d="M12 7.5V12l3 2"/>'),
  send: svg('<path d="M22 2 11 13"/><path d="M22 2 15 22l-4-9-9-4z"/>'),
  check: svg('<circle cx="12" cy="12" r="9"/><path d="m8.5 12.5 2.5 2.5 4.5-5"/>'),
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

const forReview = ref([])
const forwardedToOc = ref([])
const stats = ref({
  forReview: 0,
  forwardedToOc: 0,
  completed: 0
})
const isLoading = ref(true)

// The two previews show the five latest records; the full arrays above remain the
// source of the statistics and of the Inbox link.
const forReviewPreview = computed(() =>
  latestProposalSnippets(forReview.value, { dateField: 'updatedAt' }),
)
const forwardedPreview = computed(() =>
  latestProposalSnippets(forwardedToOc.value, { dateField: 'updatedAt' }),
)

/**
 * OVCAF only ever handles the budget route. OVCRIGE decides that route at its second
 * stage and forwards the proposal here; a needsBudget of FALSE went straight to the
 * Chancellor's Office and is never OVCAF's. A null flag is a record created before the
 * routing decision existed, and is treated as the budget route the way the backend's
 * OvcafService.isBudgetRouteProposal does.
 *
 * The three statuses below are the ones that already carry the budget decision. They
 * are checked first so a budget-route proposal stays OVCAF's after the flag changes.
 */
const BUDGET_ROUTE_STATUSES = ['FOR_OVCAF_APPROVAL', 'READY_FOR_RELEASE', 'RELEASED']
const isBudgetRouteProposal = (proposal) =>
  BUDGET_ROUTE_STATUSES.includes(proposal?.status) || proposal?.needsBudget !== false

const toSnippet = (p) => ({
  id: p.id,
  title: p.projectTitle || 'Untitled Project',
  proponent: p.projectLeader || 'Unknown Proponent',
  status: p.status,
  updatedAt: p.updatedAt,
  createdAt: p.createdAt
})

const loadDashboard = async () => {
  try {
    isLoading.value = true
    const response = await api.get('/api/proposals')
    const data = (response.data || []).filter(isBudgetRouteProposal)

    // Proposals OVCRIGE routed here and OVCAF has not yet acted on.
    stats.value.forReview = data.filter(p => p.status === 'FOR_OVCAF_APPROVAL').length

    // Proposals OVCAF has validated and forwarded to the Chancellor's Office for the
    // final approval. OVCAF does not approve implementation itself.
    stats.value.forwardedToOc = data.filter(p => p.status === 'FOR_OC_APPROVAL').length

    // Implementation approved - by the Chancellor's Office, after OVCAF's budget
    // validation and its own Special Order.
    stats.value.completed = data.filter(
      p => p.status === 'APPROVED' || p.status === 'READY_FOR_RELEASE' || p.status === 'RELEASED'
    ).length

    // Keep the raw timestamps so the preview and the Inbox view read newest first.
    forReview.value = sortProposalsNewestFirst(
      data.filter(p => p.status === 'FOR_OVCAF_APPROVAL').map(toSnippet),
      { dateField: 'updatedAt' },
    )

    forwardedToOc.value = sortProposalsNewestFirst(
      data.filter(p => p.status === 'FOR_OC_APPROVAL').map(toSnippet),
      { dateField: 'updatedAt' },
    )
  } catch (error) {
    console.error('Failed to load OVCAF metrics:', error)
  } finally {
    isLoading.value = false
  }
}

onMounted(loadDashboard)
</script>

<style scoped>
/* ============================================================================
   OVCAF dashboard presentation.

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
.ovcaf-table th {
  background: #f6f7fd;
  color: #1c1a3c;
  font-weight: var(--ui-weight-semibold);
  white-space: nowrap;
}

.ovcaf-table td {
  vertical-align: middle;
}

.ovcaf-table tbody tr:hover td {
  background: #fafbff;
}

.ovcaf-table th.text-right,
.ovcaf-table td.text-right {
  text-align: right;
}

.cell-title {
  font-weight: var(--ui-weight-semibold);
  color: #1c1a3c;
}

/* A table row action is smaller than a page action. */
.row-btn {
  padding: 7px 14px;
  font-size: var(--ui-control-font-md);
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

.empty-box {
  padding: 2rem;
  text-align: center;
  color: var(--text-muted);
}

/* Activity feed */
.activity-list {
  display: flex;
  flex-direction: column;
  gap: 1.25rem;
}

.act-item {
  display: flex;
  gap: 1rem;
}

.act-dot {
  width: 10px;
  height: 10px;
  border-radius: 50%;
  margin-top: 5px;
  flex-shrink: 0;
}

.dot-approved {
  background-color: var(--color-approved);
  box-shadow: 0 0 0 3px var(--color-approved-bg);
}



.dot-info {
  background-color: var(--color-info);
  box-shadow: 0 0 0 3px var(--color-info-bg);
}

.act-body {
  flex: 1;
  border-bottom: 1px solid #f1f5f9;
  padding-bottom: 1rem;
}

.act-item:last-child .act-body {
  border-bottom: none;
  padding-bottom: 0;
}

.act-meta {
  display: flex;
  justify-content: space-between;
  margin-bottom: 0.125rem;
}

.act-desc {
  font-size: var(--ui-font-small);
  font-weight: var(--ui-weight-medium);
  color: var(--text-primary);
  line-height: var(--ui-line-snug);
}

.act-link {
  color: var(--color-primary);
  font-weight: var(--ui-weight-semibold);
}

.act-link:hover {
  text-decoration: underline;
}

.act-note {
  margin-top: 0.375rem;
  font-size: var(--ui-font-caption);
  font-style: italic;
  color: var(--text-secondary);
  background: #f8fafc;
  border-left: 2px solid #cbd5e1;
  padding: 0.25rem 0.5rem;
  border-radius: 0 4px 4px 0;
}

</style>
