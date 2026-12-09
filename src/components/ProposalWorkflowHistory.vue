<template>
  <section v-if="proposal?.id" class="workflow-history">
    <!-- Where the proposal is, and which office holds it now. -->
    <div class="wh-card">
      <header class="wh-head">
        <h2 class="wh-title">Workflow Progress</h2>
        <span class="wh-progress">{{ timeline.progress }}% Complete</span>
      </header>

      <div class="wh-timeline-scroll">
        <div class="wh-timeline" :style="{ '--stage-count': timeline.stages.length }">
          <div class="wh-track" aria-hidden="true">
            <div class="wh-track-fill" :style="{ width: timeline.progress + '%' }"></div>
          </div>

          <div
            v-for="(stage, index) in timeline.stages"
            :key="stage.key"
            :class="['wh-step', stage.state]"
          >
            <span class="wh-dot">
              <span
                v-if="stage.state === 'completed' || stage.state === 'approved'"
                class="wh-check"
                >✓</span
              >
              <span
                v-else-if="stage.state === 'returned' || stage.state === 'rejected'"
                class="wh-alert"
                >!</span
              >
              <span v-else-if="stage.state === 'current'" class="wh-current">●</span>
              <span v-else class="wh-number">{{ index + 1 }}</span>
            </span>
            <span class="wh-label">{{ stage.label }}</span>
          </div>
        </div>
      </div>

      <p v-if="timeline.blocked" class="wh-note danger">{{ blockedNote }}</p>
      <p v-else-if="timeline.lastReturn" class="wh-note">{{ lastReturnNote }}</p>
      <p v-else-if="currentOffice" class="wh-note">Currently with {{ currentOffice }}.</p>
    </div>

    <!-- The decisions themselves: which office, what action, when, and its remarks. -->
    <div class="wh-card">
      <header class="wh-head">
        <h2 class="wh-title">Office Decisions &amp; Remarks</h2>
        <span class="wh-progress">{{ decisions.length }} recorded</span>
      </header>

      <p v-if="loading" class="wh-empty">Loading workflow history…</p>
      <p v-else-if="!decisions.length" class="wh-empty">
        No office decision has been recorded for this proposal yet.
      </p>
      <ol v-else class="wh-decisions">
        <li
          v-for="decision in decisions"
          :key="decision.key"
          :class="['wh-decision', decision.tone]"
        >
          <div class="wh-decision-head">
            <span class="wh-office">{{ decision.office }}</span>
            <span class="wh-action">{{ decision.action }}</span>
            <time v-if="decision.at" class="wh-time" :datetime="decision.at">
              {{ formatAt(decision.at) }}
            </time>
          </div>
          <p v-if="decision.actor" class="wh-actor">by {{ decision.actor }}</p>
          <p v-if="decision.remarks" class="wh-remarks">
            <span class="wh-remarks-label">Remarks / required revisions:</span>
            {{ decision.remarks }}
          </p>
        </li>
      </ol>
    </div>
  </section>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import api from '@/utils/api'
import { buildMonitoringTimeline } from '@/utils/proposalMonitoringTimeline'
import { buildProposalDecisions } from '@/utils/proposalDecisions'

const props = defineProps({
  proposal: {
    type: Object,
    required: true,
  },
})

/** The office that holds each rendered stage, for the "Currently with" line. */
const STAGE_OFFICE = Object.freeze({
  DRAFT: 'the Proponent',
  ORPS_REVIEW: 'ORPS',
  OVCRIGE_REVIEW: 'OVCRIGE',
  REC_REVIEW: 'REC',
  OVCRIGE_FINAL: 'OVCRIGE',
  OVCAF_APPROVAL: 'OVCAF',
  OC_APPROVAL: 'OC',
  IMPLEMENTATION: 'the Proponent',
  MONITORING: 'ORPS',
  COMPLETED: null,
})

const history = ref([])
const endorsement = ref(null)
const loading = ref(false)

// Same builder and sources as the Monitoring page, so both screens agree on the
// stage, the responsible office and the current block.
const timeline = computed(() =>
  buildMonitoringTimeline(props.proposal || {}, history.value, {
    endorsement: endorsement.value,
  }),
)

