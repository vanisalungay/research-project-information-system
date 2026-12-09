<template>
  <div class="monitoring-page">
    <!-- Header -->
    <div class="page-header">
      <div>
        <h1>Proposal Monitoring</h1>
        <p class="subtitle">Track the live progress of your research proposals through the approval workflow</p>
      </div>
    </div>

    <!-- Stats Cards -->
    <div class="stats-grid">
      <div class="stat-card total">
        <div class="stat-info">
          <span class="stat-label">Total Proposals</span>
          <span class="stat-value">{{ totalProposals }}</span>
        </div>
        <div class="stat-icon">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><polyline points="14 2 14 8 20 8"/><line x1="16" y1="13" x2="8" y2="13"/><line x1="16" y1="17" x2="8" y2="17"/><polyline points="10 9 9 9 8 9"/></svg>
        </div>
      </div>
      <div class="stat-card progress">
        <div class="stat-info">
          <span class="stat-label">In Progress</span>
          <span class="stat-value">{{ inProgressCount }}</span>
        </div>
        <div class="stat-icon">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="10"/><polyline points="12 6 12 12 16 14"/></svg>
        </div>
      </div>
      <div class="stat-card approved">
        <div class="stat-info">
          <span class="stat-label">Approved</span>
          <span class="stat-value">{{ approvedCount }}</span>
        </div>
        <div class="stat-icon">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M22 11.08V12a10 10 0 1 1-5.93-9.14"/><polyline points="22 4 12 14.01 9 11.01"/></svg>
        </div>
      </div>
      <div class="stat-card implementation">
        <div class="stat-info">
          <span class="stat-label">Implementation</span>
          <span class="stat-value">{{ implementationCount }}</span>
        </div>
        <div class="stat-icon">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="10"/><polygon points="10 8 16 12 10 16 10 8"/></svg>
        </div>
      </div>
    </div>

    <!-- Filters -->
    <div class="filters-card">
      <div class="filters-row">
        <div class="filter-group">
          <label>Search</label>
          <input v-model="searchQuery" type="text" placeholder="Search by title or ID..." class="form-input" />
        </div>
        <div class="filter-group">
          <label>Filter by Status</label>
          <select v-model="statusFilter" class="form-select">
            <option value="">All Statuses</option>
            <option value="DRAFT">{{ proposalStatusLabel('DRAFT') }}</option>
            <option value="FOR REVIEW">{{ proposalStatusLabel('FOR REVIEW') }}</option>
            <option value="ENDORSED">{{ proposalStatusLabel('ENDORSED') }}</option>
            <option value="UNDER_REVIEW">{{ proposalStatusLabel('UNDER_REVIEW') }}</option>
            <option value="REC_APPROVED">{{ proposalStatusLabel('REC_APPROVED') }}</option>
            <option value="FOR_OVCAF_APPROVAL">{{ proposalStatusLabel('FOR_OVCAF_APPROVAL') }}</option>
            <option value="FOR_OC_APPROVAL">{{ proposalStatusLabel('FOR_OC_APPROVAL') }}</option>
            <option value="APPROVED">{{ proposalStatusLabel('APPROVED') }}</option>
            <option value="READY_FOR_RELEASE">{{ proposalStatusLabel('READY_FOR_RELEASE') }}</option>
            <option value="COMPLETED">{{ proposalStatusLabel('COMPLETED') }}</option>
            <option value="RELEASED">{{ proposalStatusLabel('RELEASED') }}</option>
            <option value="RPS_RETURNED">{{ proposalStatusLabel('RPS_RETURNED') }}</option>
            <option value="REC_REVISION">{{ proposalStatusLabel('REC_REVISION') }}</option>
            <option value="RETURNED_TO_RPS">{{ proposalStatusLabel('RETURNED_TO_RPS') }}</option>
            <option value="REVISION">{{ proposalStatusLabel('REVISION') }}</option>
            <option value="RETURNED">{{ proposalStatusLabel('RETURNED') }}</option>
            <option value="REJECTED">{{ proposalStatusLabel('REJECTED') }}</option>
          </select>
        </div>
        <div class="filter-group btn-group">
          <button class="btn-clear" @click="clearFilters">Clear Filters</button>
        </div>
      </div>
    </div>

    <!-- Loading State -->
    <div v-if="loading" class="loading-state">
      <div class="spinner"></div>
      <p>Loading your proposals...</p>
    </div>

    <!-- Error State -->
    <div v-else-if="error" class="error-state">
      <p>{{ error }}</p>
      <button class="btn-secondary" @click="fetchProposals">Retry</button>
    </div>

    <!-- Proposals List -->
    <template v-else-if="filteredProposals.length > 0">
      <div class="proposals-list">
        <div v-for="proposal in pageItems" :key="proposal.id" class="proposal-card">
        <!-- Card Header -->
        <div class="card-header">
          <div class="header-left">
            <h3 class="proposal-title">{{ proposal.projectTitle || 'Untitled Project' }}</h3>
            <span class="proposal-id">{{ proposal.documentId || proposal.proposalCode || '—' }}</span>
          </div>
          <div class="header-right">
            <span :class="['status-badge', statusTone(proposal.status)]">
              {{ formatStatus(proposal.status) }}
            </span>
          </div>
        </div>

        <!-- Card Body -->
        <div class="card-body">
          <div class="proposal-meta">
            <span><strong>Project Leader:</strong> {{ proposal.projectLeader || 'N/A' }}</span>
            <span><strong>College:</strong> {{ proposal.college || 'N/A' }}</span>
            <span><strong>Submitted:</strong> {{ formatDate(proposal.createdAt) }}</span>
          </div>

          <!-- Progress Timeline -->
          <div class="timeline-container">
            <div class="timeline-header">
              <span class="timeline-title">Progress Timeline</span>
              <span class="timeline-progress">{{ timelineFor(proposal).progress }}% Complete</span>
            </div>
            <div class="timeline" :style="{ '--stage-count': timelineFor(proposal).stages.length }">
              <div class="timeline-track" aria-hidden="true">
                <div class="timeline-track-fill" :style="{ width: timelineFor(proposal).progress + '%' }"></div>
              </div>

              <div v-for="(stage, index) in timelineFor(proposal).stages" :key="stage.key"
                :class="['timeline-step', stage.state]">
                <div class="step-dot">
                  <span v-if="stage.state === 'completed' || stage.state === 'approved'" class="check-icon">✓</span>
                  <span v-else-if="stage.state === 'returned' || stage.state === 'rejected'" class="alert-icon">!</span>
                  <span v-else-if="stage.state === 'current'" class="current-icon">●</span>
                  <span v-else class="step-number">{{ index + 1 }}</span>
                </div>
                <div class="step-label">{{ stage.label }}</div>
              </div>
            </div>
            <p v-if="timelineFor(proposal).blocked" class="timeline-note danger">
              {{ blockedNote(timelineFor(proposal)) }}
            </p>
            <p v-else-if="timelineFor(proposal).lastReturn" class="timeline-note">
              {{ lastReturnNote(timelineFor(proposal)) }}
            </p>
          </div>

          <!-- Progress Bar -->
          <div class="progress-bar-container">
            <div class="progress-bar">
              <div class="progress-fill" :style="{ width: timelineFor(proposal).progress + '%' }"></div>
            </div>
          </div>
        </div>

        <!-- Card Actions -->
        <div class="card-actions">
          <button class="btn-view" @click="viewDetails(proposal.id)">
            View Details
          </button>
          <button
            v-if="isEligibleForReports(proposal)"
            class="btn-upload btn-primary"
            :disabled="openingReportId === proposal.id"
            @click="openQuarterlyReport(proposal)"
          >
            {{ openingReportId === proposal.id ? 'Opening…' : 'Create Quarterly Report' }}
          </button>
          <button v-if="proposal.status === 'RPS_RETURNED'" class="btn-revise btn-primary" @click="submitRevision(proposal.id)">
            Submit Revision
          </button>
        </div>
      </div>
      </div>
      <PaginationBar
        :page="page"
        :page-size="pageSize"
        :total="filteredProposals.length"
        item-label="proposal"
        item-label-plural="proposals"
        @update:page="setPage"
        @update:page-size="setPageSize"
      />
    </template>

    <!-- Empty State -->
    <div v-else class="empty-state">
      <div class="empty-icon"></div>
      <h3>No Proposals Found</h3>
      <p v-if="searchQuery || statusFilter">Try adjusting your search or filter criteria.</p>
      <p v-else>You haven't submitted any proposals yet. Start by creating a new proposal.</p>
      <button v-if="!searchQuery && !statusFilter" class="btn-primary" @click="$router.push('/proposals')">
        + Create New Proposal
      </button>
    </div>

    <!-- Upload Modal -->
    <div v-if="showUploadModal" class="modal-overlay" @click.self="closeUploadModal">
      <div class="modal-content">
        <div class="modal-header">
          <h2>Upload Project Reports</h2>
          <button class="close-btn" @click="closeUploadModal">✕</button>
        </div>
        <div class="modal-body">
          <p class="modal-subtitle">Upload quarterly progress and financial reports for your project</p>

          <!-- Quarterly Progress Report -->
          <div class="upload-section">
            <h3>Quarterly Progress Report</h3>
            <p class="upload-desc">Upload your quarterly progress report (PDF, DOC, DOCX)</p>
            <div class="upload-area" @click="$refs.quarterlyFile.click()">
              <div v-if="!quarterlyReport" class="upload-placeholder">
                <span class="upload-icon"></span>
                <span>Click to select file</span>
              </div>
              <div v-else class="file-selected">
                <span>{{ quarterlyReport.name }}</span>
                <button class="remove-file" @click.stop="quarterlyReport = null">✕</button>
              </div>
            </div>
            <input ref="quarterlyFile" type="file" accept=".pdf,.doc,.docx" @change="handleQuarterlyFile" hidden />
          </div>

          <!-- Financial Report -->
          <div class="upload-section">
            <h3>Financial Report</h3>
            <p class="upload-desc">Upload your financial report (PDF, DOC, DOCX, XLS, XLSX)</p>
            <div class="upload-area" @click="$refs.financialFile.click()">
              <div v-if="!financialReport" class="upload-placeholder">
                <span class="upload-icon"></span>
                <span>Click to select file</span>
              </div>
              <div v-else class="file-selected">
                <span>{{ financialReport.name }}</span>
                <button class="remove-file" @click.stop="financialReport = null">✕</button>
              </div>
            </div>
            <input ref="financialFile" type="file" accept=".pdf,.doc,.docx,.xls,.xlsx" @change="handleFinancialFile"
              hidden />
          </div>

          <!-- Report Period -->
          <div class="form-group">
            <label>Report Period</label>
            <select v-model="reportPeriod" class="form-select">
              <option value="">Select Quarter</option>
              <option value="Q1">Quarter 1</option>
              <option value="Q2">Quarter 2</option>
              <option value="Q3">Quarter 3</option>
              <option value="Q4">Quarter 4</option>
              <option value="FINAL">Final Report</option>
            </select>
          </div>

          <!-- Remarks -->
          <div class="form-group">
            <label>Remarks (Optional)</label>
            <textarea v-model="reportRemarks" placeholder="Add any notes or remarks about this report submission..."
              rows="3" class="form-textarea"></textarea>
          </div>
        </div>
        <div class="modal-footer">
          <button class="btn-secondary" @click="closeUploadModal">Cancel</button>
          <button class="btn-primary" @click="submitReports" :disabled="!quarterlyReport && !financialReport">
            {{ uploading ? 'Uploading...' : 'Submit Reports' }}
          </button>
        </div>
      </div>
    </div>

    <!-- Success Toast -->
    <div v-if="showSuccess" class="toast success">
      {{ successMessage }}
    </div>

    <ConfirmDialog v-if="dialogState.show" v-bind="dialogState" @confirm="dialogState.onConfirm"
      @cancel="dialogState.onCancel" @close="dialogState.show = false" />
  </div>
