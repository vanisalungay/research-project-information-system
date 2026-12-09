<template>
  <div class="page">
    <div class="back-link">
      <BackButton label="Back to Dashboard" to="/oc-dashboard" />
      <button v-if="proposal.id" class="btn-download" :disabled="downloadLoading" @click="downloadDetails">
        {{ downloadLoading ? 'Preparing…' : 'Download Proposal Details' }}
      </button>
    </div>
    <p v-if="downloadError" class="error-text download-error" role="alert">{{ downloadError }}</p>

    <!-- Loading -->
    <div v-if="loading" class="card center">
      <p>Loading proposal details...</p>
    </div>

    <!-- Error -->
    <div v-else-if="error" class="card center">
      <p class="error-text">{{ error }}</p>
      <BackButton label="Back to Dashboard" to="/oc-dashboard" style="margin-top:12px;" />
    </div>

    <!-- Proposal Content -->
    <div v-else class="layout">
      <!-- LEFT COLUMN -->
      <div class="left-col">
        <div class="card proposal-card">
          <div class="proposal-header">
            <h1>{{ proposal.projectTitle || 'Untitled' }}</h1>
            <span class="status-badge" :class="statusTone(proposal.status)">{{ proposalStatusLabel(proposal.status) || 'N/A' }}</span>
          </div>
          <div class="proposal-meta">
            <div class="meta-item">
              <span class="meta-label">Proponent</span>
              <p class="meta-value">{{ proposal.projectLeader || proposal.proponent?.name || 'N/A' }}</p>
            </div>
            <div class="meta-item">
              <span class="meta-label">Program</span>
              <p class="meta-value">{{ proposal.programTitle || 'N/A' }}</p>
            </div>
            <div class="meta-item">
              <span class="meta-label">Duration</span>
              <p class="meta-value">{{ proposal.duration || 'N/A' }}</p>
            </div>
            <div class="meta-item">
              <span class="meta-label">College</span>
              <p class="meta-value">{{ proposal.college || 'N/A' }}</p>
            </div>
          </div>
        </div>

        <div class="card">
          <h3>Executive Summary</h3>
          <p class="summary-text">{{ proposal.executiveSummary || 'No executive summary provided.' }}</p>
        </div>

        <!-- Field-level review: a remark can be left beside any proposal field. -->
        <div class="card">
          <h3>Proposal Field Review</h3>
          <p class="field-note">
            Leave a remark beside any field that needs correction. The proponent sees each remark
            beside that exact field on the revision page.
          </p>
          <p v-if="remarksError" class="error-text">{{ remarksError }}</p>
          <ProposalFieldSection
            v-for="section in PROPOSAL_FIELD_SECTIONS"
            :key="section.key"
            :section="section"
            :proposal="proposal"
            :proposal-id="proposal.id"
            :remark-index="remarkIndex"
            :editable="true"
            @remark-saved="onRemarkSaved"
            @remark-removed="onRemarkRemoved"
          />
        </div>

        <div class="card">
          <h3>Chancellor's Notes</h3>
          <textarea v-model="chancellorNotes" placeholder="Add your notes and comments..."></textarea>
        </div>
      </div>

      <!-- RIGHT COLUMN -->
      <div class="right-col">
        <!-- Status Timeline: the real audited status transitions, newest first. The
             entries are built from GET /api/proposals/{id}/status-history in
             utils/proposalTimeline.js, which orders by the raw event timestamp (never a
             formatted date) with the history id breaking same-instant ties. The current
             stage, which is not itself a recorded event, stays on top while the proposal
             is still waiting for the Chancellor. -->
        <div class="card">
          <h3>Approval Trail</h3>
          <div class="timeline">
            <div v-if="atOc" class="timeline-item current">
              <div class="dot pulse"></div>
              <div>
                <p class="tl-title">Office of the Chancellor</p>
                <p class="tl-desc">Pending Final Decision</p>
              </div>
            </div>
            <div
              v-for="entry in approvalTrail"
              :key="entry.key"
              class="timeline-item"
              :class="entry.state === 'active' ? 'current' : 'done'"
            >
              <div class="dot" :class="{ pulse: entry.state === 'active' }"></div>
              <div>
                <p class="tl-title">{{ entry.label }}</p>
                <p class="tl-desc">{{ entry.detail || (entry.state === 'active' ? 'In Progress' : 'Completed') }}</p>
                <small v-if="formatTrailTime(entry.timestamp)">{{ formatTrailTime(entry.timestamp) }}</small>
                <small v-if="entry.actorName" class="tl-actor">by {{ entry.actorName }}</small>
                <p v-if="entry.remarks" class="tl-remarks">{{ entry.remarks }}</p>
              </div>
            </div>
            <p v-if="historyError" class="tl-error">{{ historyError }}</p>
          </div>
        </div>

        <!-- Budget Route. OVCRIGE decided this when the proposal was forwarded (after REC):
             with budget it went to OVCAF first, without budget it came straight here. The
             Chancellor's Office only records the final approval - it never re-routes. -->
        <div class="card">
          <h3>Budget Route</h3>
          <p class="budget-desc">
            Decided by OVCRIGE when the proposal was forwarded. The route cannot be changed at final
            approval.
          </p>
          <div class="routing-info" :class="needsBudget === false ? 'no-budget' : 'with-budget'">
            <p v-if="needsBudget === true">
              <strong>With Budget:</strong> budget-validated by the Finance Office / OVCAF before it
              reached the Chancellor's Office.
            </p>
            <p v-else-if="needsBudget === false">
              <strong>Without Budget:</strong> forwarded straight to the Chancellor's Office by OVCRIGE;
              no budget validation was required.
            </p>
            <p v-else>
              No budget route was recorded for this proposal.
            </p>
          </div>
        </div>

        <!-- Action Buttons. Only a proposal still at FOR_OC_APPROVAL can be acted on; for any
             other record the controls are replaced by the recorded decision instead of showing
             buttons that can only do nothing. -->
        <template v-if="atOc">
          <div class="action-buttons">
            <button type="button" class="btn-approve" :disabled="busy" @click="openApproval">
              {{ actionLoading ? 'Processing...' : approvalActionLabel }}
            </button>
            <button type="button" class="btn-return" :disabled="busy" @click="openReturn">
              {{ actionLoading ? 'Processing...' : 'Return to ORPS' }}
            </button>
            <button type="button" class="btn-reject" :disabled="busy" @click="openReject">
              {{ actionLoading ? 'Processing...' : 'Reject' }}
            </button>
          </div>
        </template>
        <p v-else class="hint decision-locked">
          This proposal is <strong>{{ proposalStatusLabel(proposal.status) || proposal.status }}</strong> and is
          no longer awaiting the Chancellor. The recorded budget route is shown above; approval, return
          and rejection are not available.
        </p>
      </div>
    </div>

    <!-- CONFIRMATION MODAL -->
    <div v-if="showConfirm" class="modal-overlay" @click.self="closeConfirm">
      <div class="modal so-modal">
        <div class="modal-header">
          <span>Confirm Approval & Issue Special Order</span>
          <span class="close" @click="closeConfirm">&times;</span>
        </div>
        <div class="modal-body">
          <div class="check-icon">&#10003;</div>
          <h4>Approve This Proposal?</h4>

          <!-- Special Order Fields -->
          <div class="so-section">
            <div class="so-field">
              <label class="so-label">Special Order (SO) Number <span class="required">*</span></label>
              <input type="text" v-model="soNumber" class="so-input" placeholder="e.g., SO-2026-001" />
            </div>
            <div class="so-field">
              <!-- The blank/base Special Order template this office prints SOs from - not the
                   issued attachment below. Viewing or replacing it never issues an SO. -->
              <button
                type="button"
                class="btn-secondary so-template-btn"
                @click="showSoTemplate = true"
              >
                View SO Template
              </button>
              <label class="so-label" for="soFileInput">Special Order Attachment</label>
              <p class="so-field-help">
                Upload the issued Special Order (SO) document or its supporting attachment.
              </p>
              <!-- The upload rules are stated before a file is chosen, never only after
                   an error: formats, the 10 MB ceiling and what the document is. -->
              <div id="soFileInstructions" class="so-instructions">
                <p class="so-instructions-title">Attachment Instructions</p>
                <ul class="so-instructions-list">
                  <li>Accepted file formats: <strong>PDF, DOC, DOCX</strong></li>
                  <li>Maximum file size: <strong>10 MB</strong></li>
                  <li>
                    Upload the official signed Special Order. A document is optional when the
                    SO number above is recorded, but one attachment at a time is kept.
                  </li>
                </ul>
              </div>
              <div class="file-upload-wrapper">
                <input id="soFileInput" type="file" ref="soFileInput" class="so-file-input"
                  accept=".pdf,.doc,.docx,application/pdf,application/msword,application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                  aria-describedby="soFileInstructions" @change="handleSoFileChange" />
                <div class="file-display" v-if="soFile">
                  <span class="file-icon">📄</span>
                  <span class="file-name">{{ soFile.name }}</span>
                  <span class="file-size">{{ formatFileSize(soFile.size) }}</span>
                  <button type="button" class="file-remove" title="Remove the selected file"
                    @click="removeSoFile">&times;</button>
                </div>
                <p v-if="soFileError" class="so-file-error" role="alert">{{ soFileError }}</p>
                <!-- A document saved by an earlier draft is kept on the proposal until
                     it is replaced or explicitly removed. -->
                <template v-if="!soFile">
                  <div class="file-display saved-file" v-if="savedSoFileName && !removeSavedSoFile">
                    <span class="file-icon">📄</span>
                    <span class="file-name">{{ savedSoFileName }}</span>
                    <span class="saved-tag">Saved draft</span>
                    <button type="button" class="file-link" @click="downloadSavedSoFile">Download</button>
                    <button type="button" class="file-remove" title="Remove the saved SO document"
                      @click="markSavedSoFileRemoved">&times;</button>
                  </div>
                  <p v-else-if="removeSavedSoFile" class="saved-file-note">
                    The saved SO document will be removed when you save.
                  </p>
                  <p v-if="savedSoFileName && !removeSavedSoFile" class="file-replace-note">
                    Choosing a new file above replaces the saved draft document.
                  </p>
                </template>
              </div>
            </div>
          </div>

          <!-- The budget route is stated before anything is sent, but it is OVCRIGE's
               decision: this approval always moves the proposal to APPROVED. -->
          <div class="routing-info" :class="needsBudget === false ? 'no-budget' : 'with-budget'">
            <p v-if="needsBudget === true">
              <strong>With Budget:</strong> OVCAF already validated this budget. Approving issues the Special
              Order and moves the proposal to <strong>APPROVED</strong> (Implementation Approved).
            </p>
            <p v-else-if="needsBudget === false">
              <strong>Without Budget:</strong> OVCRIGE sent this proposal straight to the Chancellor. Approving
              issues the Special Order and moves the proposal to <strong>APPROVED</strong> (Implementation
              Approved).
            </p>
            <p v-else>
              Approving issues the Special Order and moves the proposal to <strong>APPROVED</strong>
              (Implementation Approved).
            </p>
          </div>

          <!-- The real reason a failed approval did not go through. Nothing was saved
               on the server, so the form (including the SO number and file) stays open
               and can be retried. -->
          <p v-if="approvalError" class="modal-error" role="alert">{{ approvalError }}</p>
          <p v-if="draftError" class="modal-error" role="alert">{{ draftError }}</p>
          <p v-if="draftMessage" class="draft-success" role="status">{{ draftMessage }}</p>
          <p v-if="isSoDraft(proposal) && !draftMessage" class="draft-saved-note">
            This SO form is saved as a draft and has not been finalized.
          </p>
        </div>
        <div class="modal-actions">
          <button type="button" class="btn-cancel" :disabled="busy" @click="closeConfirm">Cancel</button>
          <button type="button" class="btn-secondary" :disabled="busy || !atOc" @click="saveDraft">
            {{ draftSaving ? 'Saving Draft...' : 'Save Draft' }}
          </button>
          <button type="button" class="btn-confirm btn-approve"
            :disabled="!soNumber.trim() || busy || !atOc" @click="confirmApproval">
            {{ soUploading ? 'Uploading & Approving...' : 'Confirm Approval' }}
          </button>
        </div>
        <p v-if="!soNumber.trim()" class="modal-hint">
          Please enter the Special Order number to proceed with the final approval.
        </p>
        <p v-else-if="!atOc" class="modal-hint">
          This proposal is no longer awaiting the Chancellor's final approval.
        </p>
      </div>
    </div>

    <!-- RETURN CONFIRMATION MODAL -->
    <div v-if="showReturnConfirm" class="modal-overlay" @click.self="closeReturn">
      <div class="modal">
        <div class="modal-header">
          <span>Return Proposal to ORPS</span>
          <span class="close" @click="closeReturn">&times;</span>
        </div>
        <div class="modal-body">
          <div class="check-icon return-icon">&#8617;</div>
          <h4>Return This Proposal?</h4>
          <p class="return-desc">
            The proposal goes back to the ORPS (RPS) queue (<strong>RETURNED_TO_RPS</strong>) for
            review and forwarding. No Special Order is issued and no approval is recorded.
          </p>
          <p v-if="chancellorNotes.trim()" class="return-notes">
            <strong>Remarks:</strong> {{ chancellorNotes.trim() }}
          </p>
          <!-- A failed return is a real failure: it is reported here and never shown as success. -->
          <p v-if="returnError" class="modal-error" role="alert">{{ returnError }}</p>
        </div>
        <div class="modal-actions">
          <button type="button" class="btn-cancel" :disabled="busy" @click="closeReturn">Cancel</button>
          <button type="button" class="btn-confirm btn-return" :disabled="busy" @click="returnToOrps">
            {{ actionLoading ? 'Returning...' : 'Return to ORPS' }}
          </button>
        </div>
      </div>
    </div>

    <!-- REJECTION CONFIRMATION MODAL -->
    <div v-if="showRejectConfirm" class="modal-overlay" @click.self="closeReject">
      <div class="modal">
        <div class="modal-header">
          <span>Reject Proposal</span>
          <span class="close" @click="closeReject">&times;</span>
        </div>
        <div class="modal-body">
          <div class="check-icon reject-icon">&#10005;</div>
          <h4>Reject This Proposal?</h4>
          <p class="return-desc">
            The proposal is rejected at the Chancellor's Office (<strong>REJECTED</strong>). This is the
            final decision: no Special Order is issued, and the Proponent is notified with your remarks.
          </p>
          <div class="so-field">
            <label class="so-label" for="ocRejectRemarks">
              Reason for rejection <span class="required">*</span>
            </label>
            <textarea
              id="ocRejectRemarks"
              v-model="rejectRemarks"
              class="reject-remarks"
              rows="4"
              placeholder="State why the proposal is rejected. The Proponent receives these remarks."
            ></textarea>
          </div>
          <!-- A failed rejection is a real failure: it is reported here and never shown as success. -->
          <p v-if="rejectError" class="modal-error" role="alert">{{ rejectError }}</p>
        </div>
        <div class="modal-actions">
          <button type="button" class="btn-cancel" :disabled="busy" @click="closeReject">Cancel</button>
          <button
            type="button"
            class="btn-confirm btn-reject"
            :disabled="!rejectRemarks.trim() || busy"
            @click="rejectAtOc"
          >
            {{ actionLoading ? 'Rejecting...' : 'Reject Proposal' }}
          </button>
        </div>
      </div>
    </div>

    <!-- SUCCESS MODAL -->
    <div v-if="showSuccess" class="modal-overlay" @click.self="handleSuccessClose">
      <div class="modal success-modal">
        <div class="modal-body">
          <div class="check-icon success">&#10003;</div>
          <p>{{ successMessage }}</p>
        </div>
        <div class="modal-actions center">
          <button class="btn-confirm btn-primary" @click="handleSuccessClose">OK</button>
        </div>
      </div>
    </div>

    <!-- The Special Order template preview/replace modal (institutional, OC-managed). -->
    <DocumentTemplateModal
      v-if="showSoTemplate"
      type="special-order"
      @close="showSoTemplate = false"
    />

    <!-- UNSAVED CHANGES: closing the SO form would lose the entered values. -->
    <ConfirmDialog v-if="showDiscardConfirm" type="warning" variant="confirm" title="Discard unsaved changes?"
      message="The SO details you entered have not been saved to a draft. Closing now will discard them."
      confirm-text="Discard" cancel-text="Keep editing" @confirm="confirmDiscard"
      @cancel="showDiscardConfirm = false" @close="showDiscardConfirm = false" />
  </div>