const decisions = computed(() =>
  buildProposalDecisions(history.value, { endorsement: endorsement.value }),
)

const currentOffice = computed(() => {
  const stage = timeline.value.stages.find((entry) => entry.state === 'current')
  return stage ? STAGE_OFFICE[stage.key] || null : null
})

const blockedNote = computed(() => {
  const blocked = timeline.value.blocked
  if (!blocked) return ''
  return blocked.kind === 'rejected'
    ? `Rejected by ${blocked.office} at the ${blocked.stageLabel} stage.`
    : `Returned by ${blocked.office} at the ${blocked.stageLabel} stage.`
})

const lastReturnNote = computed(() => {
  const lastReturn = timeline.value.lastReturn
  if (!lastReturn) return ''
  return lastReturn.kind === 'rejected'
    ? `Previously rejected by ${lastReturn.office} at the ${lastReturn.stageLabel} stage; the proposal has since moved forward.`
    : `Previously returned by ${lastReturn.office} at the ${lastReturn.stageLabel} stage; the proposal was resubmitted and is back in progress.`
})

const formatAt = (value) => {
  if (!value) return ''
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return String(value)
  return date.toLocaleString('en-US', {
    month: 'short',
    day: 'numeric',
    year: 'numeric',
    hour: 'numeric',
    minute: '2-digit',
  })
}

// Both records are already written by the backend offices; this only reads them. A
// failed request leaves the list empty rather than inventing entries.
const fetchHistory = async () => {
  const proposalId = props.proposal?.id
  if (!proposalId) {
    history.value = []
    endorsement.value = null
    loading.value = false
    return
  }

  loading.value = true
  const endorsementRequestId = props.proposal?.endorsementRequestId
  const [historyResult, endorsementResult] = await Promise.allSettled([
    api.get(`/api/proposals/${proposalId}/status-history`),
    endorsementRequestId
      ? api.get(`/api/endorsements/${endorsementRequestId}`)
      : Promise.resolve(null),
  ])

  if (props.proposal?.id !== proposalId) return
  if (historyResult.status === 'fulfilled') {
    history.value = Array.isArray(historyResult.value?.data) ? historyResult.value.data : []
  } else {
    console.error(historyResult.reason)
    history.value = []
  }
  endorsement.value =
    endorsementResult.status === 'fulfilled' ? (endorsementResult.value?.data ?? null) : null
  loading.value = false
}

watch(() => props.proposal?.id, fetchHistory, { immediate: true })
</script>

<style scoped>
.workflow-history {
  display: grid;
  gap: 16px;
  margin: 24px 0;
}