</template>

<script setup>
import { ref, computed, onMounted, watch } from 'vue'
import { useRouter } from 'vue-router'
import api from '@/utils/api'
import { currentUserId } from '@/utils/session'
import { useQuarterlyReportLauncher } from '@/composables/useQuarterlyReportLauncher'
import { usePagination } from '@/composables/usePagination.js'
import PaginationBar from '@/components/PaginationBar.vue'
import { statusTone } from '@/utils/statusTone.js'
import { isForReviewStatus, proposalStatusLabel, proposalStatusMatches } from '@/utils/proposalStatus.js'
import { buildMonitoringTimeline } from '@/utils/proposalMonitoringTimeline.js'
import { IMPLEMENTATION_STATUSES } from '@/utils/quarterlyReport'
import ConfirmDialog from '@/components/ConfirmDialog.vue'
import { useDialog } from '@/composables/useDialog'

const { dialogState, showAlert, showConfirm } = useDialog()

const router = useRouter()

// The "approved for implementation" statuses come from the shared quarterly-report
// rule, so the dashboard count and the Create Quarterly Report action can never
// disagree about which projects are in implementation.

// Data
const proposals = ref([])
const loading = ref(true)
const error = ref(null)
const searchQuery = ref('')
const statusFilter = ref('')

// Upload Modal
const showUploadModal = ref(false)
const selectedProposalId = ref(null)
const quarterlyReport = ref(null)
const financialReport = ref(null)
const reportPeriod = ref('')
const reportRemarks = ref('')
const uploading = ref(false)