</template>

<script>
import api from '@/utils/api'
import BackButton from '@/components/BackButton.vue'
import ProposalFieldSection from '@/components/ProposalFieldSection.vue'
import ConfirmDialog from '@/components/ConfirmDialog.vue'
import DocumentTemplateModal from '@/components/DocumentTemplateModal.vue'
import { PROPOSAL_FIELD_SECTIONS, buildFieldRemarkIndex } from '@/utils/proposalFields'
import { statusTone } from '@/utils/statusTone.js'
import { proposalStatusLabel } from '@/utils/proposalStatus.js'
import { downloadUploadedFile } from '@/utils/fileDownload'
import { downloadProposalRecord } from '@/utils/proposalDetailsDocument'
import { isSoDraft, soDraftFileLabel, draftSnapshot } from '@/utils/soDraft'
import { buildProposalTimeline } from '@/utils/proposalTimeline.js'

// Mirrors the server's Special Order rules (rpis.special-order.max-size-mb in the
// backend configuration). The server remains authoritative and validates the real
// bytes; the same extension, media-type and size rules are checked here so an invalid
// file is reported next to the control before any request is sent.
const SO_MAX_MB = 10
const SO_MAX_BYTES = SO_MAX_MB * 1024 * 1024
const SO_EXTENSIONS = ['pdf', 'doc', 'docx']
// The media types the backend accepts for those extensions (plus a missing or generic
// type, which browsers report for some Word files). The backend additionally verifies
// the file signature, so a renamed file is still refused there.
const SO_MEDIA_TYPES = new Set([
  'application/pdf',
  'application/msword',
  'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
  'application/zip',
  'application/x-zip-compressed',
])
const SO_FORMAT_MESSAGE = 'Unsupported file format. Please upload a PDF, DOC, or DOCX file.'
const SO_SIZE_MESSAGE = `File exceeds the ${SO_MAX_MB} MB limit. Please select a smaller file.`

