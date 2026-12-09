<template>
  <div class="proposal-detail-page rv-page">
    <!-- HEADER: the shared review header - Back, title, id, status and DOWNLOAD. The
         handlers stay this page's own; only the chrome is shared. -->
    <ProposalReviewHeader
      :title="proposal.projectTitle"
      :document-id="proposal.documentId || proposal.proposalCode"
      :status="proposal.status"
      @back="goBack"
      :download-loading="downloadLoading"
      @download="downloadProposal"
    />
    <!-- Loading State -->
    <div v-if="loading" class="loading-state">
      <div class="spinner"></div>
      <p>Loading proposal details...</p>
    </div>

    <!-- Error State -->
    <div v-else-if="error" class="error-state">
      <p>{{ error }}</p>
      <BackButton :navigate="false" @click="goBack" />
    </div>

    <!-- Content -->
    <template v-else-if="proposal.id">
      <div class="rv-body">
        <!-- LEFT COLUMN: Main Content -->
        <div class="rv-main">
          <!-- Every reviewable field, rendered from the shared field registry
               (src/utils/proposalFields.js) so each field has its own remark control and
               the correct entity/DTO key. Sections 01-27 are covered exhaustively. -->
          <ProposalFieldSection
            v-for="section in PROPOSAL_FIELD_SECTIONS"
            :key="section.key"
            :section="section"
            :proposal="proposal"
            :proposal-id="$route.params.id"
            :remark-index="remarkIndex"
            :editable="true"
            @download="downloadFile"
            @remark-saved="onRemarkSaved"
            @remark-removed="onRemarkRemoved"
          />

          <!-- Section 19: the completed GAD Checklist 2 (read-only). Every reviewer sees the
               17 responses, their scores, the comments and the total GAD score. -->
          <div v-if="proposal.gadChecklist" class="rv-gad-card">
            <GadChecklist :model-value="proposal.gadChecklist" readonly />
          </div>
        </div>

        <!-- RIGHT COLUMN: Sidebar -->
        <aside class="rv-aside">
          <!-- Proposal Status, Quick Information and Review Information: the shared summary
               cards. The values are the ones this page already loaded. -->
          <ProposalReviewSidebar
            :status="proposal.status"
            :created-at="proposal.createdAt"
            :updated-at="proposal.updatedAt"
            :quick="quickRows"
            :review="reviewRows"
          />

          <!-- Status Timeline -->
          <div class="sidebar-card">
            <h3>Status Timeline</h3>
            <ul class="timeline">
              <li
                v-for="entry in timeline"
                :key="entry.key"
                :class="{ active: entry.state === 'active' }"
              >
                <span class="dot" :class="{ completed: entry.state === 'completed' }"></span>
                <div>
                  <strong>{{ entry.label }}</strong>
                  <small v-if="formatTimelineTime(entry.timestamp)">
                    {{ formatTimelineTime(entry.timestamp) }}
                  </small>
                  <small v-else>{{ entry.detail }}</small>
                  <small v-if="entry.actorName" class="timeline-actor">
                    by {{ entry.actorName }}
                  </small>
                  <p v-if="entry.remarks" class="timeline-remarks">{{ entry.remarks }}</p>
                </div>
              </li>
            </ul>
          </div>

          <!-- OVCRIGE Actions -->
          <div class="sidebar-card action-card">
            <h3>OVCRIGE Actions</h3>
            <button v-if="proposal.status === 'ENDORSED'" class="btn-action btn-primary" @click="forwardToRec"
              :disabled="actionLoading">
              {{ actionLoading ? 'Processing...' : 'Forward to REC for Evaluation' }}
            </button>
            <!-- Second OVCRIGE stage: after REC approves, OVCRIGE owns the budget-routing
                 decision. With budget it goes to OVCAF for validation first; without budget
                 it goes straight to the Chancellor's Office. OC never makes this choice. -->
            <template v-if="atOvcrigeRouting">
              <p class="routing-question">Does this proposal require budget validation?</p>
              <button class="btn-action btn-primary" @click="forwardToOvcaf" :disabled="actionLoading">
                {{ actionLoading ? 'Processing...' : 'Forward to OVCAF for Budget Validation' }}
              </button>
              <button class="btn-action btn-secondary" @click="forwardToOc" :disabled="actionLoading">
                {{ actionLoading ? 'Processing...' : 'Forward to OC (No Budget Validation)' }}
              </button>
            </template>
            <p v-else-if="proposal.status === 'FOR_OVCAF_APPROVAL'" class="routing-note">
              Routed to OVCAF for budget validation. OVCAF hands it to the Chancellor's Office
              after the budget is validated.
            </p>
            <p v-else-if="proposal.status === 'FOR_OC_APPROVAL'" class="routing-note">
              Routed to the Chancellor's Office, which makes the final approval.
            </p>
            <button class="btn-action btn-warning" @click="returnForRevision" :disabled="actionLoading">
              {{ actionLoading ? 'Processing...' : 'Return for Revision' }}
            </button>
            <div v-if="canReject" class="reject-remarks">
              <label for="rejectRemarks">Rejection Reason <span>(required)</span></label>
              <textarea
                id="rejectRemarks"
                v-model="rejectRemarks"
                rows="3"
                placeholder="Explain why this proposal is rejected. ORPS reviews this reason before forwarding it to the proponent."
              ></textarea>
            </div>
            <button v-if="canReject" class="btn-action btn-danger" @click="rejectProposal" :disabled="actionLoading">
              {{ actionLoading ? 'Processing...' : 'Reject Proposal' }}
            </button>
          </div>

          <!-- Attachments -->
          <div class="sidebar-card">
            <h3>Attachments</h3>
            <ul class="files-list">
              <li v-if="proposal.reviewFileName" class="file-item">
                <span>📄 Review of Literature</span>
                <button class="download-btn btn-download" @click="downloadFile(proposal.reviewFileName)">DOWNLOAD</button>
              </li>
              <li v-if="proposal.roadmapFileName" class="file-item">
                <span>📄 Technology Roadmap</span>
                <button class="download-btn btn-download"
                  @click="downloadFile(proposal.roadmapFilePath || proposal.roadmapFileName)">DOWNLOAD</button>
              </li>
              <li v-if="proposal.gadFileName" class="file-item">
                <span>📄 GAD Score</span>
                <button class="download-btn btn-download" @click="downloadFile(proposal.gadFileName)">DOWNLOAD</button>
              </li>
              <li v-if="proposal.beneficiariesFileName || proposal.beneficiariesFilePath" class="file-item">
                <span>📄 Line-Item Budget</span>
                <button class="download-btn btn-download"
                  @click="downloadFile(proposal.beneficiariesFilePath || proposal.beneficiariesFileName)">DOWNLOAD</button>
              </li>
              <li v-if="proposal.submittedByFileName || proposal.submittedByFilePath" class="file-item">
                <span>📄 Submitted By Signature</span>
                <button class="download-btn btn-download"
                  @click="downloadFile(proposal.submittedByFilePath || proposal.submittedByFileName)">DOWNLOAD</button>
              </li>
              <li v-if="proposal.endorsementFileName || proposal.endorsementFilePath" class="file-item">
                <span>📄 Endorsement Document</span>
                <button class="download-btn btn-download"
                  @click="downloadFile(proposal.endorsementFilePath || proposal.endorsementFileName)">DOWNLOAD</button>
              </li>
              <li
                v-if="!proposal.reviewFileName && !proposal.roadmapFileName && !proposal.gadFileName && !(proposal.beneficiariesFileName || proposal.beneficiariesFilePath) && !(proposal.submittedByFileName || proposal.submittedByFilePath) && !(proposal.endorsementFileName || proposal.endorsementFilePath)"
                class="empty-files">
                No attachments uploaded.
              </li>
            </ul>
          </div>
        </aside>
      </div>
    </template>

    <!-- SUCCESS MODAL -->
    <div v-if="showSuccess" class="modal-overlay">
      <div class="modal-box">
        <p>{{ successMessage }}</p>
        <button class="btn-primary" @click="showSuccess = false; $router.push('/submit-proposals')">OK</button>
      </div>
    </div>

    <!-- ERROR MODAL -->
    <div v-if="showError" class="modal-overlay">
      <div class="modal-box">
        <p class="error-text">{{ errorMessage }}</p>
        <button class="btn-primary" @click="showError = false">OK</button>
      </div>
    </div>

    <!-- CONFIRM DIALOG -->
    <ConfirmDialog v-if="dialogState.show" v-bind="dialogState" @confirm="dialogState.onConfirm"
      @cancel="dialogState.onCancel" @close="dialogState.show = false" />
  </div>
