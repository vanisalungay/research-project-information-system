<template>
  <div class="modal-backdrop">
    <div class="modal-container">
      <!-- HEADER -->
      <header class="modal-header">
        <div class="header-left">
          <h2>Submit New Proposal</h2>
          <span class="header-badge">Step 1 of 4</span>
        </div>
        <div class="header-actions">
          <button class="close-btn" @click="close" aria-label="Close">✕</button>
        </div>
      </header>

      <!-- PROGRESS BAR (4 steps: this page is the new first step) -->
      <div class="progress-bar">
        <div class="progress-step active">
          <span class="step-number">1</span>
          <span class="step-label">Call for Proposal</span>
        </div>
        <div class="progress-line"></div>
        <!-- The remaining steps are only reachable through a selected call, so they
             are shown but not clickable here. -->
        <div class="progress-step">
          <span class="step-number">2</span>
          <span class="step-label">Proposal Details</span>
        </div>
        <div class="progress-line"></div>
        <div class="progress-step">
          <span class="step-number">3</span>
          <span class="step-label">Certification</span>
        </div>
        <div class="progress-line"></div>
        <div class="progress-step">
          <span class="step-number">4</span>
          <span class="step-label">Review &amp; Submit</span>
        </div>
      </div>

      <!-- BODY -->
      <div class="modal-body">
        <div class="call-head">
          <h3 class="call-title">{{ CALL_FOR_PROPOSAL_TITLE }}</h3>
          <p class="call-instruction">{{ CALL_FOR_PROPOSAL_INSTRUCTION }}</p>
        </div>

        <!-- LOADING -->
        <div v-if="loading" class="state-card">
          <span class="spinner" aria-hidden="true"></span>
          <p>Loading calls for proposals…</p>
        </div>

        <!-- LOAD FAILURE -->
        <div v-else-if="error" class="state-card state-error">
          <p>{{ error }}</p>
          <button class="btn-secondary" @click="loadCalls">Try again</button>
        </div>

        <!-- EMPTY STATE -->
        <div v-else-if="calls.length === 0" class="state-card">
          <p>{{ NO_AVAILABLE_CALLS_MESSAGE }}</p>
        </div>

        <!-- OPEN AND SCHEDULED CALLS -->
        <div v-else class="call-grid">
          <article
            v-for="call in calls"
            :key="call.id"
            class="call-card"
            :class="{ 'call-card--scheduled': isScheduled(call) }"
          >
            <div class="call-card-head">
              <span class="call-status" :class="statusTone(statusOf(call))">
                <span class="status-dot" aria-hidden="true"></span>{{ statusOf(call) }}
              </span>
            </div>

            <h4 class="call-card-title">{{ call.name }}</h4>

            <dl class="call-meta">
              <!-- A scheduled call shows when it opens, so the proponent knows when
                   to come back. -->
              <div v-if="isScheduled(call)" class="call-meta-row">
                <dt>{{ CALL_OPENING_LABEL }}</dt>
                <dd class="call-opening">{{ callOpeningLabel(call) }}</dd>
              </div>
              <div class="call-meta-row">
                <dt>{{ CALL_DEADLINE_LABEL }}</dt>
                <dd class="call-deadline">{{ callDeadlineLabel(call) }}</dd>
              </div>
              <div class="call-meta-row">
                <dt>{{ CALL_WINDOW_LABEL }}</dt>
                <dd>{{ callWindowLabel(call) }}</dd>
              </div>
            </dl>

            <!-- Only the information the call actually carries is shown. -->
            <p v-if="call.additionalAnnouncement" class="call-description">
              {{ call.additionalAnnouncement }}
            </p>

            <!-- Enabled while the submission window is open; disabled (and explained
                 below) while the call is still scheduled. -->
            <button
              class="btn-primary call-select"
              :disabled="!isOpen(call)"
              @click="selectCall(call)"
            >
              {{ CALL_SELECTION_BUTTON_LABEL }}
            </button>
            <p v-if="isScheduled(call)" class="call-notice">
              {{ applicationsOpenOnLabel(call) }}
            </p>
          </article>
        </div>

        <p v-if="selectionError" class="selection-error">{{ selectionError }}</p>
      </div>

      <!-- FOOTER -->
      <footer class="modal-footer">
        <button class="btn-secondary" @click="close">Cancel</button>
      </footer>
    </div>
  </div>
</template>