// Success Toast
const showSuccess = ref(false)
const successMessage = ref('')

// Computed
const totalProposals = computed(() => proposals.value.length)

// Each card's timeline, keyed by proposal id. The stored status alone cannot say
// where a returned proposal stopped or whether the Dean endorsed it, so the
// timeline is rebuilt from the proposal, its real status history and its linked
// endorsement. Until those requests resolve (or if they fail) the status-only
// timeline from buildMonitoringTimeline is used, which already keeps a returned
// proposal at the office it reached instead of showing it back at Draft.
const loadedTimelines = ref({})
let timelineBatch = 0

const timelines = computed(() => {
  const map = {}
  for (const proposal of proposals.value) {
    map[proposal.id] = loadedTimelines.value[proposal.id] ?? buildMonitoringTimeline(proposal)
  }
  return map
})

const timelineFor = (proposal) =>
  timelines.value[proposal.id] ?? buildMonitoringTimeline(proposal)

const blockedNote = (timeline) => {
  const { office, stageLabel, kind } = timeline.blocked
  return kind === 'rejected'
    ? `Rejected by ${office} at the ${stageLabel} stage.`
    : `Returned by ${office} at the ${stageLabel} stage.`
}

const lastReturnNote = (timeline) => {
  const { office, kind, stageLabel } = timeline.lastReturn
  return kind === 'rejected'
    ? `Previously rejected by ${office} at the ${stageLabel} stage; the proposal has since moved forward.`
    : `Previously returned by ${office} at the ${stageLabel} stage; the proposal was resubmitted and is back in progress.`
}