</template>

<script setup>
import { ref, onMounted, computed, watch } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import api from '@/utils/api'
import ConfirmDialog from '@/components/ConfirmDialog.vue'
import { useDialog } from '@/composables/useDialog'
import { downloadUploadedFile } from '@/utils/fileDownload'
import { downloadProposalRecord } from '@/utils/proposalDetailsDocument'
import SdgChecklist from '@/components/SdgChecklist.vue'
import GadChecklist from '@/components/GadChecklist.vue'
import ProposalFieldSection from '@/components/ProposalFieldSection.vue'
import { PROPOSAL_FIELD_SECTIONS, buildFieldRemarkIndex } from '@/utils/proposalFields'
import BackButton from '@/components/BackButton.vue'
import ProposalReviewHeader from '@/components/ProposalReviewHeader.vue'
import ProposalReviewSidebar from '@/components/ProposalReviewSidebar.vue'
import { isOvcrigeRejectable } from '@/utils/ovcrigeProposals'
import { buildProposalTimeline } from '@/utils/proposalTimeline'

const { dialogState, showAlert, showConfirm } = useDialog()

const router = useRouter()
const route = useRoute()

const proposal = ref({})
const loading = ref(true)
const error = ref(null)
const actionLoading = ref(false)
const downloadLoading = ref(false)
const showSuccess = ref(false)
const showError = ref(false)
const successMessage = ref('')
const errorMessage = ref('')
const rejectRemarks = ref('')