<script setup>
import { onBeforeUnmount, onMounted, ref } from 'vue'
import api from '@/utils/api'
import { announcementStatus } from '@/utils/announcementStatus'
import { statusTone } from '@/utils/statusTone.js'
import {
  AVAILABLE_CALLS_ENDPOINT,
  CALL_DEADLINE_LABEL,
  CALL_FOR_PROPOSAL_INSTRUCTION,
  CALL_FOR_PROPOSAL_TITLE,
  CALL_OPENING_LABEL,
  CALL_SELECTION_BUTTON_LABEL,
  CALL_WINDOW_LABEL,
  NO_AVAILABLE_CALLS_MESSAGE,
  applicationsOpenOnLabel,
  callDeadlineLabel,
  callOpeningLabel,
  callWindowLabel,
  isCallListable,
  isCallOpen,
  isCallScheduled,
  selectableCall,
  sortCallsForDisplay,
} from '@/utils/callForProposal'

/**
 * Step 1 of the Create Proposal workflow: the Calls for Proposal a proponent can see.
 *
 * The list comes from the existing Proposal Announcement data
 * (GET /api/proposal-announcements/available), which the backend already narrows to
 * the published calls a proponent may act on: the ones that are open for submissions
 * right now and the ones that open later (scheduled). Drafts, closed, cancelled and
 * past-deadline calls are never returned. Nothing is hardcoded: the cards show the
 * saved title, opening date, deadline and submission period, and the status comes
 * from the same rule the rest of RPIS uses (src/utils/announcementStatus.js).
 *
 * A scheduled call is displayed with a disabled "Apply to This Call" button and the
 * date its applications open; only an open call can be selected, and the backend
 * re-validates the selected call when the proposal is created or submitted.
 */
const emit = defineEmits(['select', 'close'])

const loading = ref(false)
const error = ref('')
const selectionError = ref('')
const calls = ref([])

/** Draft / Scheduled / Open / Closed, from the saved status plus the saved dates. */
const statusOf = (call) => announcementStatus(call)

const isOpen = (call) => isCallOpen(call)
const isScheduled = (call) => isCallScheduled(call)

/**
 * Loads the open and upcoming calls. A call that is no longer listable (for example
 * the deadline passed while the page was open) is dropped instead of being shown as
 * selectable, and the order is the page order: open calls first, then the upcoming
 * ones by opening date.
 */
async function loadCalls() {
  loading.value = true
  error.value = ''
  selectionError.value = ''
  try {
    const res = await api.get(AVAILABLE_CALLS_ENDPOINT)
    const loaded = Array.isArray(res.data) ? res.data : []
    calls.value = sortCallsForDisplay(loaded.filter((call) => isCallListable(call)))
  } catch (err) {
    console.error('Failed to load the calls for proposals:', err)
    error.value = 'Unable to load the calls for proposals. Please try again.'
    calls.value = []
  } finally {
    loading.value = false
  }
}

/**
 * Hands the selected call to the workflow. The call is re-checked first, so a call
 * that is not open (still scheduled, closed in the meantime) can never be carried
 * into the proposal form.
 */
function selectCall(call) {
  const selected = selectableCall(call)
  if (!selected) {
    selectionError.value = isScheduled(call)
      ? `${applicationsOpenOnLabel(call)}`
      : 'This call for proposal is no longer open for submissions. Please select an open call.'
    loadCalls()
    return
  }
  selectionError.value = ''
  emit('select', selected)
}

function close() {
  emit('close')
}

// Escape closes the step, like the other dialogs in the application.
function onKeydown(event) {
  if (event.key === 'Escape') close()
}

onMounted(() => {
  window.addEventListener('keydown', onKeydown)
  loadCalls()
})

onBeforeUnmount(() => {
  window.removeEventListener('keydown', onKeydown)
})
</script>

<style scoped>
/* ============================================================
   Step 1 - Call for Proposal
   The modal chrome (backdrop, container, header, progress bar, footer) mirrors the
   existing Create Proposal steps so the workflow looks like one form.
   ============================================================ */
.modal-backdrop {
  position: fixed;
  inset: 0;
  background: rgba(15, 23, 42, 0.7);
  backdrop-filter: blur(4px);
  display: flex;
  justify-content: center;
  align-items: center;
  z-index: 1000;
  padding: 20px;
}

.modal-container {
  background: #f8fafc;
  width: 100%;
  max-width: 1100px;
  max-height: 92vh;
  border-radius: 16px;
  display: flex;
  flex-direction: column;
  box-shadow: 0 25px 50px -12px rgba(0, 0, 0, 0.25);
  overflow: hidden;
}

.modal-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 20px 28px;
  background: #fff;
  border-bottom: 1px solid #e2e8f0;
  flex-shrink: 0;
}

.header-left {
  display: flex;
  align-items: center;
  gap: 12px;
}

.header-left h2 {
  font-size: var(--ui-font-page-title);
  font-weight: var(--ui-weight-bold);
  color: #0f172a;
  margin: 0;
}