const inProgressCount = computed(() =>
  proposals.value.filter(p =>
    isForReviewStatus(p.status) ||
    ['ENDORSED', 'UNDER_REVIEW', 'REC_APPROVED', 'FOR_OVCAF_APPROVAL', 'FOR_OC_APPROVAL'].includes(p.status)
  ).length
)

const approvedCount = computed(() =>
  proposals.value.filter(p => ['APPROVED', 'RELEASED', 'COMPLETED'].includes(p.status)).length
)

const implementationCount = computed(() =>
  proposals.value.filter(p => IMPLEMENTATION_STATUSES.includes(p.status)).length
)

const filteredProposals = computed(() => {
  let result = [...proposals.value]

  if (searchQuery.value) {
    const term = searchQuery.value.toLowerCase()
    result = result.filter(p =>
      (p.projectTitle || '').toLowerCase().includes(term) ||
      String(p.id).includes(term)
    )
  }

  if (statusFilter.value) {
    result = result.filter(p => proposalStatusMatches(p.status, statusFilter.value))
  }

  return result.sort((a, b) => new Date(b.createdAt) - new Date(a.createdAt))
})

// The shared pager shows ten proposals by default; a new search or status filter is a
// new result set and returns to its first page.
const { page, pageSize, pageItems, setPage, setPageSize, reset } =
  usePagination(filteredProposals)
watch([searchQuery, statusFilter], reset)

// Methods
const fetchProposals = async () => {
  loading.value = true
  error.value = null
  proposals.value = []

  try {
    const requestUserId = currentUserId()
    if (!requestUserId) {
      error.value = 'Please log in to view your proposals.'
      return
    }

    // The backend scopes this response to the authenticated proponent, so the
    // list already contains only the current user's proposals.
    const res = await api.get('/api/proposals')
    // Discard a response if the session changed while it was in flight.
    if (currentUserId() !== requestUserId) return
    proposals.value = Array.isArray(res.data) ? res.data : []
    loadedTimelines.value = {}
    // Cards render immediately with the status-only timeline; the real history
    // and endorsement fill in as their requests resolve.
    void loadTimelines(proposals.value, requestUserId, ++timelineBatch)
  } catch (err) {
    console.error('Failed to fetch proposals:', err)
    error.value = 'Failed to load proposals. Please try again.'
    proposals.value = []
  } finally {
    loading.value = false
  }
}

// Rebuild one proposal's timeline from its real workflow records. The status
// history says where the proposal has actually been (a return keeps the office
// it reached), and the linked endorsement says whether the Dean signed off —
// ENDORSED on its own only means RPS forwarded the proposal to OVCRIGE.
const fetchTimeline = async (proposal) => {
  const [historyResult, endorsementResult] = await Promise.allSettled([
    api.get(`/api/proposals/${proposal.id}/status-history`),
    proposal.endorsementRequestId
      ? api.get(`/api/endorsements/${proposal.endorsementRequestId}`)
      : Promise.resolve(null),
  ])

  const history = historyResult.status === 'fulfilled' ? historyResult.value.data : []
  const endorsement =
    endorsementResult.status === 'fulfilled' ? endorsementResult.value?.data ?? null : null

  return buildMonitoringTimeline(proposal, history, { endorsement })
}

const loadTimelines = async (list, requestUserId, batch) => {
  const results = await Promise.all(
    list.map(async (proposal) => {
      try {
        return [proposal.id, await fetchTimeline(proposal)]
      } catch (err) {
        console.warn(`Failed to load the timeline for proposal ${proposal.id}:`, err)
        return [proposal.id, buildMonitoringTimeline(proposal)]
      }
    }),
  )

  // Ignore a batch that a newer fetch or a session change has superseded.
  if (batch !== timelineBatch || currentUserId() !== requestUserId) return

  const next = {}
  for (const [id, timeline] of results) next[id] = timeline
  loadedTimelines.value = next
}

const formatStatus = (status) => proposalStatusLabel(status) || 'Unknown'