/** Reject is only offered while the proposal is still in OVCRIGE's review stages. */
const canReject = computed(() => isOvcrigeRejectable(proposal.value))

/**
 * After REC approves, the proposal returns to OVCRIGE for the second stage, where the
 * office decides the budget route: OVCAF first (budget validation) or straight to OC.
 * These are the only statuses the backend accepts for that routing decision.
 */
const atOvcrigeRouting = computed(() =>
  ['REC_APPROVED', 'OVC_APPROVED'].includes(String(proposal.value.status || '').toUpperCase()),
)

const hasPriorityAgendas = computed(() => {
  if (!proposal.value.priorityAgendas) return false
  return Object.values(proposal.value.priorityAgendas).some(agenda => agenda.selected)
})

const loadProposal = async () => {
  loading.value = true
  error.value = null
  statusHistory.value = []
  try {
    const proposalId = route.params.id
    if (!proposalId) {
      error.value = 'No proposal ID provided.'
      return
    }
    const res = await api.get(`/api/proposals/${proposalId}`)
    proposal.value = res.data
    await Promise.all([loadFieldRemarks(), loadStatusHistory(proposalId)])
  } catch (err) {
    console.error(err)
    const status = err?.response?.status
    if (status === 404) {
      error.value = 'This proposal is no longer available. It may have been removed.'
    } else if (status === 403) {
      error.value = 'You no longer have access to this proposal.'
    } else {
      error.value = 'Failed to load proposal details.'
    }
  } finally {
    loading.value = false
  }
}

// ===== Field-level remarks (active revision round) =====
const remarksResponse = ref(null)
const remarksError = ref('')
const remarkIndex = computed(() => buildFieldRemarkIndex(remarksResponse.value))

// ===== Audited status history =====
const statusHistory = ref([])
const timeline = computed(() => buildProposalTimeline(proposal.value, statusHistory.value))

const loadStatusHistory = async (proposalId) => {
  try {
    const res = await api.get(`/api/proposals/${proposalId}/status-history`)
    statusHistory.value = Array.isArray(res.data) ? res.data : []
  } catch (err) {
    // The review page must still render if the audit history cannot be read.
    console.error(err)
    statusHistory.value = []
  }
}

const loadFieldRemarks = async () => {
  try {
    const res = await api.get(`/api/proposals/${route.params.id}/field-remarks`)
    remarksResponse.value = res.data || null
    remarksError.value = ''
  } catch (err) {
    console.error(err)
    remarksResponse.value = null
    remarksError.value = 'Unable to load the existing remarks.'
  }
}