// The budget route (with/without budget) is OVCRIGE's decision, recorded when the
// proposal was forwarded after REC review. The Chancellor's Office reads it from the
// proposal itself - there is nothing to choose here and nothing to remember in the tab.

export default {
  name: 'FinalApproval',
  components: { ProposalFieldSection, ConfirmDialog, DocumentTemplateModal },
  data() {
    return {
      proposal: {},
      loading: true,
      error: null,
      showConfirm: false,
      /** The Special Order template preview/replace modal. */
      showSoTemplate: false,
      showReturnConfirm: false,
      showRejectConfirm: false,
      showSuccess: false,
      successMessage: '',
      actionLoading: false,
      chancellorNotes: '',
      needsBudget: null,
      soNumber: '',
      soFile: null,
      soFileError: '',
      soUploading: false,
      approvalError: '',
      returnError: '',
      rejectRemarks: '',
      rejectError: '',
      // Audited status transitions for the Approval Trail, newest first from the API.
      statusHistory: [],
      historyError: '',
      // SO draft state
      draftSaving: false,
      draftError: '',
      draftMessage: '',
      removeSavedSoFile: false,
      showDiscardConfirm: false,
      formSnapshot: '',
      // Proposal details document
      downloadLoading: false,
      downloadError: '',
      // Field-level remarks of the active revision round.
      PROPOSAL_FIELD_SECTIONS,
      remarksResponse: null,
      remarksError: '',
    }
  },
  computed: {
    remarkIndex() {
      return buildFieldRemarkIndex(this.remarksResponse)
    },
    /**
     * The Approval Trail: recorded status transitions plus the workflow milestones the
     * card has always shown, ordered newest first by the raw event timestamp. The
     * builder also keeps every history row that is not folded into a milestone, so no
     * recorded event is dropped by the display.
     */
    approvalTrail() {
      return buildProposalTimeline(this.proposal, this.statusHistory)
    },
    /** True only while the proposal is still waiting for the Chancellor. */
    atOc() {
      return String(this.proposal?.status ?? '').trim().toUpperCase() === 'FOR_OC_APPROVAL'
    },
    /** The SO document saved by an earlier draft (empty when there is none). */
    savedSoFileName() {
      return isSoDraft(this.proposal) ? soDraftFileLabel(this.proposal) : ''
    },
    /** The file the form currently represents, saved or newly picked. */
    currentSoFileName() {
      if (this.soFile) return this.soFile.name
      if (this.removeSavedSoFile) return ''
      return this.savedSoFileName
    },
    formSnapshotValue() {
      return draftSnapshot({
        soNumber: this.soNumber,
        chancellorNotes: this.chancellorNotes,
        fileName: this.currentSoFileName,
      })
    },
    formDirty() {
      return this.formSnapshot !== '' && this.formSnapshotValue !== this.formSnapshot
    },
    busy() {
      return this.draftSaving || this.soUploading || this.actionLoading
    },
    /**
     * The approval is a single workflow action in both routes: it records the Special
     * Order and moves the proposal to Implementation Approved. The budget route was
     * already decided by OVCRIGE, so the label never promises a forwarding that the
     * Chancellor's Office does not perform.
     */
    approvalActionLabel() {
      return 'Approve & Issue Special Order'
    },
    /** Mirrors the server's draft rule: an SO number or an SO document is required. */
    canSaveDraft() {
      return Boolean(
        String(this.soNumber || '').trim() ||
          this.soFile ||
          (this.savedSoFileName && !this.removeSavedSoFile),
      )
    },
  },
  async mounted() {
    await this.loadProposal()
    await this.loadStatusHistory()
    await this.loadFieldRemarks()
  },
  methods: {
    statusTone,
    proposalStatusLabel,
    // Exposed as a method, never as a computed: the template calls it with a
    // proposal, and a computed would expose its (boolean) result instead of the
    // function - which crashed the confirmation dialog when the Approve button
    // opened it.
    isSoDraft,
    /**
     * The audited status transitions of this proposal. The endpoint already returns
     * them newest first; the timeline builder re-sorts by the raw timestamp so the
     * display never depends on the order a formatted date string happened to produce.
     */
    async loadStatusHistory() {
      if (!this.proposal.id) return
      try {
        const res = await api.get(`/api/proposals/${this.proposal.id}/status-history`)
        this.statusHistory = Array.isArray(res.data) ? res.data : []
        this.historyError = ''
      } catch (err) {
        console.error(err)
        this.statusHistory = []
        this.historyError = 'Unable to load the recorded approval events.'
      }
    },
    /** Date AND time, so events recorded on the same day are visibly ordered. */
    formatTrailTime(value) {
      if (!value) return ''
      const date = new Date(value)
      if (Number.isNaN(date.getTime())) return ''
      return date.toLocaleString('en-US', {
        year: 'numeric',
        month: 'short',
        day: 'numeric',
        hour: 'numeric',
        minute: '2-digit',
      })
    },
    /** A readable size for the selected attachment (e.g. "1.4 MB"). */
    formatFileSize(bytes) {
      const size = Number(bytes)
      if (!Number.isFinite(size) || size <= 0) return '0 KB'
      if (size >= 1024 * 1024) return `${(size / (1024 * 1024)).toFixed(1)} MB`
      return `${Math.max(1, Math.round(size / 1024))} KB`
    },
    async loadFieldRemarks() {
      if (!this.proposal.id) return
      try {
        const res = await api.get(`/api/proposals/${this.proposal.id}/field-remarks`)
        this.remarksResponse = res.data || null
        this.remarksError = ''
      } catch (err) {
        console.error(err)
        this.remarksResponse = null
        this.remarksError = 'Unable to load the existing remarks.'
      }
    },
    onRemarkSaved(item) {
      const current = { ...(this.remarksResponse || { activeRound: 1, rounds: [] }) }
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
      this.remarksResponse = { ...current, rounds }
    },
    onRemarkRemoved(remarkId) {
      if (!this.remarksResponse) return
      const rounds = (this.remarksResponse.rounds || []).map((round) => ({
        ...round,
        remarks: (round.remarks || []).filter((row) => row.id !== remarkId),
      }))
      this.remarksResponse = { ...this.remarksResponse, rounds }
    },
    async loadProposal() {
      this.loading = true
      this.error = null
      try {
        const proposalId = this.$route.params.id
        if (!proposalId) {
          this.error = 'No proposal ID provided.'
          this.loading = false
          return
        }
        const res = await api.get(`/api/proposals/${proposalId}`)
        this.proposal = res.data || {}
        this.applyProposalPrefill()
      } catch (err) {
        console.error('Failed to load proposal:', err)
        this.error = 'Failed to load proposal details. Check that the backend is running.'
      } finally {
        this.loading = false
      }
    },
    /**
     * Restores the SO form from the proposal. Only a saved draft (or a proposal
     * being reopened) owns `remarks`: on an untouched proposal that field may hold
     * the REC reviewer's comment and must never appear as the Chancellor's notes.
     *
     * The budget route is a stored property of the record (needs_budget) decided by
     * OVCRIGE when it forwarded the proposal. The page only displays it; an unrecorded
     * route (legacy record) is simply shown as such.
     */
    applyProposalPrefill() {
      const draft = isSoDraft(this.proposal)
      this.soNumber = draft ? this.proposal.soNumber || '' : ''
      const storedRoute = this.proposal.needsBudget
      this.needsBudget = storedRoute === true || storedRoute === false ? storedRoute : null
      this.chancellorNotes = draft ? this.proposal.remarks || '' : ''
      this.soFile = null
      this.soFileError = ''
      this.removeSavedSoFile = false
      this.draftError = ''
      this.draftMessage = ''
      this.approvalError = ''
      if (this.$refs.soFileInput) {
        this.$refs.soFileInput.value = ''
      }
      this.formSnapshot = this.formSnapshotValue
    },
    handleSoFileChange(event) {
      const file = event.target.files[0]
      this.approvalError = ''
      this.draftError = ''
      this.draftMessage = ''
      this.soFileError = ''
      // A newly picked file replaces the stored draft document; the note beside the
      // saved draft says so before the file is chosen.
      this.removeSavedSoFile = false
      if (!file) {
        this.soFile = null
        return
      }
      const extension = file.name.includes('.')
        ? file.name.split('.').pop().toLowerCase()
        : ''
      if (!SO_EXTENSIONS.includes(extension)) {
        this.soFile = null
        event.target.value = ''
        this.soFileError = SO_FORMAT_MESSAGE
        return
      }
      // A declared media type must be one the backend accepts. An empty or generic
      // type is allowed because some browsers report it for Word files; the server
      // still checks the file signature before storing anything.
      const mediaType = String(file.type || '').trim().toLowerCase()
      if (mediaType && mediaType !== 'application/octet-stream' && !SO_MEDIA_TYPES.has(mediaType)) {
        this.soFile = null
        event.target.value = ''
        this.soFileError = SO_FORMAT_MESSAGE
        return
      }
      if (file.size > SO_MAX_BYTES) {
        this.soFile = null
        event.target.value = ''
        this.soFileError = SO_SIZE_MESSAGE
        return
      }
      if (file.size === 0) {
        this.soFile = null
        event.target.value = ''
        this.soFileError = 'The selected file is empty. Please choose a valid file.'
        return
      }
      this.soFile = file
    },
    removeSoFile() {
      this.soFile = null
      this.soFileError = ''
      this.approvalError = ''
      this.draftError = ''
      this.draftMessage = ''
      if (this.$refs.soFileInput) {
        this.$refs.soFileInput.value = ''
      }
    },
    markSavedSoFileRemoved() {
      this.removeSavedSoFile = true
      this.soFileError = ''
      this.draftError = ''
      this.draftMessage = ''
    },
    async downloadSavedSoFile() {
      try {
        await downloadUploadedFile(this.proposal.soFilePath, this.proposal.soFileName)
      } catch (err) {
        console.error('Failed to download the saved SO document:', err)
        this.draftError = 'The saved SO document could not be downloaded.'
      }
    },
    closeConfirm() {
      // Never close the form while a request is in flight, so a double click or an
      // overlay click cannot hide (or repeat) a submission that is already running.
      if (this.busy) return
      // Unsaved entries would be lost: ask before closing.
      if (this.formDirty) {
        this.showDiscardConfirm = true
        return
      }
      this.hideConfirm()
    },
    hideConfirm() {
      this.showConfirm = false
      this.approvalError = ''
      this.draftError = ''
      this.draftMessage = ''
    },
    confirmDiscard() {
      this.showDiscardConfirm = false
      // Restore the values that are actually saved on the proposal.
      this.applyProposalPrefill()
      this.hideConfirm()
    },
    async saveDraft() {
      if (this.busy) return
      this.draftError = ''
      this.draftMessage = ''
      if (!this.atOc) {
        this.draftError = 'Only a proposal awaiting final approval can save an SO draft.'
        return
      }
      if (!this.canSaveDraft) {
        this.draftError = 'Enter the SO number or attach the SO document before saving a draft.'
        return
      }

      this.draftSaving = true
      try {
        const proposalId = this.proposal.id || this.$route.params.id
        const formData = new FormData()
        formData.append('soNumber', String(this.soNumber || '').trim())
        if (this.chancellorNotes && this.chancellorNotes.trim()) {
          formData.append('chancellorNotes', this.chancellorNotes.trim())
        }
        if (this.soFile) {
          formData.append('soFile', this.soFile)
        }
        if (this.removeSavedSoFile) {
          formData.append('removeSoFile', 'true')
        }

        const res = await api.put(`/api/proposals/${proposalId}/special-order-draft`, formData)
        const saved = res.data?.proposal
        if (saved) {
          // Merge only the SO fields: the page's other data (reviews, remarks) stays.
          this.proposal = {
            ...this.proposal,
            status: saved.status,
            soNumber: saved.soNumber,
            soFileName: saved.soFileName,
            soFilePath: saved.soFilePath,
            soUploadedAt: saved.soUploadedAt,
            needsBudget: saved.needsBudget,
            remarks: saved.remarks,
          }
        }
        this.soFile = null
        this.removeSavedSoFile = false
        if (this.$refs.soFileInput) {
          this.$refs.soFileInput.value = ''
        }
        this.formSnapshot = this.formSnapshotValue
        this.draftMessage = res.data?.message || 'SO draft saved.'
      } catch (err) {
        console.error('Saving the SO draft failed:', err)
        const status = err.response?.status
        let errorMsg = err.response?.data?.error || err.response?.data?.message
        if (!errorMsg && status === 413) {
          errorMsg = `The Special Order document is too large for the server. The maximum accepted size is ${SO_MAX_MB} MB.`
        }
        if (!errorMsg) {
          errorMsg = err.message || 'Unknown error occurred.'
        }
        // Everything typed stays in place so the draft can be corrected and retried.
        this.draftError = errorMsg
      } finally {
        this.draftSaving = false
      }
    },
    async downloadDetails() {
      if (this.downloadLoading) return
      const proposalId = this.proposal.id || this.$route.params.id
      if (!proposalId) return

      this.downloadError = ''
      this.downloadLoading = true
      try {
        // The shared role-neutral document: re-reads the proposal and its reviews by id
        // so the printed record always matches what the server holds now.
        await downloadProposalRecord({
          proposalId,
          proposal: this.proposal,
          remarks: this.remarksResponse,
        })
      } catch (err) {
        console.error('Preparing the proposal details document failed:', err)
        this.downloadError = 'The proposal details could not be prepared. Please try again.'
      } finally {
        this.downloadLoading = false
      }
    },
    /**
     * "Approve & Issue Special Order" opens the confirmation. The budget route was
     * already decided by OVCRIGE, so there is nothing to select first.
     */
    openApproval() {
      if (this.busy || !this.atOc) return
      this.approvalError = ''
      this.draftError = ''
      this.draftMessage = ''
      this.showConfirm = true
    },
    openReturn() {
      if (this.busy || !this.atOc) return
      this.returnError = ''
      this.showReturnConfirm = true
    },
    closeReturn() {
      if (this.busy) return
      this.showReturnConfirm = false
      this.returnError = ''
    },
    openReject() {
      if (this.busy || !this.atOc) return
      this.rejectError = ''
      this.showRejectConfirm = true
    },
    closeReject() {
      if (this.busy) return
      this.showRejectConfirm = false
      this.rejectError = ''
    },
    /**
     * Re-read the proposal after an action so the page shows the status the server
     * actually stored. Deliberately quiet: a failed refresh must not replace the
     * confirmed result with a page error.
     */
    async refreshProposalState() {
      const proposalId = this.proposal.id || this.$route.params.id
      if (!proposalId) return
      try {
        const res = await api.get(`/api/proposals/${proposalId}`)
        if (res.data) {
          this.proposal = res.data
          this.applyProposalPrefill()
        }
        // The action just recorded a transition, so the Approval Trail must re-read
        // the audited history instead of showing the state before the action.
        await this.loadStatusHistory()
      } catch (err) {
        console.error('Refreshing the proposal after the action failed:', err)
      }
    },
    async confirmApproval() {
      if (!this.soNumber || !this.soNumber.trim()) {
        return
      }
      // One submission at a time: a second click while the first request is in
      // flight must not create a duplicate approval/SO record.
      if (this.busy) {
        return
      }
      // The route is OVCRIGE's decision and the server keeps it; the approval itself
      // only needs the Special Order and the current OC stage.
      if (!this.atOc) {
        this.approvalError = 'This proposal is no longer awaiting the Chancellor\'s final approval.'
        return
      }
      this.approvalError = ''
      this.draftError = ''
      this.draftMessage = ''
      this.actionLoading = true
      this.soUploading = true
      try {
        const proposalId = this.$route.params.id

        // Build FormData for multipart request. The Content-Type (including the
        // multipart boundary) is left to the browser/axios: setting it manually hides
        // the boundary and makes the request unreadable to the server.
        const formData = new FormData()
        formData.append('soNumber', this.soNumber.trim())
        if (this.chancellorNotes && this.chancellorNotes.trim()) {
          formData.append('chancellorNotes', this.chancellorNotes.trim())
        }
        if (this.soFile) {
          formData.append('soFile', this.soFile)
        }
        if (this.removeSavedSoFile) {
          // A draft document the user removed must not be resurrected by the approval.
          formData.append('removeSoFile', 'true')
        }

        const res = await api.put(
          `/api/proposals/${proposalId}/approve-with-so`,
          formData
        )

        // The server confirms the whole operation; only now does the form close and
        // the success state appear. The page is refreshed first so the status shown
        // is the one the server actually stored.
        this.showConfirm = false
        await this.refreshProposalState()
        this.successMessage = res.data?.message || 'Proposal approved with Special Order.'
        this.showSuccess = true
      } catch (err) {
        console.error('Approval failed:', err)
        const status = err.response?.status
        let errorMsg = err.response?.data?.error || err.response?.data?.message
        if (!errorMsg && status === 413) {
          errorMsg = `The Special Order document is too large for the server. The maximum accepted size is ${SO_MAX_MB} MB.`
        }
        if (!errorMsg) {
          errorMsg = err.message || 'Unknown error occurred.'
        }
        // The proposal was not changed. Keep the confirmation form (SO number and
        // file) open so the request can be corrected and retried, and never show the
        // green success state for a failed approval.
        this.approvalError = `Approval failed: ${errorMsg}`
      } finally {
        this.actionLoading = false
        this.soUploading = false
      }
    },
    /**
     * Return the proposal to ORPS (RPS) through its own endpoint. This is a real status
     * transition (FOR_OC_APPROVAL -> RETURNED_TO_RPS), so it is sent only after the
     * confirmation and reported only when the server accepts it. A failure never
     * reaches the green success dialog.
     */
    async returnToOrps() {
      if (this.busy) return
      if (!this.atOc) {
        this.returnError =
          'Only a proposal awaiting the Chancellor\'s final approval can be returned to ORPS.'
        return
      }
      this.returnError = ''
      this.actionLoading = true
      try {
        const proposalId = this.proposal.id || this.$route.params.id
        const remarks = String(this.chancellorNotes || '').trim()
        const res = await api.put(`/api/proposals/${proposalId}/return-to-orps`, {
          remarks: remarks || null,
        })
        this.showReturnConfirm = false
        await this.refreshProposalState()
        this.successMessage =
          res.data?.message || 'Proposal returned to ORPS for review and forwarding.'
        this.showSuccess = true
      } catch (err) {
        console.error('Return to ORPS failed:', err)
        const status = err.response?.status
        const errorMsg =
          err.response?.data?.error ||
          err.response?.data?.message ||
          (status === 409
            ? 'This proposal is no longer awaiting the Chancellor\'s final approval.'
            : '') ||
          err.message ||
          'The proposal could not be returned to ORPS.'
        this.returnError = `Return failed: ${errorMsg}`
        // A conflict means the record moved on (another office acted first): re-read it
        // so the page stops offering an action the server no longer allows.
        if (status === 409) await this.refreshProposalState()
      } finally {
        this.actionLoading = false
      }
    },
    handleSuccessClose() {
      this.showSuccess = false
      this.$router.push('/oc-dashboard')
    },
    /**
     * Reject the proposal at the Chancellor's Office. OC is the final approving
     * authority, so this is a terminal decision (FOR_OC_APPROVAL -> REJECTED), not a
     * hand-off: the remarks are mandatory and the Proponent is notified.
     */
    async rejectAtOc() {
      if (this.busy) return
      const remarks = String(this.rejectRemarks || '').trim()
      if (!remarks) {
        this.rejectError = 'Rejection remarks are required.'
        return
      }
      if (!this.atOc) {
        this.rejectError =
          'Only a proposal awaiting the Chancellor\'s final approval can be rejected.'
        return
      }
      this.rejectError = ''
      this.actionLoading = true
      try {
        const proposalId = this.proposal.id || this.$route.params.id
        const res = await api.put(`/api/proposals/${proposalId}/reject`, { remarks })
        this.showRejectConfirm = false
        await this.refreshProposalState()
        this.successMessage = res.data?.message || 'Proposal rejected. The Proponent has been notified.'
        this.showSuccess = true
      } catch (err) {
        console.error('Rejection failed:', err)
        const status = err.response?.status
        const errorMsg =
          err.response?.data?.error ||
          err.response?.data?.message ||
          (status === 409
            ? 'This proposal is no longer awaiting the Chancellor\'s final approval.'
            : '') ||
          err.message ||
          'The proposal could not be rejected.'
        this.rejectError = `Rejection failed: ${errorMsg}`
        if (status === 409) await this.refreshProposalState()
      } finally {
        this.actionLoading = false
      }
    },
  },
}
</script>