const formatDate = (dateStr) => {
  if (!dateStr) return 'N/A'
  return new Date(dateStr).toLocaleDateString('en-US', {
    year: 'numeric',
    month: 'short',
    day: 'numeric'
  })
}

const clearFilters = () => {
  searchQuery.value = ''
  statusFilter.value = ''
}

const viewDetails = (id) => {
  router.push({ name: 'ProponentDetiailedProp', query: { id } })
}

// The same launcher the proposal details page uses, so eligibility and the
// target report form cannot diverge between the two entry points.
const { openingReportId, canCreateQuarterlyReport, openQuarterlyReport } =
  useQuarterlyReportLauncher()

// One shared rule with the proposal details page and the quarterly-report pages:
// approved for implementation AND an issued SO.
const isEligibleForReports = canCreateQuarterlyReport

const submitRevision = (id) => {
  router.push(`/submit-revision/${id}`)
}

const openUploadModal = (id) => {
  selectedProposalId.value = id
  showUploadModal.value = true
  quarterlyReport.value = null
  financialReport.value = null
  reportPeriod.value = ''
  reportRemarks.value = ''
}

const closeUploadModal = () => {
  showUploadModal.value = false
  selectedProposalId.value = null
}

const handleQuarterlyFile = (event) => {
  quarterlyReport.value = event.target.files[0] || null
}

const handleFinancialFile = (event) => {
  financialReport.value = event.target.files[0] || null
}

const submitReports = async () => {
  if (!quarterlyReport.value && !financialReport.value) {
    await showAlert('Please select at least one file to upload.', { type: 'warning', title: 'No Files Selected' })
    return
  }

  if (!reportPeriod.value) {
    await showAlert('Please select a report period.', { type: 'warning', title: 'Period Required' })
    return
  }

  const files = [quarterlyReport.value?.name, financialReport.value?.name].filter(Boolean)
  const confirmed = await showConfirm(
    `Submit ${files.length} report file${files.length === 1 ? '' : 's'} for ${reportPeriod.value}? ` +
      'The uploaded reports will be recorded against this project.',
    { title: 'Submit Reports', type: 'warning', confirmText: 'Submit Reports' },
  )
  if (!confirmed) return

  uploading.value = true

  try {
    const formData = new FormData()
    formData.append('proposalId', selectedProposalId.value)
    formData.append('period', reportPeriod.value)
    formData.append('remarks', reportRemarks.value)

    if (quarterlyReport.value) {
      formData.append('quarterlyReport', quarterlyReport.value)
    }
    if (financialReport.value) {
      formData.append('financialReport', financialReport.value)
    }

    await api.post('/api/reports/upload', formData, {
      headers: { 'Content-Type': 'multipart/form-data' }
    })

    showSuccess.value = true
    successMessage.value = 'Reports uploaded successfully!'
    closeUploadModal()

    setTimeout(() => {
      showSuccess.value = false
    }, 3000)
  } catch (err) {
    // A failed upload is reported as failed. It must never be shown as a success: the
    // reports would then be missing from the project record with no indication why.
    console.error('Upload failed:', err)
    const message =
      err?.response?.data?.error ||
      'The reports could not be uploaded. Please check the files and try again.'
    await showAlert(message, { type: 'error', title: 'Upload Failed' })
  } finally {
    uploading.value = false
  }
}

onMounted(fetchProposals)
</script>

<style scoped>
.monitoring-page {
  padding: 24px;
  background: #f8fafc;
  min-height: 100%;
}

/* Header */
.page-header {
  margin-bottom: 24px;
}

.page-header h1 {
  font-size: var(--ui-font-page-title);
  font-weight: var(--ui-weight-bold);
  color: #0f172a;
  margin: 0;
}

.subtitle {
  color: var(--ui-text-muted);
  margin: 4px 0 0;
  font-size: var(--ui-font-small);
}

/* Stats Grid */
.stats-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 16px;
  margin-bottom: 24px;
}

.stat-card {
  background: white;
  border: 1px solid #e2e8f0;
  border-radius: 12px;
  padding: 16px 20px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  box-shadow: 0 1px 2px rgba(0, 0, 0, 0.04);
}

/* Left accent colors */
.stat-card.total {
  border-left: 4px solid #475569;
}

.stat-card.progress {
  border-left: 4px solid #f59e0b;
}

.stat-card.approved {
  border-left: 4px solid #22c55e;
}

.stat-card.implementation {
  border-left: 4px solid #4f46e5;
}