const onRemarkSaved = (item) => {
  const current = { ...(remarksResponse.value || { activeRound: 1, rounds: [] }) }
  const rounds = Array.isArray(current.rounds) ? [...current.rounds] : []
  let activeIndex = rounds.findIndex((round) => round.active)
  if (activeIndex < 0) {
    rounds.unshift({ round: current.activeRound || 1, active: true, remarks: [] })
    activeIndex = 0
    current.activeRound = rounds[0].round
  }
  const remarks = [...(rounds[activeIndex].remarks || [])]
  const existing = remarks.findIndex((row) => row.id === item.id || row.fieldKey === item.fieldKey)
  if (existing >= 0) remarks[existing] = item
  else remarks.push(item)
  rounds[activeIndex] = { ...rounds[activeIndex], remarks }
  remarksResponse.value = { ...current, rounds }
}

const onRemarkRemoved = (remarkId) => {
  if (!remarksResponse.value) return
  const rounds = (remarksResponse.value.rounds || []).map((round) => ({
    ...round,
    remarks: (round.remarks || []).filter((row) => row.id !== remarkId),
  }))
  remarksResponse.value = { ...remarksResponse.value, rounds }
}

onMounted(loadProposal)

// Vue Router reuses this component when only the id changes, so the route id is watched:
// opening another proposal, or Back/Forward between two, reloads the right record.
watch(() => route.params.id, () => loadProposal())

/** The proposal as it should be named in a confirmation dialog. */
const proposalLabel = () => {
  const title = proposal.value.projectTitle || 'this proposal'
  const id = proposal.value.documentId || proposal.value.proposalCode || proposal.value.id
  return id ? `"${title}" (${id})` : `"${title}"`
}

const forwardToRec = async () => {
  if (actionLoading.value) return
  const confirmed = await showConfirm(
    `Forward ${proposalLabel()} to the Research Evaluation Committee (REC) for evaluation? ` +
      'The proposal will leave the OVCRIGE queue and move to REC review.',
    { title: 'Forward to REC', type: 'warning', confirmText: 'Forward to REC' },
  )
  if (!confirmed) return
  actionLoading.value = true
  try {
    const proposalId = route.params.id
    await api.put(`/api/proposals/${proposalId}/forward-to-rec`)
    successMessage.value = 'Proposal has been forwarded to REC for evaluation.'
    showSuccess.value = true
    proposal.value.status = 'UNDER_REVIEW'
    await refreshProposal()
  } catch (err) {
    errorMessage.value = 'Failed to forward proposal. Please try again.'
    showError.value = true
  } finally {
    actionLoading.value = false
  }
}

/**
 * Re-reads the record after a routing action so the status, the recorded budget route
 * and the workflow history all come from the server rather than from a guess.
 */
const refreshProposal = async () => {
  try {
    const res = await api.get(`/api/proposals/${route.params.id}`)
    proposal.value = res.data
    await Promise.all([loadStatusHistory(route.params.id), loadFieldRemarks()])
  } catch (err) {
    console.error(err)
  }
}

/**
 * Path A: OVCRIGE decides the proposal needs budget validation and sends it to OVCAF.
 * OVCAF validates the budget and forwards it to OC - OVCRIGE cannot skip that step once
 * the budget route is chosen.
 */
const forwardToOvcaf = async () => {
  if (actionLoading.value) return
  const confirmed = await showConfirm(
    `Forward ${proposalLabel()} to OVCAF for budget validation? OVCRIGE is recording that this ` +
      'proposal needs a budget review. OVCAF validates the budget and then forwards the proposal ' +
      "to the Chancellor's Office for final approval.",
    { title: 'Forward to OVCAF', type: 'warning', confirmText: 'Forward to OVCAF' },
  )
  if (!confirmed) return
  actionLoading.value = true
  try {
    const proposalId = route.params.id
    await api.put(`/api/proposals/${proposalId}/forward-to-ovcaf`)
    successMessage.value =
      'Proposal forwarded to OVCAF for budget validation. OC receives it after OVCAF approves the budget.'
    showSuccess.value = true
    proposal.value.status = 'FOR_OVCAF_APPROVAL'
    proposal.value.needsBudget = true
    await refreshProposal()
  } catch (err) {
    errorMessage.value =
      err?.response?.data?.error || 'Failed to forward proposal. Please try again.'
    showError.value = true
  } finally {
    actionLoading.value = false
  }
}

/**
 * Path B: OVCRIGE decides no budget validation is required, so the proposal goes straight
 * to the Chancellor's Office and never visits OVCAF.
 */