<style scoped>
* {
  box-sizing: border-box;
}

.page {
  padding: 24px;
  background: #f1f5f9;
  min-height: 100%;
  font-family: var(--ui-font-ui);
}

.back-link {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 20px;
}

.download-error {
  margin: -8px 0 16px;
}


.center {
  text-align: center;
  padding: 60px 40px !important;
}

/* Layout */
.layout {
  display: grid;
  grid-template-columns: 1fr 420px;
  gap: 24px;
  align-items: start;
}

@media (max-width: 960px) {
  .layout {
    grid-template-columns: 1fr;
  }
}

/* Cards */
.card {
  background: #fff;
  border-radius: 14px;
  padding: 24px;
  margin-bottom: 20px;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.06);
  border: 1px solid #e2e8f0;
}

.card h3 {
  font-size: var(--ui-font-card-title);
  font-weight: var(--ui-weight-semibold);
  color: #1e293b;
  margin: 0 0 16px 0;
  padding-bottom: 10px;
  border-bottom: 2px solid #f1f5f9;
}

/* Proposal Header */
.proposal-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 12px;
  margin-bottom: 20px;
}

.proposal-header h1 {
  font-size: var(--ui-font-page-title);
  font-weight: var(--ui-weight-bold);
  color: #0f172a;
  margin: 0;
  line-height: var(--ui-line-tight);
}

