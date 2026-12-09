<template>
  <div class="page">
    <!-- Back Navigation -->
    <div class="details-nav">
      <BackButton label="Back to Proposals List" to="/rps-proposal-monitoring" />
      <span class="view-indicator-pill">Monitoring Details Mode</span>
    </div>

    <div v-if="loading" class="error-card">
      <p>Loading proposal…</p>
    </div>

    <div v-else-if="proposal" class="details-content">
      <!-- Overall Summary Section (Top Section) -->
      <div class="summary-section">
        <div class="summary-grid">
          <div class="summary-info">
            <div class="title-row">
              <span class="category-badge">{{ summary.program }}</span>
              <span class="id-text">Proposal ID: {{ summary.documentId }}</span>
            </div>
            <h3 class="proposal-title">{{ summary.title }}</h3>

            <div class="details-grid">
              <div class="detail-item">
                <span class="label">Project Leader</span>
                <span class="value">{{ summary.leader }}</span>
              </div>
              <div class="detail-item">
                <span class="label">College / Department</span>
                <span class="value">{{ summary.college }} ({{ summary.department }})</span>
              </div>
              <div class="detail-item">
                <span class="label">Date Submitted</span>
                <span class="value">{{ summary.submittedAt }}</span>
              </div>
              <div class="detail-item">
                <span class="label">Current Office</span>
                <span class="value current-office-highlight">{{ summary.currentOffice }}</span>
              </div>
              <div class="detail-item">
                <span class="label">Overall Status</span>
                <span class="value overall-status-highlight">{{ summary.status }}</span>
              </div>
              <div class="detail-item">
                <span class="label">Approved Budget</span>
                <span class="value">{{ summary.budget }}</span>
              </div>
            </div>
          </div>

          <!-- Circular Progress Gauge -->
          <div class="progress-gauge-container">
            <div class="circular-progress">
              <svg class="progress-ring" width="125" height="125">
                <circle
                  class="progress-ring__background"
                  stroke="#e2e8f0"
                  stroke-width="10"
                  fill="transparent"
                  r="50"
                  cx="62.5"
                  cy="62.5"
                />
                <circle
                  class="progress-ring__circle"
                  stroke="#4f46e5"
                  stroke-width="10"
                  fill="transparent"
                  r="50"
                  cx="62.5"
                  cy="62.5"
                  :stroke-dasharray="strokeDasharray"
                  :stroke-dashoffset="strokeDashoffset"
                />
              </svg>
              <div class="progress-text-overlay">
                <span class="percentage">{{ progressPercentage }}%</span>
                <span class="text-label">Progress</span>
              </div>
            </div>
          </div>
        </div>
      </div>

      <!--
        The workflow timeline is the canonical one (components/ProposalWorkflowHistory.vue),
        backed by utils/proposalMonitoringTimeline.js. It renders OVCRIGE twice, OVCAF only
        when budget validation is required, and OC as the final approving office, and it
        reads the real /status-history rows so each decision is attributed to the office
        that actually made it.
      -->
      <ProposalWorkflowHistory v-if="proposal.id" :proposal="proposal" />
    </div>

    <!-- Error State -->
    <div v-else class="error-card">
      <div class="error-icon">⚠️</div>
      <h3>Proposal Not Found</h3>
      <p>The monitoring records for the requested proposal ID could not be located.</p>
      <BackButton label="Back to Proposals List" to="/rps-proposal-monitoring" />
    </div>
  </div>
</template>

<script>
import api from '@/utils/api'
import BackButton from '@/components/BackButton.vue'
import ProposalWorkflowHistory from '@/components/ProposalWorkflowHistory.vue'
import { buildMonitoringTimeline } from '@/utils/proposalMonitoringTimeline.js'
import { proposalStatusLabel } from '@/utils/proposalStatus.js'

/**
 * The office that holds a stage. It mirrors the map in ProposalWorkflowHistory.vue so the
 * summary card and the timeline below it name the same office for the same stage.
 */
const STAGE_OFFICE = {
  DRAFT: 'the Proponent',
  ORPS_REVIEW: 'ORPS',
  OVCRIGE_REVIEW: 'OVCRIGE',
  REC_REVIEW: 'REC',
  OVCRIGE_FINAL: 'OVCRIGE',
  OVCAF_APPROVAL: 'OVCAF',
  OC_APPROVAL: 'OC',
  IMPLEMENTATION: 'Implementation',
  MONITORING: 'ORPS',
  COMPLETED: null,
}

const formatDate = (value) => {
  if (!value) return '—'
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? '—' : date.toLocaleDateString()
}

const formatCurrency = (value) => {
  const amount = Number(value)
  return Number.isFinite(amount) ? `₱${amount.toLocaleString()}` : '—'
}