.header-badge {
  background: #eef2ff;
  color: #4f46e5;
  font-size: var(--ui-font-caption);
  font-weight: var(--ui-weight-semibold);
  padding: 4px 10px;
  border-radius: 20px;
}

.close-btn {
  width: 36px;
  height: 36px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: none;
  border: none;
  font-size: var(--ui-icon-xl);
  color: #94a3b8;
  cursor: pointer;
  border-radius: 8px;
  transition: all 0.15s;
}

.close-btn:hover {
  background: #f1f5f9;
  color: #475569;
}

/* ===== PROGRESS BAR ===== */
.progress-bar {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 20px 28px;
  background: #fff;
  border-bottom: 1px solid #e2e8f0;
  flex-shrink: 0;
  flex-wrap: wrap;
  gap: 8px 0;
}

.progress-step {
  display: flex;
  align-items: center;
  gap: 8px;
}

.step-number {
  width: 28px;
  height: 28px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: var(--ui-font-small);
  font-weight: var(--ui-weight-semibold);
  background: #e2e8f0;
  color: #94a3b8;
  transition: all 0.2s;
}

.progress-step.active .step-number {
  background: #4f46e5;
  color: #fff;
}

.step-label {
  font-size: var(--ui-font-label);
  font-weight: var(--ui-weight-semibold);
  color: #94a3b8;
}

.progress-step.active .step-label {
  color: #1e293b;
  font-weight: var(--ui-weight-semibold);
}

.progress-line {
  width: 40px;
  height: 2px;
  background: #e2e8f0;
  margin: 0 12px;
}

/* ===== BODY ===== */
.modal-body {
  padding: 24px 28px;
  overflow-y: auto;
  flex: 1;
}

.call-head {
  margin-bottom: 20px;
}

.call-title {
  font-size: var(--ui-font-section-title);
  font-weight: var(--ui-weight-semibold);
  color: #0f172a;
  margin: 0 0 6px 0;
}

.call-instruction {
  margin: 0;
  font-size: var(--ui-font-small);
  line-height: var(--ui-line-body);
  color: #475569;
}

/* ===== OPEN CALL CARDS ===== */
.call-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(320px, 1fr));
  gap: 16px;
}

.call-card {
  display: flex;
  flex-direction: column;
  gap: 10px;
  background: #fff;
  border: 1px solid #e2e8f0;
  border-radius: 12px;
  padding: 18px 20px;
  transition:
    box-shadow 0.15s,
    border-color 0.15s;
}

.call-card:hover {
  border-color: #c7d2fe;
  box-shadow: 0 4px 12px rgba(79, 70, 229, 0.08);
}

.call-card-head {
  display: flex;
  align-items: center;
  justify-content: flex-end;
}

.call-status {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 3px 10px;
  border-radius: 20px;
  font-size: var(--ui-font-caption);
  font-weight: var(--ui-weight-semibold);
}

/* The `.is-*` tone colours come from the shared status system (assets/status.css). */
.status-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: currentColor;
  box-sizing: border-box;
}

.call-card-title {
  margin: 0;
  font-size: var(--ui-font-card-title);
  font-weight: var(--ui-weight-semibold);
  color: #0f172a;
  line-height: var(--ui-line-snug);
  overflow-wrap: anywhere;
}

