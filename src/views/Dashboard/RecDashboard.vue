<template>
  <!--
    REC overview dashboard. Reuses the shared design layer (dashboard.css and
    endorsement.css) so it matches the Proponent and RPS dashboards.
  -->
  <div class="end-page end-page--fluid dash-page">
    <section class="dash-banner">
      <span class="dash-avatar" aria-hidden="true" v-html="icons.committee"></span>
      <div class="dash-banner-text">
        <h2 class="dash-banner-title">REC Dashboard</h2>
        <p class="dash-banner-sub">Research Ethics Committee</p>
      </div>
    </section>

    <section class="dash-stats">
      <div class="dash-stat dash-stat--indigo">
        <div class="dash-stat-head">
          <span class="dash-stat-icon" v-html="icons.proposals"></span>
          <span class="dash-stat-label">Submitted Proposals</span>
        </div>
        <div class="dash-stat-value">{{ totalAssigned }}</div>
      </div>

      <div class="dash-stat dash-stat--green">
        <div class="dash-stat-head">
          <span class="dash-stat-icon" v-html="icons.check"></span>
          <span class="dash-stat-label">Completed Reviews</span>
        </div>
        <div class="dash-stat-value">{{ completedReviews }}</div>
      </div>

      <div class="dash-stat dash-stat--amber">
        <div class="dash-stat-head">
          <span class="dash-stat-icon" v-html="icons.clock"></span>
          <span class="dash-stat-label">Pending Evaluation</span>
        </div>
        <div class="dash-stat-value">{{ pendingEvaluation }}</div>
      </div>
    </section>

    <div class="dash-row dash-row--main">
      <section class="dash-section">
        <header class="dash-section-head">
          <span class="dash-section-icon" v-html="icons.proposals"></span>
          <h3 class="dash-section-title">Latest Assigned Proposals</h3>
          <div class="dash-section-actions">
            <button class="section-link" @click="goToAssigned">
              <span>View All</span>
              <span class="section-link-arrow" aria-hidden="true">&rarr;</span>
            </button>
          </div>
        </header>

        <div class="end-table-scroll">
          <table class="end-table rec-table">
            <thead>
              <tr>
                <th>Title</th>
                <th>Proponent</th>
                <th>Date Submitted</th>
                <th>Status</th>
                <th class="text-right">Actions</th>
              </tr>
            </thead>

            <tbody v-if="latestProposals.length">
              <tr v-for="proposal in latestProposals" :key="proposal.id">
                <td class="cell-title">{{ proposal.projectTitle }}</td>

                <td>{{ proposal.proponent?.name }}</td>

                <td class="cell-id">{{ proposal.createdAt?.substring(0, 10) }}</td>

                <td>
                  <span class="end-badge" :class="statusTone(proposal.status)">
                    {{ proposalStatusLabel(proposal.status) }}
                  </span>
                </td>

                <td class="text-right">
                  <button v-if="proposal.status === 'UNDER_REVIEW'" class="end-btn is-view row-btn"
                    @click="goToReview(proposal.id)">
                    REVIEW
                  </button>

                  <button v-else class="end-btn is-view row-btn" @click="goToMeeting(proposal.id)">
                    VIEW
                  </button>
                </td>
              </tr>
            </tbody>

            <tbody v-else>
              <tr>
                <td colspan="5" class="rec-empty">
                  No submitted proposals.
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>

      <NotificationPreview class="dash-section" title="Notifications" :limit="5" view-all-to="/rec-notif"
        empty-text="No notifications." />
    </div>
  </div>
</template>