export default {
  name: 'ProposalMonitoringDetails',
  components: { BackButton, ProposalWorkflowHistory },

  data() {
    return {
      proposal: null,
      loading: true,
      error: false
    }
  },

  computed: {
    /**
     * The same canonical timeline the ProposalWorkflowHistory component renders. It is
     * built without the status history here because the summary only needs the status
     * the record carries; the component itself fetches the decision rows.
     */
    timeline() {
      return buildMonitoringTimeline(this.proposal || {}, [], {})
    },

    summary() {
      const proposal = this.proposal || {}
      return {
        program: proposal.program || proposal.college || 'Research Proposal',
        documentId: proposal.documentId || proposal.code || proposal.referenceNo || '—',
        title: proposal.projectTitle || proposal.title || 'Untitled Project',
        leader: proposal.projectLeader || proposal.proponent || '—',
        college: proposal.college || '—',
        department: proposal.department || '—',
        submittedAt: formatDate(proposal.submittedAt),
        currentOffice: this.currentOffice,
        status: this.overallStatus,
        budget: formatCurrency(proposal.budget)
      }
    },

    /** A returned or rejected proposal stays with the office that stopped it. */
    currentOffice() {
      const blocked = this.timeline.blocked
      if (blocked) return blocked.office
      const current = this.timeline.stages.find((stage) => stage.state === 'current')
      if (!current) return 'Completed'
      return STAGE_OFFICE[current.key] || current.label
    },

    overallStatus() {
      const blocked = this.timeline.blocked
      if (blocked) return blocked.kind === 'rejected' ? 'Rejected' : 'Returned for Revision'
      return proposalStatusLabel(this.proposal?.status) || '—'
    },

    progressPercentage() {
      return this.timeline.progress
    },

    strokeDasharray() {
      const radius = 50
      return 2 * Math.PI * radius
    },

    strokeDashoffset() {
      const percentage = this.progressPercentage
      const dasharray = this.strokeDasharray
      return dasharray - (percentage / 100) * dasharray
    }
  },

  methods: {
    async loadProposal() {
      this.loading = true
      this.error = false
      const id = this.$route?.params?.id
      try {
        const response = await api.get(`/api/proposals/${id}`)
        this.proposal = response.data || null
        this.error = !this.proposal
      } catch (error) {
        console.error('Failed to load monitored proposal:', error)
        this.proposal = null
        this.error = true
      } finally {
        this.loading = false
      }
    }
  },

  mounted() {
    this.loadProposal()
  }
}
</script>

<style scoped>
.page {
  padding: 30px;
  font-family: var(--ui-font-ui);
  background-color: #f8fafc;
  min-height: 100%;
  color: #1e293b;
  width: 100%;
  box-sizing: border-box;
}

.details-nav {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 20px;
}

/* The action colours are global (assets/actions.css). */
.view-indicator-pill {
  background-color: #e0e7ff;
  color: #4338ca;
  font-size: var(--ui-font-caption);
  font-weight: var(--ui-weight-semibold);
  padding: 4px 12px;
  border-radius: 20px;
  text-transform: uppercase;
  letter-spacing: var(--ui-tracking-caps);
}

.summary-section {
  background: linear-gradient(135deg, #ffffff 0%, #f8fafc 100%);
  border: 1px solid #e2e8f0;
  border-radius: 16px;
  padding: 24px;
  margin-bottom: 30px;
  box-shadow: 0 4px 15px rgba(0,0,0,0.02);
}

.summary-grid {
  display: grid;
  grid-template-columns: 1fr 160px;
  gap: 30px;
  align-items: center;
}

@media (max-width: 768px) {
  .summary-grid {
    grid-template-columns: 1fr;
  }
}

.title-row {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 8px;
}

.category-badge {
  background: #eff6ff;
  color: #1d4ed8;
  padding: 4px 10px;
  font-size: var(--ui-font-caption);
  font-weight: var(--ui-weight-semibold);
  border-radius: 6px;
}

.id-text {
  font-size: var(--ui-font-caption);
  font-weight: var(--ui-weight-medium);
  color: var(--ui-text-muted);
}

.proposal-title {
  font-size: var(--ui-font-section-title);
  font-weight: var(--ui-weight-semibold);
  color: #0f172a;
  margin: 0 0 18px 0;
  line-height: var(--ui-line-snug);
}

.details-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
  gap: 18px;
}

.detail-item {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.detail-item .label {
  font-size: var(--ui-font-label);
  color: var(--ui-text-muted);
  text-transform: uppercase;
  font-weight: var(--ui-weight-semibold);
  letter-spacing: var(--ui-tracking-caps);
}

.detail-item .value {
  font-size: var(--ui-font-body);
  color: #334155;
  font-weight: var(--ui-weight-medium);
}

.current-office-highlight {
  color: #4f46e5 !important;
  font-weight: var(--ui-weight-bold) !important;
}

.overall-status-highlight {
  color: #0f172a !important;
  font-weight: var(--ui-weight-semibold) !important;
  background: #e2e8f0;
  padding: 2px 6px;
  border-radius: 4px;
  display: inline-block;
}

.progress-gauge-container {
  display: flex;
  justify-content: center;
  align-items: center;
}

.circular-progress {
  position: relative;
  width: 125px;
  height: 125px;
}

.progress-ring__circle {
  transition: stroke-dashoffset 0.35s;
  transform: rotate(-90deg);
  transform-origin: 50% 50%;
}

.progress-text-overlay {
  position: absolute;
  top: 50%;
  left: 50%;
  transform: translate(-50%, -50%);
  display: flex;
  flex-direction: column;
  align-items: center;
}

.progress-text-overlay .percentage {
  font-size: var(--ui-font-small);
  font-weight: var(--ui-weight-bold);
  color: #0f172a;
}

.progress-text-overlay .text-label {
  font-size: var(--ui-font-caption);
  text-transform: uppercase;
  font-weight: var(--ui-weight-semibold);
  color: var(--ui-text-muted);
}

.error-card {
  background: white;
  border: 1px solid #e2e8f0;
  border-radius: 16px;
  padding: 40px;
  text-align: center;
  max-width: 500px;
  margin: 100px auto;
  box-shadow: 0 4px 12px rgba(0,0,0,0.05);
}

.error-icon {
  font-size: var(--ui-font-small);
  margin-bottom: 16px;
}

.error-card h3 {
  font-size: var(--ui-font-card-title);
  font-weight: var(--ui-weight-semibold);
  color: #0f172a;
  margin: 0 0 8px 0;
}

.error-card p {
  color: var(--ui-text-muted);
  font-size: var(--ui-font-small);
  margin: 0 0 24px 0;
}
</style>