/* Geometry only; the tone comes from assets/status.css. */
.status-badge {
  font-size: var(--ui-font-caption);
  font-weight: var(--ui-weight-semibold);
  padding: 5px 12px;
  border-radius: 20px;
  white-space: nowrap;
  flex-shrink: 0;
}

/* Meta Grid */
.proposal-meta {
  display: grid;
  grid-template-columns: 1fr 1fr 1fr 1fr;
  gap: 16px;
}

@media (max-width: 600px) {
  .proposal-meta {
    grid-template-columns: 1fr 1fr;
  }
}

.meta-label {
  font-size: var(--ui-font-label);
  color: #94a3b8;
  text-transform: uppercase;
  letter-spacing: var(--ui-tracking-caps);
  font-weight: var(--ui-weight-semibold);
}

.meta-value {
  font-weight: var(--ui-weight-semibold);
  color: #334155;
  margin: 4px 0 0 0;
  font-size: var(--ui-font-small);
}

/* Summary */
.summary-text {
  font-size: var(--ui-font-body);
  color: #475569;
  line-height: var(--ui-line-body);
  text-align: justify;
  margin: 0;
}

/* Textarea */
textarea {
  width: 100%;
  min-height: 130px;
  border-radius: 10px;
  border: 1px solid #d1d5db;
  padding: 14px;
  font-size: var(--ui-field-font);
  font-family: inherit;
  resize: vertical;
  outline: none;
  transition: border-color 0.2s;
}