.call-meta {
  margin: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.call-meta-row {
  display: flex;
  align-items: baseline;
  gap: 8px;
  flex-wrap: wrap;
}

.call-meta-row dt {
  font-size: var(--ui-font-caption);
  font-weight: var(--ui-weight-semibold);
  color: var(--ui-text-muted);
  text-transform: uppercase;
  letter-spacing: var(--ui-tracking-caps);
}

.call-meta-row dd {
  margin: 0;
  font-size: var(--ui-font-caption);
  color: #1e293b;
}

.call-deadline {
  font-weight: var(--ui-weight-semibold);
}

.call-description {
  margin: 0;
  font-size: var(--ui-font-small);
  line-height: var(--ui-line-body);
  color: #475569;
  /* The saved announcement text can be long: keep the cards the same height. */
  display: -webkit-box;
  -webkit-line-clamp: 4;
  line-clamp: 4;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.call-select {
  margin-top: auto;
  justify-content: center;
  width: 100%;
  font-size: var(--ui-font-small);
  padding: 10px 16px;
}

/* An upcoming call cannot be applied to yet: the button is visibly unavailable and
   the line under it says when applications open. */
.call-select:disabled {
  background: #e2e8f0;
  color: #94a3b8;
  cursor: not-allowed;
}

.call-select:disabled:hover {
  background: #e2e8f0;
}

.call-notice {
  margin: 8px 0 0 0;
  font-size: var(--ui-font-caption);
  line-height: var(--ui-line-body);
  color: #b45309;
}

.call-opening {
  font-weight: var(--ui-weight-semibold);
}

/* An upcoming card keeps the same shape, with a quieter border. */
.call-card--scheduled {
  border-color: #fed7aa;
}

.selection-error {
  margin: 16px 0 0 0;
  padding: 10px 14px;
  border-radius: 8px;
  background: #fef2f2;
  border: 1px solid #fecaca;
  color: #b91c1c;
  font-size: var(--ui-font-caption);
  font-weight: var(--ui-weight-medium);
}

/* ===== LOADING / ERROR / EMPTY STATES ===== */
.state-card {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  padding: 40px 24px;
  background: #fff;
  border: 1px solid #e2e8f0;
  border-radius: 12px;
  text-align: center;
  font-size: var(--ui-font-body);
  line-height: var(--ui-line-body);
  color: var(--ui-text-muted);
}

.state-card p {
  margin: 0;
  max-width: 520px;
}

.state-error {
  color: #b91c1c;
}

.spinner {
  width: 22px;
  height: 22px;
  border: 3px solid #e2e8f0;
  border-top-color: #4f46e5;
  border-radius: 50%;
  animation: callStepSpin 0.8s linear infinite;
}

@keyframes callStepSpin {
  to {
    transform: rotate(360deg);
  }
}

/* ===== FOOTER ===== */
.modal-footer {
  display: flex;
  justify-content: flex-end;
  align-items: center;
  padding: 16px 28px;
  background: #fff;
  border-top: 1px solid #e2e8f0;
  flex-shrink: 0;
}

/* Layout only; the action colours are global (assets/actions.css). */
.btn-secondary {
  padding: 10px 20px;
  border-radius: 8px;
  font-size: var(--ui-control-font-md);
  font-weight: var(--ui-weight-semibold);
  cursor: pointer;
  transition: all 0.15s;
}

.btn-primary {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 10px 24px;
  border-radius: 8px;
  font-size: var(--ui-control-font-md);
  font-weight: var(--ui-weight-semibold);
  cursor: pointer;
  transition: all 0.15s;
}

/* ===== SMALL SCREENS =====
   The step indicator wraps, the cards become a single column and the actions keep
   the modal width (no horizontal overflow). */
@media (max-width: 760px) {
  .modal-backdrop {
    padding: 12px;
  }

  .modal-header,
  .progress-bar,
  .modal-footer {
    padding-left: 16px;
    padding-right: 16px;
  }

  .modal-body {
    padding: 18px 16px;
  }

  .step-label {
    font-size: var(--ui-font-label);
  }

  .progress-line {
    width: 16px;
    margin: 0 6px;
  }

  .call-grid {
    grid-template-columns: 1fr;
  }
}

/* ===========================================================================
   Dark theme
   ---------------------------------------------------------------------------
   base.css repaints broad surfaces with !important, but an <article> (the call
   card) is not in that list: it keeps its white sheet while the forced light
   body text turns nearly invisible. The card surfaces are restated here from
   the shared tokens, and the few colours base.css never reaches (definition
   values, deadline notices, disabled actions) are set explicitly. Geometry and
   the status badge tones (assets/status.css) are untouched.
   =========================================================================== */
@media (prefers-color-scheme: dark) {
  .call-title,
  .call-card-title {
    color: var(--ui-text-heading) !important;
  }

  .call-instruction {
    color: var(--ui-text-soft) !important;
  }

  .call-card {
    background-color: var(--ui-surface-card) !important;
    border-color: var(--ui-border-color) !important;
  }

  .call-card:hover {
    border-color: var(--color-primary) !important;
    box-shadow: 0 4px 12px rgba(2, 6, 23, 0.5);
  }

  .call-meta-row dd,
  .call-opening,
  .call-deadline {
    color: var(--ui-text-body) !important;
  }

  .call-description {
    color: var(--ui-text-soft) !important;
  }

  .call-notice {
    color: var(--status-amber-text) !important;
  }

  .call-card--scheduled {
    border-color: var(--status-orange-border) !important;
  }

  .call-select:disabled,
  .call-select:disabled:hover {
    background-color: var(--ui-surface-sunken) !important;
    color: var(--ui-text-muted) !important;
  }

  .state-card {
    background-color: var(--ui-surface-card) !important;
    border-color: var(--ui-border-color) !important;
    color: var(--ui-text-muted) !important;
  }

  .state-error,
  .state-error p {
    color: var(--status-rejected-text) !important;
  }

  .spinner {
    border-color: var(--ui-border-color) !important;
    border-top-color: var(--color-primary) !important;
  }

  .modal-body::-webkit-scrollbar-thumb {
    background-color: var(--ui-border-strong) !important;
  }
}
</style>