const forwardToOc = async () => {
  if (actionLoading.value) return
  const confirmed = await showConfirm(
    `Forward ${proposalLabel()} straight to the Office of the Chancellor for final approval? ` +
      'OVCRIGE is recording that this proposal needs no budget validation, so OVCAF is skipped.',
    { title: 'Forward to OC', type: 'warning', confirmText: 'Forward to OC' },
  )
  if (!confirmed) return
  actionLoading.value = true
  try {
    const proposalId = route.params.id
    await api.put(`/api/proposals/${proposalId}/forward-to-oc`)
    successMessage.value =
      "Proposal forwarded to the Chancellor's Office for final approval without budget validation."
    showSuccess.value = true
    proposal.value.status = 'FOR_OC_APPROVAL'
    proposal.value.needsBudget = false
    await refreshProposal()
  } catch (err) {
    errorMessage.value =
      err?.response?.data?.error || 'Failed to forward proposal. Please try again.'
    showError.value = true
  } finally {
    actionLoading.value = false
  }
}

const returnForRevision = () => {
  const proposalId = route.params.id
  router.push({ name: 'OvcReturn4Revision', params: { id: proposalId } })
}

const rejectProposal = async () => {
  if (actionLoading.value) return
  if (!rejectRemarks.value.trim()) {
    await showAlert('Enter the reason for rejecting this proposal. ORPS needs it to review and forward the decision.', {
      type: 'warning',
      title: 'Rejection Reason Required',
    })
    return
  }
  const confirmed = await showConfirm(
    `Reject ${proposalLabel()} and return it to ORPS? ORPS will review the rejection and ` +
      'inform the proponent. The proposal is not closed as rejected until ORPS processes it.',
    {
      title: 'Reject and Return to ORPS',
      type: 'danger',
      confirmText: 'Return to ORPS',
    },
  )
  if (!confirmed) return
  actionLoading.value = true
  try {
    const proposalId = route.params.id
    await api.put(`/api/proposals/${proposalId}/reject-to-rps`, {
      remarks: rejectRemarks.value.trim(),
    })
    successMessage.value = 'Proposal rejected and returned to ORPS for processing.'
    showSuccess.value = true
    proposal.value.status = 'RETURNED_TO_RPS'
  } catch (err) {
    errorMessage.value =
      err?.response?.data?.error || 'Failed to reject proposal. Please try again.'
    showError.value = true
  } finally {
    actionLoading.value = false
  }
}

const downloadFile = (fileName) => {
  downloadUploadedFile(fileName)
}

/**
 * The DOWNLOAD action of the header: the complete proposal document, built and printed by
 * the same shared helper every other role's page uses (proposalDetailsDocument.js).
 *
 * This page used to only fire the four attachment downloads here, so on a proposal without
 * those attachments the button did nothing at all - no document, no error, no feedback. The
 * attachments themselves are still downloadable, one by one, from the cards below.
 */
const downloadProposal = async () => {
  if (!proposal.value?.id) {
    errorMessage.value = 'The proposal is still loading. Please try again in a moment.'
    showError.value = true
    return
  }

  downloadLoading.value = true
  try {
    // The shared role-neutral document, re-read by id so the printed proposal is
    // current, followed by the official Full-Blown R&D Proposal form.
    await downloadProposalRecord({ proposalId: proposal.value.id, proposal: proposal.value })
  } catch (err) {
    console.error(err)
    errorMessage.value = 'Could not prepare the proposal document. Please try again.'
    showError.value = true
  } finally {
    downloadLoading.value = false
  }
}

/**
 * The summary rows the shared sidebar shows. Everything here is a value this page already
 * loaded - the component drops a row that has nothing to show, so no card is ever empty.
 */
const quickRows = computed(() => [
  { label: 'Project Leader', value: proposal.value.projectLeader || 'N/A' },
  { label: 'College', value: proposal.value.college || 'N/A' },
  { label: 'Duration', value: proposal.value.duration ? proposal.value.duration + ' months' : 'N/A' },
  { label: 'Research Type', value: proposal.value.researchType || 'N/A' },
])

const reviewRows = computed(() => [
  { label: 'Reviewed By', value: proposal.value.reviewedBy || '' },
  { label: 'Position', value: formatReviewerPosition(proposal.value.reviewedByPosition) || '' },
])