textarea:focus {
  border-color: #6366f1;
  box-shadow: 0 0 0 3px rgba(99, 102, 241, 0.1);
}

/* Timeline */
.timeline {
  display: flex;
  flex-direction: column;
  gap: 0;
}

.timeline-item {
  display: flex;
  gap: 14px;
  padding: 14px 0;
  position: relative;
}

.timeline-item:not(:last-child)::after {
  content: '';
  position: absolute;
  left: 5px;
  top: 32px;
  bottom: 0;
  width: 2px;
  background: #e2e8f0;
}

.dot {
  width: 12px;
  height: 12px;
  border-radius: 50%;
  background: #cbd5e1;
  margin-top: 4px;
  flex-shrink: 0;
  z-index: 1;
}

.timeline-item.done .dot {
  background: var(--status-approved-solid);
}

.timeline-item.current .dot {
  background: var(--status-pending-solid);
}

.dot.pulse {
  box-shadow: 0 0 0 4px rgba(245, 158, 11, 0.25);
}

.tl-title {
  font-size: var(--ui-font-small);
  font-weight: var(--ui-weight-bold);
  color: #1e293b;
  margin: 0;
}

.tl-desc {
  font-size: var(--ui-font-caption);
  color: var(--ui-text-muted);
  margin: 2px 0;
}