.stat-info {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.stat-label {
  font-size: var(--ui-font-label);
  font-weight: var(--ui-weight-semibold);
  color: var(--ui-text-muted);
}

.stat-value {
  font-size: var(--ui-font-stat);
  font-weight: var(--ui-weight-bold);
  color: #0f172a;
  line-height: var(--ui-line-display);
}

.stat-icon {
  width: 42px;
  height: 42px;
  border-radius: 10px;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.stat-icon svg {
  width: 20px;
  height: 20px;
}

/* Icon treatments */
.stat-card.total .stat-icon {
  background: #f1f5f9;
  color: #475569;
}

.stat-card.progress .stat-icon {
  background: #fef3c7;
  color: #b45309;
}

.stat-card.approved .stat-icon {
  background: #dcfce7;
  color: #166534;
}

.stat-card.implementation .stat-icon {
  background: #e0e7ff;
  color: #4338ca;
}

/* Filters */
.filters-card {
  background: white;
  border: 1px solid #e2e8f0;
  border-radius: 12px;
  padding: 16px;
  margin-bottom: 24px;
}

.filters-row {
  display: flex;
  gap: 16px;
  align-items: flex-end;
}

.filter-group {
  display: flex;
  flex-direction: column;
  gap: 6px;
  flex: 1;
}

.filter-group.btn-group {
  flex: 0 0 auto;
}

.filter-group label {
  font-size: var(--ui-font-label);
  font-weight: var(--ui-weight-semibold);
  text-transform: uppercase;
  color: var(--ui-text-muted);
}

.form-input,
.form-select {
  border: 1px solid #cbd5e1;
  border-radius: 8px;
  padding: 10px 14px;
  font-size: var(--ui-font-small);
  height: 42px;
  background: #f8fafc;
}

.form-input:focus,
.form-select:focus {
  border-color: #4f46e5;
  outline: none;
  background: white;
}

.form-textarea {
  border: 1px solid #cbd5e1;
  border-radius: 8px;
  padding: 10px 14px;
  font-size: var(--ui-font-small);
  background: #f8fafc;
  resize: vertical;
  width: 100%;
}

.btn-clear {
  padding: 10px 20px;
  background: #e2e8f0;
  border: 1px solid #cbd5e1;
  border-radius: 8px;
  font-size: var(--ui-control-font-md);
  font-weight: var(--ui-weight-semibold);
  cursor: pointer;
  height: 42px;
}

.btn-clear:hover {
  background: #cbd5e1;
}

/* Loading & Error */
.loading-state,
.error-state {
  text-align: center;
  padding: 60px 20px;
}

.spinner {
  width: 40px;
  height: 40px;
  border: 4px solid #e2e8f0;
  border-top-color: #4f46e5;
  border-radius: 50%;
  animation: spin 0.8s linear infinite;
  margin: 0 auto 16px;
}

@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}

.error-state p {
  color: #dc2626;
  margin-bottom: 16px;
}

/* Proposals List */
.proposals-list {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.proposal-card {
  background: white;
  border: 1px solid #e2e8f0;
  border-radius: 12px;
  overflow: hidden;
}

.card-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  padding: 16px 20px;
  background: white;
  border-bottom: 1px solid #e2e8f0;
}

.header-left {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 4px;
}

.proposal-id {
  font-family: var(--ui-font-mono);
  font-size: var(--ui-font-caption);
  color: var(--ui-text-muted);
}

.proposal-title {
  font-size: var(--ui-font-section-title);
  font-weight: var(--ui-weight-semibold);
  color: #0f172a;
  margin: 0;
}

.status-badge {
  padding: 6px 12px;
  border-radius: 20px;
  font-size: var(--ui-font-caption);
  font-weight: var(--ui-weight-semibold);
}

/* The `.is-*` tone colours come from the shared status system (assets/status.css). */

.card-body {
  padding: 20px;
}

.proposal-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 24px;
  margin-bottom: 20px;
  font-size: var(--ui-font-caption);
  color: #475569;
}

/* Timeline */
.timeline-container {
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
  padding: 16px;
  margin-bottom: 20px;
}

.timeline-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12px;
}

.timeline-title {
  font-size: var(--ui-font-body);
  font-weight: var(--ui-weight-bold);
  color: #0f172a;
  text-transform: uppercase;
  letter-spacing: var(--ui-tracking-label);
}

.timeline-progress {
  font-size: var(--ui-font-caption);
  font-weight: var(--ui-weight-semibold);
  color: #4f46e5;
}

/* One equal-width column per stage, labels wrap inside their own column, so a
   twelve-stage workflow can render without labels colliding. */
.timeline {
  position: relative;
  display: grid;
  grid-template-columns: repeat(var(--stage-count, 12), minmax(0, 1fr));
  align-items: start;
  padding-bottom: 4px;
}

/* The track runs from the first dot's centre to the last dot's centre, so the
   fill width (progress) maps exactly onto the stages that are rendered. */
.timeline-track {
  position: absolute;
  top: 13px;
  left: calc(50% / var(--stage-count, 12));
  right: calc(50% / var(--stage-count, 12));
  height: 2px;
  background: #e2e8f0;
}