const goBack = () => {
  // Previous page when there is one; the OVCRIGE submission list for a direct URL.
  if (typeof window !== 'undefined' && window.history.state?.back) {
    router.back()
    return
  }
  router.push('/submit-proposals')
}

const formatDate = (dateString) => {
  if (!dateString) return 'N/A'
  return new Date(dateString).toLocaleDateString('en-US', {
    year: 'numeric',
    month: 'short',
    day: 'numeric'
  })
}

/**
 * The timeline orders by the raw timestamp; this only formats it for display. Showing
 * the time of day makes two events recorded on the same day visibly ordered.
 */
const formatTimelineTime = (value) => {
  if (!value) return ''
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return ''
  return date.toLocaleString('en-US', {
    year: 'numeric',
    month: 'short',
    day: 'numeric',
    hour: 'numeric',
    minute: '2-digit'
  })
}

const formatReviewerPosition = (position) => {
  if (!position) return 'N/A'
  const positionMap = {
    'RPS_STAFF': 'RPS Staff',
    'RPS_DIRECTOR': 'RPS Director'
  }
  return positionMap[position] || position
}
</script>

<style scoped>
.reject-remarks {
  display: flex;
  flex-direction: column;
  gap: 6px;
  margin-bottom: 10px;
}

.reject-remarks label {
  font-size: var(--ui-font-label);
  font-weight: var(--ui-weight-semibold);
  letter-spacing: var(--ui-tracking-label);
  text-transform: uppercase;
  opacity: 0.8;
}

.reject-remarks label span {
  font-weight: var(--ui-weight-semibold);
  text-transform: none;
  opacity: 0.75;
}

.reject-remarks textarea {
  width: 100%;
  min-height: 74px;
  padding: 9px 11px;
  border: 1px solid #d5d9e6;
  border-radius: 8px;
  font: inherit;
  font-size: var(--ui-field-font);
  line-height: var(--ui-line-snug);
  resize: vertical;
}

.reject-remarks textarea:focus {
  outline: 2px solid rgba(36, 82, 255, 0.35);
  outline-offset: 1px;
}

/* The shell supplies the content padding and the lavender content background; a page-level
   background and a 100vh minimum only fought with it. */
.proposal-detail-page {
  width: 100%;
}

/* HEADER */
.page-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  margin-bottom: 24px;
  gap: 16px;
}

.header-left {
  display: flex;
  align-items: flex-start;
  gap: 16px;
  flex: 1;
}

.header-info {
  flex: 1;
}

.header-info h1 {
  font-size: var(--ui-font-page-title);
  font-weight: var(--ui-weight-bold);
  color: #0f172a;
  margin: 0 0 8px 0;
}

.header-meta {
  display: flex;
  gap: 12px;
  align-items: center;
}

.proposal-id {
  font-size: var(--ui-font-small);
  color: var(--ui-text-muted);
  font-family: var(--ui-font-mono);
}

/* The header and sidebar render the status through the shared .rv-status classes
   (assets/status.css); the old page-local .status-badge palette is gone. */
.header-actions {
  display: flex;
  gap: 10px;
}

/* Layout only; the primary colour comes from assets/actions.css. */
.btn-primary {
  padding: 8px 16px;
  border-radius: 8px;
  font-size: var(--ui-control-font-md);
  font-weight: var(--ui-weight-semibold);
  cursor: pointer;
}

/* LOADING & ERROR */
.loading-state,
.error-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 80px 20px;
  gap: 16px;
}

.spinner {
  width: 40px;
  height: 40px;
  border: 4px solid #e2e8f0;
  border-top-color: #4f46e5;
  border-radius: 50%;
  animation: spin 0.8s linear infinite;
}

@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}

.error-state p {
  color: #dc2626;
  font-size: var(--ui-font-small);
}

/* CONTENT GRID */
.content-grid {
  display: grid;
  grid-template-columns: 1fr 340px;
  gap: 24px;
}

.main-content {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

/* CONTENT CARD */
.content-card {
  background: #fff;
  border-radius: 12px;
  border: 1px solid #e2e8f0;
  overflow: hidden;
}

.card-header {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 16px 20px;
  background: #f8fafc;
  border-bottom: 1px solid #e2e8f0;
}

.card-number {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  background: #4f46e5;
  color: #fff;
  border-radius: 50%;
  font-size: var(--ui-font-small);
  font-weight: var(--ui-weight-bold);
  flex-shrink: 0;
}

.card-header h2 {
  font-size: var(--ui-font-card-title);
  font-weight: var(--ui-weight-semibold);
  color: #0f172a;
  margin: 0;
}

.card-body {
  padding: 20px;
}

/* INFO GRID */
.info-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 16px;
  /* Keep each field at its natural height so a remark on one field can never
     stretch its row partner and misalign the neighbouring column. */
  align-items: start;
}