.timeline-item small {
  font-size: var(--ui-font-caption);
  color: #94a3b8;
}

/* Who recorded the event and why; both come from the audited history row. */
.tl-actor {
  display: block;
  margin-top: 2px;
}

.tl-remarks {
  margin: 6px 0 0 !important;
  padding: 6px 10px;
  border-radius: 6px;
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  color: #475569 !important;
  font-size: var(--ui-font-caption) !important;
  line-height: var(--ui-line-snug);
  text-align: left;
}

.tl-error {
  margin: 6px 0 0 !important;
  font-size: var(--ui-font-caption) !important;
  color: #b45309 !important;
}

/* Budget Route (read-only: OVCRIGE decided it before the proposal arrived) */
.budget-desc {
  font-size: var(--ui-font-caption);
  color: var(--ui-text-muted);
  margin: 0 0 14px 0;
}

.budget-content {
  display: flex;
  flex-direction: column;
  gap: 4px;
  flex: 1;
}

.budget-title {
  font-size: var(--ui-font-body);
  font-weight: var(--ui-weight-semibold);
  color: #1e293b;
  line-height: var(--ui-line-snug);
}

.budget-description {
  font-size: var(--ui-font-small);
  color: var(--ui-text-muted);
  line-height: var(--ui-line-body);
}

/* The one selected classification is stated in words, not only by a border colour. */
.budget-selected-tag {
  align-self: center;
  flex-shrink: 0;
  padding: 2px 9px;
  border-radius: 999px;
  background: #2563eb;
  color: #ffffff;
  font-size: var(--ui-font-caption);
  font-weight: var(--ui-weight-semibold);
  letter-spacing: var(--ui-tracking-caps);
  text-transform: uppercase;
}

/* Action Buttons */
.action-buttons {
  display: flex;
  gap: 12px;
}

/* Layout only; .btn-approve supplies the green. */
.btn-approve {
  flex: 1;
  padding: 14px 24px;
  border-radius: 12px;
  font-size: var(--ui-control-font-lg);
  font-weight: var(--ui-weight-semibold);
  cursor: pointer;
  transition: all 0.2s;
}

.btn-approve:hover:not(:disabled) {
  transform: translateY(-1px);
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.15);
}

.btn-approve.disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.btn-approve:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

/* Layout only; .btn-return supplies the amber. */
.btn-return {
  padding: 14px 28px;
  border-radius: 12px;
  font-size: var(--ui-control-font-lg);
  font-weight: var(--ui-weight-semibold);
  cursor: pointer;
  transition: all 0.2s;
}

.btn-return:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

/* Layout only; .btn-reject supplies the red (assets/actions.css). */
.btn-reject {
  padding: 14px 28px;
  border-radius: 12px;
  font-size: var(--ui-control-font-lg);
  font-weight: var(--ui-weight-semibold);
  cursor: pointer;
  transition: all 0.2s;
}

.btn-reject:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.hint {
  text-align: center;
  font-size: var(--ui-font-caption);
  color: #94a3b8;
  margin-top: 10px;
}

/* A record that has left the Chancellor has no actions; say why in place of the buttons. */
.hint.decision-locked {
  text-align: left;
  font-size: var(--ui-font-caption);
  line-height: var(--ui-line-body);
  color: #475569;
}

/* Error */
.error-text {
  color: #dc2626;
  font-size: var(--ui-font-small);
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
  animation: fadeIn 0.15s;
}

.modal {
  width: 440px;
  background: #ffffff;
  border-radius: 16px;
  box-shadow: 0 25px 50px rgba(0, 0, 0, 0.25);
  padding: 24px;
  animation: slideUp 0.2s ease;
}

.success-modal {
  width: 400px;
}

.modal-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: var(--ui-font-body-lg);
  font-weight: var(--ui-weight-semibold);
  color: #1e293b;
}

.close {
  cursor: pointer;
  font-size: var(--ui-icon-2xl);
  color: #94a3b8;
  line-height: var(--ui-line-none);
  transition: color 0.2s;
}

.close:hover {
  color: #475569;
}

.modal-body {
  text-align: center;
  margin: 24px 0;
}

.check-icon {
  width: 56px;
  height: 56px;
  background: #dcfce7;
  color: #16a34a;
  border-radius: 50%;
  font-size: var(--ui-icon-2xl);
  display: flex;
  align-items: center;
  justify-content: center;
  margin: 0 auto 16px auto;
}

.check-icon.success {
  background: #dcfce7;
  color: #16a34a;
}

/* The rejection confirmation reuses the modal icon as a red cross, so the action
   is distinguishable before the remarks are read. */
.check-icon.reject-icon {
  background: #fee2e2;
  color: #dc2626;
}

.modal-body h4 {
  margin: 0 0 8px 0;
  font-size: var(--ui-font-body-lg);
  color: #1e293b;
}

.modal-body p {
  font-size: var(--ui-font-small);
  color: var(--ui-text-muted);
  margin: 0;
  line-height: var(--ui-line-body);
}

.modal-actions {
  display: flex;
  gap: 12px;
}

.modal-actions.center {
  justify-content: center;
}

/* Modal buttons: layout only; .btn-cancel / .btn-approve / .btn-primary supply colours. */
.btn-cancel {
  flex: 1;
  padding: 11px;
  border-radius: 10px;
  font-size: var(--ui-control-font-md);
  font-weight: var(--ui-weight-semibold);
  cursor: pointer;
  transition: background 0.2s;
}

.btn-confirm {
  flex: 1;
  padding: 11px;
  border-radius: 10px;
  font-size: var(--ui-control-font-md);
  font-weight: var(--ui-weight-semibold);
  cursor: pointer;
  transition: background 0.2s;
}

.btn-confirm:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

/* SO Modal Styles */
.so-modal {
  width: 500px;
}

.so-section {
  margin: 16px 0;
  text-align: left;
}

.so-field {
  margin-bottom: 14px;
}