.wh-card {
  background: var(--ui-surface-card, #ffffff);
  border: 1px solid var(--ui-border-color, #e2e8f0);
  border-radius: var(--ui-radius-card, 12px);
  padding: 16px;
}

.wh-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 14px;
}

.wh-title {
  margin: 0;
  font-size: var(--ui-font-section-title, 18px);
  font-weight: 700;
  color: var(--ui-text-heading, #0f172a);
}

.wh-progress {
  font-size: var(--ui-font-small, 13px);
  font-weight: 600;
  color: #4f46e5;
}

.wh-timeline-scroll {
  overflow-x: auto;
  padding-bottom: 4px;
}

.wh-timeline {
  position: relative;
  display: grid;
  grid-template-columns: repeat(var(--stage-count, 10), minmax(72px, 1fr));
  gap: 0;
}

.wh-track {
  position: absolute;
  top: 13px;
  left: calc(50% / var(--stage-count, 10));
  right: calc(50% / var(--stage-count, 10));
  height: 2px;
  background: var(--ui-border-color, #e2e8f0);
}

.wh-track-fill {
  height: 100%;
  background: #22c55e;
  transition: width 0.25s ease;
}

.wh-step {
  position: relative;
  z-index: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  min-width: 0;
  text-align: center;
}

.wh-dot {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border-radius: 50%;
  background: var(--ui-surface-card, #ffffff);
  border: 2px solid var(--ui-border-strong, #cbd5e1);
  color: var(--ui-text-muted, #5b6678);
  font-size: var(--ui-font-caption, 12px);
  font-weight: 700;
}

.wh-step.completed .wh-dot,
.wh-step.approved .wh-dot {
  background: #15803d;
  border-color: #15803d;
  color: #ffffff;
}

.wh-step.current .wh-dot {
  background: #4f46e5;
  border-color: #4f46e5;
  color: #ffffff;
  box-shadow: 0 0 0 4px rgba(79, 70, 229, 0.18);
}

.wh-step.returned .wh-dot {
  background: #ffffff;
  border-color: #d97706;
  color: #d97706;
  box-shadow: 0 0 0 4px rgba(217, 119, 6, 0.16);
}

.wh-step.rejected .wh-dot {
  background: #ffffff;
  border-color: #b91c1c;
  color: #b91c1c;
  box-shadow: 0 0 0 4px rgba(185, 28, 28, 0.16);
}

.wh-step.pending .wh-dot {
  background: var(--ui-surface-sunken, #f8fafc);
  border-color: var(--ui-border-color, #e2e8f0);
}

.wh-check,
.wh-alert {
  font-size: var(--ui-icon-sm, 14px);
  line-height: 1;
}

.wh-current {
  font-size: 10px;
  line-height: 1;
}

.wh-label {
  margin-top: 6px;
  width: 100%;
  font-size: var(--ui-font-caption, 12px);
  line-height: var(--ui-line-snug, 1.4);
  color: var(--ui-text-muted, #5b6678);
  overflow-wrap: anywhere;
  hyphens: auto;
}

.wh-step.current .wh-label {
  color: #4f46e5;
  font-weight: 600;
}

.wh-step.approved .wh-label,
.wh-step.completed .wh-label {
  color: var(--ui-text-body, #1f2937);
  font-weight: 600;
}

.wh-step.returned .wh-label {
  color: #b45309;
  font-weight: 600;
}

.wh-step.rejected .wh-label {
  color: #b91c1c;
  font-weight: 600;
}

.wh-note {
  margin: 14px 0 0;
  font-size: var(--ui-font-small, 13px);
  line-height: var(--ui-line-snug, 1.4);
  color: var(--ui-text-muted, #5b6678);
}

.wh-note.danger {
  color: #b91c1c;
  font-weight: 600;
}

.wh-empty {
  margin: 0;
  font-size: var(--ui-font-small, 13px);
  color: var(--ui-text-muted, #5b6678);
}

.wh-decisions {
  list-style: none;
  display: grid;
  gap: 10px;
  margin: 0;
  padding: 0;
}

.wh-decision {
  border: 1px solid var(--ui-border-color, #e2e8f0);
  border-left: 3px solid var(--ui-border-strong, #cbd5e1);
  border-radius: 8px;
  padding: 10px 12px;
  background: var(--ui-surface-sunken, #f8fafc);
}

.wh-decision.ok {
  border-left-color: #15803d;
}

.wh-decision.warn {
  border-left-color: #d97706;
}

.wh-decision.danger {
  border-left-color: #b91c1c;
}

.wh-decision.info {
  border-left-color: #4f46e5;
}

.wh-decision-head {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 8px;
}

.wh-office {
  font-size: var(--ui-font-label, 13px);
  font-weight: 700;
  color: var(--ui-text-heading, #0f172a);
}

.wh-action {
  font-size: var(--ui-font-label, 13px);
  font-weight: 600;
  color: var(--ui-text-body, #1f2937);
}

.wh-time {
  margin-left: auto;
  font-size: var(--ui-font-caption, 12px);
  color: var(--ui-text-muted, #5b6678);
  font-variant-numeric: tabular-nums;
}

.wh-actor {
  margin: 4px 0 0;
  font-size: var(--ui-font-caption, 12px);
  color: var(--ui-text-muted, #5b6678);
}

.wh-remarks {
  margin: 8px 0 0;
  font-size: var(--ui-font-small, 13px);
  line-height: var(--ui-line-body, 1.5);
  color: var(--ui-text-body, #1f2937);
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.wh-remarks-label {
  font-weight: 600;
  color: var(--ui-text-soft, #475569);
}

@media (max-width: 600px) {
  .wh-card {
    padding: 12px;
  }

  .wh-time {
    margin-left: 0;
  }
}
</style>