.info-item {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.info-item.full-width {
  grid-column: 1 / -1;
}

.info-item label {
  font-size: var(--ui-font-label);
  font-weight: var(--ui-weight-semibold);
  color: var(--ui-text-muted);
  text-transform: uppercase;
  letter-spacing: var(--ui-tracking-caps);
}

.info-item p {
  font-size: var(--ui-font-body);
  color: #1e293b;
  margin: 0;
}

/* TEXT CONTENT */
.text-content {
  font-size: var(--ui-font-body);
  color: #334155;
  line-height: var(--ui-line-body);
  white-space: pre-wrap;
}

.empty-text {
  color: #94a3b8;
  font-style: italic;
  font-size: var(--ui-font-small);
}

/* TABLES */
.table-wrapper {
  overflow-x: auto;
}

.data-table {
  width: 100%;
  border-collapse: collapse;
}

.data-table th {
  background: #f8fafc;
  color: #1e293b;
  font-size: var(--ui-font-table-header);
  font-weight: var(--ui-weight-semibold);
  padding: 10px 12px;
  border: 1px solid #e2e8f0;
  text-align: left;
  text-transform: uppercase;
}

.data-table td {
  padding: 10px 12px;
  border: 1px solid #e2e8f0;
  font-size: var(--ui-font-table-cell);
  color: #334155;
}

/* SUBSECTIONS */
.subsection {
  margin-bottom: 20px;
}

.subsection:last-child {
  margin-bottom: 0;
}

.subsection h3 {
  font-size: var(--ui-font-body);
  font-weight: var(--ui-weight-semibold);
  color: #475569;
  margin: 0 0 8px 0;
}

.objectives>div {
  margin-bottom: 12px;
}

.objectives strong {
  display: block;
  font-size: var(--ui-font-small);
  color: #475569;
  margin-bottom: 4px;
}

/* TYPE BADGE */
.type-badge {
  display: inline-block;
  padding: 6px 14px;
  border-radius: 20px;
  font-size: var(--ui-font-caption);
  font-weight: var(--ui-weight-semibold);
}

.type-badge.basic {
  background: #dbeafe;
  color: #1e40af;
}

.type-badge.applied {
  background: #dcfce7;
  color: #166534;
}

/* AGENDA LIST */
.agenda-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.agenda-item {
  padding: 8px 12px;
  background: #f8fafc;
  border-radius: 6px;
  font-size: var(--ui-font-body);
}

.agenda-item strong {
  color: #4f46e5;
}

/* FILE ATTACHMENT */
.file-attachment {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 12px;
  background: #f8fafc;
  border-radius: 8px;
}

.file-icon {
  font-size: var(--ui-icon-2xl);
}

.file-info {
  flex: 1;
}

.file-name {
  font-size: var(--ui-font-body);
  font-weight: var(--ui-weight-medium);
  color: #1e293b;
  margin: 0;
}

.file-type {
  font-size: var(--ui-font-caption);
  color: var(--ui-text-muted);
  margin: 0;
}

/* Layout only; the action colours are global (assets/actions.css). */
.btn-download {
  padding: 6px 12px;
  border-radius: 6px;
  font-size: var(--ui-control-font-md);
  cursor: pointer;
}

/* SIDEBAR */
.sidebar {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.sidebar-card {
  background: #fff;
  border-radius: 12px;
  border: 1px solid #e2e8f0;
  padding: 16px;
}

.sidebar-card h3 {
  font-size: var(--ui-font-card-title);
  font-weight: var(--ui-weight-semibold);
  color: #0f172a;
  margin: 0 0 12px 0;
  text-transform: uppercase;
  letter-spacing: var(--ui-tracking-caps);
}

.status-meta p {
  font-size: var(--ui-font-caption);
  color: var(--ui-text-muted);
  margin: 4px 0;
}

/* QUICK INFO */
.quick-info-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.quick-info-item {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.info-label {
  font-size: var(--ui-font-label);
  font-weight: var(--ui-weight-semibold);
  color: var(--ui-text-muted);
  text-transform: uppercase;
  letter-spacing: var(--ui-tracking-caps);
}

.info-value {
  font-size: var(--ui-font-body);
  font-weight: var(--ui-weight-medium);
  color: #1e293b;
}

/* REVIEW INFO */
.review-info-card {
  background: #f0fdf4;
  border-color: #86efac;
}

.review-info-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.review-info-item {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.review-info-label {
  font-size: var(--ui-font-label);
  color: var(--ui-text-muted);
  text-transform: uppercase;
}

.review-info-value {
  font-size: var(--ui-font-body);
  font-weight: var(--ui-weight-medium);
  color: #1e293b;
}

.reviewer-position {
  color: #4f46e5;
}

/* TIMELINE */
.timeline {
  list-style: none;
  padding: 0;
  margin: 0;
}

.timeline li {
  display: flex;
  gap: 12px;
  padding-bottom: 16px;
  position: relative;
}

.timeline li:not(:last-child)::before {
  content: '';
  position: absolute;
  left: 5px;
  top: 16px;
  bottom: 0;
  width: 2px;
  background: #e2e8f0;
}

.timeline li.active::before {
  background: #4f46e5;
}

.dot {
  width: 12px;
  height: 12px;
  border-radius: 50%;
  background: #e2e8f0;
  flex-shrink: 0;
  margin-top: 4px;
}

.dot.completed {
  background: var(--status-approved-solid);
}

.timeline li strong {
  display: block;
  font-size: var(--ui-font-small);
  color: #1e293b;
}

.timeline li small {
  font-size: var(--ui-font-caption);
  color: var(--ui-text-muted);
}

.timeline li.active .dot {
  background: #4f46e5;
}

.timeline li .timeline-actor {
  display: block;
  margin-top: 2px;
  font-size: var(--ui-font-caption);
  color: #94a3b8;
}

.timeline-remarks {
  margin: 4px 0 0;
  font-size: var(--ui-font-caption);
  line-height: var(--ui-line-snug);
  color: #475569;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

/* ACTION CARD */
.action-card {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.btn-action {
  width: 100%;
  padding: 10px 14px;
  border: none;
  border-radius: 8px;
  font-size: var(--ui-control-font-md);
  font-weight: var(--ui-weight-semibold);
  cursor: pointer;
  transition: all 0.15s;
}

.btn-action:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

/* The colours for .btn-primary / .btn-warning / .btn-danger come from assets/actions.css. */

/* Second-stage routing: OVCRIGE decides whether the budget is validated by OVCAF. */
.routing-question {
  margin: 2px 0;
  font-size: var(--ui-font-caption);
  font-weight: var(--ui-weight-semibold);
  color: #334155;
}

.routing-note {
  margin: 0;
  font-size: var(--ui-font-caption);
  line-height: var(--ui-line-snug);
  color: #475569;
}

/* FILES LIST */
.files-list {
  list-style: none;
  padding: 0;
  margin: 0;
}

.file-item {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 8px 0;
  border-bottom: 1px solid #f1f5f9;
  font-size: var(--ui-font-small);
}

.file-item:last-child {
  border-bottom: none;
}

.download-btn {
  cursor: pointer;
  font-size: var(--ui-control-font-lg);
}

.empty-files {
  color: #94a3b8;
  font-style: italic;
  font-size: var(--ui-font-caption);
  padding: 8px 0;
}

/* MODALS */
.modal-overlay {
  position: fixed;
  top: 0;
  left: 0;
  width: 100%;
  height: 100%;
  background: rgba(0, 0, 0, 0.4);
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 999;
}

.modal-box {
  background: white;
  padding: 24px;
  border-radius: 12px;
  text-align: center;
  width: 320px;
}

.modal-box p {
  margin-bottom: 16px;
  font-size: var(--ui-font-body);
  color: #334155;
}

.error-text {
  color: #dc2626;
}

/* RESPONSIVE */
@media (max-width: 1024px) {
  .content-grid {
    grid-template-columns: 1fr;
  }

  .sidebar {
    order: -1;
  }
}

@media (max-width: 640px) {
  .info-grid {
    grid-template-columns: 1fr;
  }

  .page-header {
    flex-direction: column;
    align-items: flex-start;
  }
}
</style>