.so-label {
  display: block;
  font-size: var(--ui-font-label);
  font-weight: var(--ui-weight-semibold);
  color: #334155;
  margin-bottom: 6px;
}

.so-label .required {
  color: #dc2626;
}

/* The template action sits above the attachment label, so it reads as a property of the
   form rather than as a third option next to the attachment itself. */
.so-template-btn {
  margin-bottom: 12px;
}

/* What the attachment is, then the rules - both visible before a file is chosen. */
.so-field-help {
  margin: 0 0 8px;
  font-size: var(--ui-font-caption);
  line-height: var(--ui-line-body);
  color: var(--ui-text-muted);
  text-align: left;
}

.so-instructions {
  margin: 0 0 10px;
  padding: 10px 14px;
  border: 1px solid #dbeafe;
  border-left: 3px solid #3b82f6;
  border-radius: 8px;
  background: #f8faff;
}

.so-instructions-title {
  margin: 0 0 6px;
  font-size: var(--ui-font-caption);
  font-weight: var(--ui-weight-bold);
  letter-spacing: var(--ui-tracking-label);
  text-transform: uppercase;
  color: #1e3a8a;
}

.so-instructions-list {
  margin: 0;
  padding-left: 18px;
  font-size: var(--ui-font-small);
  line-height: var(--ui-line-body);
  color: #475569;
}

.so-instructions-list li + li {
  margin-top: 2px;
}

.so-file-error {
  margin: 8px 0 0 !important;
  padding: 8px 12px;
  border-radius: 8px;
  background: #fef2f2;
  border: 1px solid #fecaca;
  color: #b91c1c !important;
  font-size: var(--ui-font-caption) !important;
  font-weight: var(--ui-weight-medium);
  text-align: left;
  line-height: var(--ui-line-body);
}

/* The selected file's size sits beside its name. */
.file-size {
  flex-shrink: 0;
  font-size: var(--ui-font-caption);
  font-weight: var(--ui-weight-semibold);
  color: #166534;
  white-space: nowrap;
}

.file-replace-note {
  margin: 8px 0 0 !important;
  font-size: var(--ui-font-caption) !important;
  color: #64748b !important;
  text-align: left;
}

.so-input {
  width: 100%;
  padding: 10px 14px;
  border: 1px solid #d1d5db;
  border-radius: 8px;
  font-size: var(--ui-font-body);
  font-family: inherit;
  outline: none;
  transition: border-color 0.2s;
}

.so-input:focus {
  border-color: #6366f1;
  box-shadow: 0 0 0 3px rgba(99, 102, 241, 0.1);
}

.file-upload-wrapper {
  position: relative;
}

.so-file-input {
  width: 100%;
  padding: 8px;
  border: 1px dashed #d1d5db;
  border-radius: 8px;
  font-size: var(--ui-font-small);
  cursor: pointer;
  background: #f8fafc;
}

.so-file-input:hover {
  border-color: #93c5fd;
  background: #eff6ff;
}

.file-display {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 8px;
  padding: 8px 12px;
  background: #f0fdf4;
  border: 1px solid #bbf7d0;
  border-radius: 8px;
}

.file-icon {
  font-size: var(--ui-font-body-lg);
}

.file-name {
  flex: 1;
  font-size: var(--ui-font-small);
  color: #166534;
  font-weight: var(--ui-weight-medium);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.file-remove {
  background: none;
  border: none;
  color: #dc2626;
  font-size: var(--ui-font-section-title);
  cursor: pointer;
  padding: 0 4px;
  line-height: var(--ui-line-none);
}

.file-remove:hover {
  color: #991b1b;
}

/* The SO document already stored by a draft. */
.saved-file {
  background: #eff6ff;
  border-color: #bfdbfe;
}

.saved-file .file-name {
  color: #1d4ed8;
}

.saved-tag {
  padding: 2px 8px;
  border-radius: 999px;
  background: #dbeafe;
  color: #1d4ed8;
  font-size: var(--ui-font-caption);
  font-weight: var(--ui-weight-semibold);
  white-space: nowrap;
}

.file-link {
  background: none;
  border: none;
  color: #1d4ed8;
  font-size: var(--ui-font-caption);
  font-weight: var(--ui-weight-semibold);
  cursor: pointer;
  padding: 0 4px;
  text-decoration: underline;
}

.saved-file-note {
  margin-top: 8px;
  font-size: var(--ui-font-caption);
  color: #b45309;
}

/* Draft save feedback inside the modal. */
.draft-success {
  margin-top: 14px !important;
  padding: 10px 14px;
  border-radius: 8px;
  background: #f0fdf4;
  border: 1px solid #bbf7d0;
  color: #166534 !important;
  font-size: var(--ui-font-small) !important;
  font-weight: var(--ui-weight-semibold);
  text-align: left;
}

.draft-saved-note {
  margin-top: 10px !important;
  font-size: var(--ui-font-caption) !important;
  color: #1d4ed8 !important;
  font-style: italic;
}

/* The three modal actions share the width evenly. */
.modal-actions .btn-secondary {
  flex: 1;
  padding: 11px;
  border-radius: 10px;
  font-size: var(--ui-control-font-md);
  font-weight: var(--ui-weight-semibold);
}

.modal-actions .btn-secondary:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.routing-info {
  margin-top: 16px;
  padding: 12px 16px;
  border-radius: 8px;
  text-align: left;
}

.routing-info.with-budget {
  background: #eff6ff;
  border: 1px solid #bfdbfe;
}

.routing-info.no-budget {
  background: #f0fdf4;
  border: 1px solid #bbf7d0;
}

.routing-info p {
  font-size: var(--ui-font-small);
  color: #475569;
  margin: 0;
  line-height: var(--ui-line-body);
}

.routing-info p strong {
  color: #1e293b;
}

.modal-hint {
  text-align: center;
  font-size: var(--ui-font-caption);
  color: #94a3b8;
  margin-top: 10px;
}

.modal-error {
  margin-top: 14px !important;
  padding: 10px 14px;
  border-radius: 8px;
  background: #fef2f2;
  border: 1px solid #fecaca;
  color: #b91c1c !important;
  font-size: var(--ui-font-caption) !important;
  font-weight: var(--ui-weight-medium);
  text-align: left;
  line-height: var(--ui-line-body);
}

.return-desc {
  font-size: var(--ui-font-caption);
  color: #475569;
  line-height: var(--ui-line-body);
  text-align: left;
  margin: 8px 0 0;
}

.return-notes {
  margin-top: 12px !important;
  padding: 10px 14px;
  border-radius: 8px;
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  color: #334155 !important;
  font-size: var(--ui-font-small) !important;
  text-align: left;
  line-height: var(--ui-line-body);
}

.return-icon {
  background: #fef3c7;
  color: #b45309;
}

@keyframes fadeIn {
  from {
    opacity: 0;
  }

  to {
    opacity: 1;
  }
}

@keyframes slideUp {
  from {
    opacity: 0;
    transform: translateY(20px);
  }

  to {
    opacity: 1;
    transform: translateY(0);
  }
}
</style>