<script setup>
import api from '@/utils/api'
import NotificationPreview from '@/components/NotificationPreview.vue'
import { latestProposalSnippets } from '@/utils/dashboardProposals'
import { ref, computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { statusTone } from '@/utils/statusTone.js'
import { proposalStatusLabel } from '@/utils/proposalStatus.js'

// Shared design layer for the role dashboards (dashboard.css + endorsement.css); importing
// it changes only how this page looks.
import '@/assets/dashboard.css'
import '@/assets/endorsement.css'

/** Inline SVGs because the app ships no icon dependency; presentation only. */
const svg = (paths) =>
  `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" ` +
  `stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${paths}</svg>`

const icons = {
  committee: svg(
    '<path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2"/><circle cx="9" cy="7" r="4"/>' +
    '<path d="M22 21v-2a4 4 0 0 0-3-3.87"/><path d="M16 3.13a4 4 0 0 1 0 7.75"/>',
  ),
  proposals: svg(
    '<path d="M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8z"/>' +
    '<path d="M14 3v5h5"/><path d="M9 13h6M9 17h4"/>',
  ),
  check: svg('<circle cx="12" cy="12" r="9"/><path d="m8.5 12.5 2.5 2.5 4.5-5"/>'),
  clock: svg('<circle cx="12" cy="12" r="9"/><path d="M12 7.5V12l3 2"/>'),
  bell: svg(
    '<path d="M18 8a6 6 0 1 0-12 0c0 7-3 9-3 9h18s-3-2-3-9"/>' +
    '<path d="M13.7 21a2 2 0 0 1-3.4 0"/>',
  ),
}

/** Status pill tones come from the shared mapping (utils/statusTone.js); text is unchanged. */

const router = useRouter()

const proposals = ref([])

const latestProposals = computed(() =>
  latestProposalSnippets(proposals.value, { dateField: 'createdAt' }),
)

const totalAssigned = computed(() =>
  proposals.value.length
)

const completedReviews = computed(() =>
  proposals.value.filter(
    p =>
      p.status === 'REC_APPROVED' ||
      p.status === 'ENDORSED'
  ).length
)

const pendingEvaluation = computed(() =>
  proposals.value.filter(
    p =>
      p.status === 'UNDER_REVIEW'
  ).length
)

const loadDashboard = async () => {
  try {
    const proposalRes = await api.get('/api/proposals')
    const allProposals = proposalRes.data || []

    proposals.value = allProposals.filter(p =>
      p.status === 'UNDER_REVIEW' ||
      p.status === 'REC_APPROVED' ||
      p.status === 'REC_REJECTED'
    )
  } catch (err) {
    console.error(err)
  }
}

onMounted(loadDashboard)

const goToAssigned = () => {
  router.push('/assigned-proposals')
}

const goToReview = (id) => {
  router.push({ name: 'RecReviewForm', params: { id } })
}

const goToMeeting = (id) => {
  router.push({ name: 'RecMeetingDetails', params: { id } })
}
</script>

<style scoped>
/* The banner avatar carries an icon injected with v-html, so it is reached through :deep(). */
.dash-avatar :deep(svg) {
  width: 26px;
  height: 26px;
  stroke-width: 1.8;
}

.section-link {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 4px 6px;
  border-radius: 8px;
  background: transparent;
  color: #315bff;
  font-family: inherit;
  font-size: var(--ui-font-small);
  font-weight: var(--ui-weight-semibold);
  white-space: nowrap;
  transition: background-color 0.15s ease, color 0.15s ease;
}

.section-link:hover {
  background: #eef1ff;
  color: #1d40cc;
}

.section-link:focus-visible {
  outline: 2px solid #25245b;
  outline-offset: 2px;
}

.section-link-arrow {
  font-size: var(--ui-font-body);
  line-height: var(--ui-line-none);
}

/* The notifications card keeps its action on its own row, at the start. */
.notif-view-all {
  align-self: flex-start;
}

/* The shared .end-table is used as-is; only the header band, row alignment and compact row
   action are set here so the table lines up with the button beside it. */
/* The REC card is narrower than the other dashboard cards; the shared 720px fluid
   minimum forced a scrollbar and clipped the Actions label. Five columns fit at 620. */
.end-page--fluid .rec-table {
  min-width: 620px;
}

.rec-table th {
  background: #f6f7fd;
  color: #1c1a3c;
  font-weight: var(--ui-weight-semibold);
  white-space: nowrap;
}

.rec-table td {
  vertical-align: middle;
}

.rec-table tbody tr:hover td {
  background: #fafbff;
}

.rec-table th.text-right,
.rec-table td.text-right {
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

.rec-empty {
  padding: 24px 12px;
  text-align: center;
  color: var(--ui-text-muted);
}

/* A table row action is smaller than a page action. */
.row-btn {
  padding: 7px 14px;
  font-size: var(--ui-control-font-md);
}

@media (max-width: 560px) {
  .section-link {
    margin-left: 0;
  }
}
</style>