.timeline-track-fill {
  height: 2px;
  max-width: 100%;
  background: #22c55e;
  border-radius: 1px;
  transition: width 0.3s ease;
}

.timeline-step {
  display: flex;
  flex-direction: column;
  align-items: center;
  min-width: 0;
  position: relative;
  z-index: 1;
  background: none;
}

.step-dot {
  width: 28px;
  height: 28px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: var(--ui-font-caption);
  font-weight: var(--ui-weight-semibold);
  flex-shrink: 0;
}

/* Labels sit in normal flow and wrap, so they can never overlap a neighbour. */
.step-label {
  margin-top: 6px;
  padding: 0 2px;
  width: 100%;
  box-sizing: border-box;
  font-size: var(--ui-font-caption);
  line-height: 1.25;
  color: var(--ui-text-muted);
  text-align: center;
  overflow-wrap: anywhere;
}

/* Timeline States */
.timeline-step.completed .step-dot,
.timeline-step.approved .step-dot {
  background: #15803d;
  color: white;
}

.timeline-step.current .step-dot {
  background: #4f46e5;
  color: white;
  box-shadow: 0 0 0 4px rgba(79, 70, 229, 0.2);
}

.timeline-step.returned .step-dot {
  background: #d97706;
  color: white;
  box-shadow: 0 0 0 3px rgba(217, 119, 6, 0.22);
}

.timeline-step.rejected .step-dot {
  background: #b91c1c;
  color: white;
  box-shadow: 0 0 0 3px rgba(185, 28, 28, 0.22);
}

.timeline-step.pending .step-dot {
  background: #e2e8f0;
  color: var(--ui-text-muted);
}

.timeline-step.completed .step-label,
.timeline-step.approved .step-label {
  color: #15803d;
  font-weight: var(--ui-weight-semibold);
}

.timeline-step.current .step-label {
  color: #4f46e5;
  font-weight: var(--ui-weight-bold);
}

.timeline-step.returned .step-label {
  color: #b45309;
  font-weight: var(--ui-weight-semibold);
}

.timeline-step.rejected .step-label {
  color: #b91c1c;
  font-weight: var(--ui-weight-semibold);
}

.check-icon,
.alert-icon {
  font-size: var(--ui-icon-sm);
}

.current-icon {
  font-size: var(--ui-font-caption);
}

/* Says which office stopped the proposal, or that an earlier return was
   followed by progress. */
.timeline-note {
  margin: 10px 0 0;
  font-size: var(--ui-font-caption);
  line-height: 1.4;
  color: var(--ui-text-muted);
}

.timeline-note.danger {
  color: #b91c1c;
}

/* Progress Bar */
.progress-bar-container {
  margin-top: 16px;
}

.progress-bar {
  height: 8px;
  background: #e2e8f0;
  border-radius: 4px;
  overflow: hidden;
}

.progress-fill {
  height: 100%;
  background: linear-gradient(90deg, #4f46e5, #7c3aed);
  border-radius: 4px;
  transition: width 0.3s ease;
}

/* Card Actions */
.card-actions {
  display: flex;
  gap: 12px;
  padding: 16px 20px;
  border-top: 1px solid #e2e8f0;
  background: #f8fafc;
}

/* Layout only; the action colours are global (assets/actions.css). */
.btn-view,
.btn-upload,
.btn-revise {
  padding: 8px 16px;
  border-radius: 8px;
  font-size: var(--ui-control-font-md);
  font-weight: var(--ui-weight-semibold);
  cursor: pointer;
}

.btn-upload:disabled {
  opacity: 0.65;
  cursor: not-allowed;
}

/* Layout only; the action colours are global (assets/actions.css). */
.btn-primary {
  padding: 10px 20px;
  border-radius: 8px;
  font-size: var(--ui-control-font-md);
  font-weight: var(--ui-weight-semibold);
  cursor: pointer;
}

.btn-primary:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

/* Layout only; the action colours are global (assets/actions.css). */
.btn-secondary {
  padding: 10px 20px;
  border-radius: 8px;
  font-size: var(--ui-control-font-md);
  font-weight: var(--ui-weight-semibold);
  cursor: pointer;
}

/* Empty State */
.empty-state {
  text-align: center;
  padding: 60px 20px;
  background: white;
  border: 1px solid #e2e8f0;
  border-radius: 12px;
}

.empty-icon {
  font-size: var(--ui-font-small);
  margin-bottom: 16px;
}

.empty-state h3 {
  font-size: var(--ui-font-card-title);
  font-weight: var(--ui-weight-semibold);
  color: #0f172a;
  margin: 0 0 8px;
}

.empty-state p {
  color: var(--ui-text-muted);
  margin: 0 0 20px;
}

/* Modal */
.modal-overlay {
  position: fixed;
  inset: 0;
  background: rgba(0, 0, 0, 0.5);
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 1000;
}

.modal-content {
  background: white;
  border-radius: 16px;
  width: 100%;
  max-width: 500px;
  max-height: 90vh;
  overflow-y: auto;
}

.modal-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 20px;
  border-bottom: 1px solid #e2e8f0;
}

.modal-header h2 {
  font-size: var(--ui-font-card-title);
  font-weight: var(--ui-weight-semibold);
  margin: 0;
}

.close-btn {
  width: 32px;
  height: 32px;
  border-radius: 8px;
  border: none;
  background: #f1f5f9;
  cursor: pointer;
  font-size: var(--ui-icon-md);
}

.close-btn:hover {
  background: #e2e8f0;
}

.modal-body {
  padding: 20px;
}

.modal-subtitle {
  color: var(--ui-text-muted);
  font-size: var(--ui-font-caption);
  margin: 0 0 20px;
}

.upload-section {
  margin-bottom: 20px;
}

.upload-section h3 {
  font-size: var(--ui-font-body);
  font-weight: var(--ui-weight-semibold);
  margin: 0 0 4px;
}

.upload-desc {
  font-size: var(--ui-font-caption);
  color: var(--ui-text-muted);
  margin: 0 0 8px;
}

.upload-area {
  border: 2px dashed #cbd5e1;
  border-radius: 8px;
  padding: 20px;
  text-align: center;
  cursor: pointer;
  transition: all 0.15s;
}

.upload-area:hover {
  border-color: #4f46e5;
  background: #f8fafc;
}

.upload-placeholder {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  color: var(--ui-text-muted);
}

.upload-icon {
  font-size: var(--ui-icon-2xl);
}

.file-selected {
  display: flex;
  align-items: center;
  justify-content: space-between;
  color: #0f172a;
}

.remove-file {
  background: #fee2e2;
  border: none;
  width: 24px;
  height: 24px;
  border-radius: 4px;
  cursor: pointer;
  color: #dc2626;
}

.form-group {
  margin-bottom: 16px;
}

.form-group label {
  display: block;
  font-size: var(--ui-font-label);
  font-weight: var(--ui-weight-semibold);
  margin-bottom: 6px;
}

.modal-footer {
  display: flex;
  justify-content: flex-end;
  gap: 12px;
  padding: 16px 20px;
  border-top: 1px solid #e2e8f0;
}

/* Toast */
.toast {
  position: fixed;
  bottom: 24px;
  right: 24px;
  padding: 16px 24px;
  border-radius: 8px;
  font-weight: var(--ui-weight-semibold);
  z-index: 1100;
  animation: slideIn 0.3s ease;
}

.toast.success {
  background: #22c55e;
  color: white;
}

@keyframes slideIn {
  from {
    transform: translateX(100%);
    opacity: 0;
  }

  to {
    transform: translateX(0);
    opacity: 1;
  }
}

/* Responsive */
@media (max-width: 1024px) {
  .stats-grid {
    grid-template-columns: repeat(2, 1fr);
  }

  /* Twelve narrow columns stop being readable here; wrap the stages instead.
     The progress bar below the timeline still shows how far the work has got. */
  .timeline {
    grid-template-columns: repeat(4, minmax(0, 1fr));
    row-gap: 16px;
  }

  .timeline-track {
    display: none;
  }
}

@media (max-width: 640px) {
  .stats-grid {
    grid-template-columns: 1fr;
  }

  .filters-row {
    flex-direction: column;
  }

  .proposal-meta {
    flex-direction: column;
    gap: 8px;
  }

  .card-actions {
    flex-wrap: wrap;
  }

  .timeline {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

/* ===========================================================================
   Dark theme
   ---------------------------------------------------------------------------
   The timeline colours above are chosen for a white card. Restate them from
   the theme tokens so completed, current, returned and rejected stages stay
   distinguishable when the page is dark.
   =========================================================================== */
@media (prefers-color-scheme: dark) {
  .timeline-title {
    color: var(--ui-text-heading) !important;
  }

  .timeline-progress {
    color: var(--status-indigo-text) !important;
  }

  .timeline-track {
    background-color: var(--ui-border-strong) !important;
  }

  .timeline-step.pending .step-dot {
    background-color: var(--ui-surface-sunken) !important;
    color: var(--ui-text-soft) !important;
  }

  .step-label {
    color: var(--ui-text-muted) !important;
  }

  .timeline-step.completed .step-label,
  .timeline-step.approved .step-label {
    color: #4ade80 !important;
  }

  .timeline-step.current .step-label {
    color: var(--status-indigo-text) !important;
  }

  .timeline-step.returned .step-label {
    color: var(--status-amber-text) !important;
  }

  .timeline-step.rejected .step-label,
  .timeline-note.danger {
    color: #f87171 !important;
  }
}
</style>