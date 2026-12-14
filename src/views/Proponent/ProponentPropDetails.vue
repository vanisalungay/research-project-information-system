<template>
  <div class="proposal-page">
    <div class="top-grid">
      <div class="card">
        <h2 class="title"> {{ proposal.project_title }}</h2>
        <p class="subtitle"> Proposal ID: {{ proposal.proposal_id || '—' }} </p>

        <div class="info-grid">
          <div>
            <span class="label">Category</span>
            <span class="value">{{ proposal.program_title }}</span>
          </div>
          <div>
            <span class="label">Total Budget</span>
            <span class="value">₱{{ Number(proposal.total_budget).toLocaleString() }}</span>
          </div>
          <div>
            <span class="label">Duration</span>
            <span class="value">{{ proposal.duration }}</span>
          </div>
        </div>

        <div class="actions">
          <button class="btn btn-edit" @click="editProposal">Edit Proposal</button>

          <button class="btn btn-view" @click="viewDetails">VIEW DETAILED PROPOSAL</button>

          <button class="btn btn-download" @click="downloadPdf">DOWNLOAD</button>
        </div>
      </div>

      
    </div>

    <div class="mid-grid">
      <div class="card">
        <h3 class="section-title">Workflow Timeline</h3>

        <div class="workflow">
          <template
            v-for="(item, index) in proposal.workflow"
            :key="item.id"
          >
            <div class="wf-item" :class="item.status">
              <div class="wf-header">
                <span>{{ item.stage }}</span>
                <span class="wf-date">{{ item.created_at }}</span>
              </div>

              <p class="wf-meta">{{ item.action_by }}</p>

              <p>{{ item.remarks }}</p>

              <span
                v-if="item.status === 'current'"
                class="status-pill is-pending"
              >
                Current Stage
              </span>
            </div>

            <div
              v-if="index !== proposal.workflow.length - 1"
              class="wf-arrow"
            >
              ↓
            </div>
          </template>
        </div>
      </div>

      <div class="card">
        <h3 class="section-title">Attachments</h3>

        <ul class="files">
          <li
            v-for="file in proposal.attachments"
            :key="file.id"
          >
            {{ file.file_name }}
          </li>
        </ul>
      </div>
    </div>

    <div v-if="error" class="error-state">
      <p>{{ error }}</p>
      <BackButton :navigate="false" @click="goBack" />
    </div>

    <div v-if="!error" class="card">
      <h3 class="section-title">Activity Log</h3>

      <div
        v-for="log in proposal.activity_logs"
        :key="log.id"
        class="log-item"
        :class="log.type"
      >
        <div class="log-header">
          <strong>{{ log.title }}</strong>
          <span>{{ log.created_at }}</span>
        </div>

        <p>{{ log.description }}</p>
      </div>
    </div>

    <SubmissionHistory v-if="proposal.id" :proposal-id="proposal.id" />

    <ConfirmDialog
      v-if="dialogState.show"
      v-bind="dialogState"
      @confirm="dialogState.onConfirm"
      @cancel="dialogState.onCancel"
      @close="dialogState.show = false"
    />
  </div>
</template>

<script setup>
import { ref, onMounted, watch } from 'vue'
import { useRouter } from 'vue-router'
import { useRoute } from 'vue-router'
import api from '@/utils/api'
import BackButton from '@/components/BackButton.vue'
import ConfirmDialog from '@/components/ConfirmDialog.vue'
import SubmissionHistory from '@/components/SubmissionHistory.vue'
import { useDialog } from '@/composables/useDialog'

const { dialogState, showAlert, showConfirm } = useDialog()

const router = useRouter()
const route = useRoute()

const loading = ref(false)
const error = ref('')

const proposal = ref({
  id: null,
  proposal_id: '',

  program_title: '',
  project_title: '',
  project_leader: '',
  project_leader_sex: '',

  duration: '',
  start_date: '',
  end_date: '',

  department: '',
  address: '',

  other_projects_number: '',

  cooperating_agencies: '',

  sites: [],

  research_type: '',

  priority_agendas: {
    dagat: {
      selected: false,
      value: ''
    },
    punla: {
      selected: false,
      value: ''
    },
    kalikasan: {
      selected: false,
      value: ''
    },
    negosyo: {
      selected: false,
      value: ''
    },
    tanglaw: {
      selected: false,
      value: ''
    }
  },

  innovation_goals: '',
  sector_relevance: '',
  sustainable_development_goals: '',
  executive_summary: '',

  rationale: '',
  theoretical_framework: '',
  general_objective: '',
  specific_objectives: '',

  methodology: '',

  expected_outputs: '',
  potential_outcomes: '',

  economic_impact: '',
  social_ethical_impact: '',

  target_beneficiaries: '',
  sustainability_plan: '',

  limitations: '',
  risks_assumptions: '',

  literature_cited: '',

  logical_framework: [],

  personnel_requirements: [],

  other_projects: [],

  review_of_literature_file: null,
  technology_roadmap_file: null,
  gad_score_file: null,
  line_item_budget_file: null,

  supporting_documents: [],

  total_budget: 0,
  status: '',
  current_stage: '',
  pdf_url: '',

  workflow: [],

  attachments: [],

  activity_logs: [],
})

async function fetchProposal() {
  loading.value = true
  error.value = ''

  try {
    const proposalId = route.params.id || route.query.id
    if (!proposalId) {
      error.value = 'No proposal ID provided.'
      return
    }

    const res = await api.get(`/api/proposals/${proposalId}`)
    const data = res.data

    proposal.value = {
      id: data.id,
      proposal_id: data.documentId || '',
      program_title: data.programTitle || '',
      project_title: data.projectTitle || '',
      project_leader: data.projectLeader || '',
      duration: data.duration || '',
      total_budget: 0,
      status: data.status || '',
      workflow: [],
      attachments: [],
      activity_logs: []
    }
  } catch (err) {
    console.error(err)
    error.value = 'Failed to load proposal details.'
  } finally {
    loading.value = false
  }
}

function editProposal() {
  router.push(`/submit-revision/${proposal.value.id}`)
}

async function viewDetails() {
  const proposalId = proposal.value.id || route.params.id || route.query.id
  if (proposalId) {
    router.push({ path: '/detailed-proposal', query: { id: proposalId } })
  } else {
    await showAlert('No proposal ID available', { type: 'warning', title: 'Missing ID' })
  }
}

function goBack() {
  // Previous page when there is one; the proposal list when the URL was opened directly.
  if (typeof window !== 'undefined' && window.history.state?.back) {
    window.history.back()
    return
  }
  router.push('/proposals')
}

function downloadPdf() {
  if (!proposal.value.pdf_url) return

  window.open(proposal.value.pdf_url, '_blank')
}

onMounted(() => {
  fetchProposal()
})

// Vue Router reuses this component when only the id changes, so the route id is watched:
// opening another proposal, or Back/Forward between two, reloads the right record.
watch(() => route.params.id ?? route.query.id ?? null, () => fetchProposal())

</script>

<style scoped>
.proposal-page {
  padding: 24px;
  background: #f2f2f2;
}

.top-grid {
  display: grid;
  grid-template-columns: 1fr;
  gap: 20px;
}

.mid-grid {
  display: grid;
  grid-template-columns: 2fr 1fr;
  gap: 20px;
  margin-top: 20px;
}

.card {
  background: #fff;
  border-radius: 8px;
  padding: 20px;
  box-shadow: 0 4px 10px rgba(0, 0, 0, 0.05);
}

.title {
  font-size: var(--ui-font-page-title);
  font-weight: var(--ui-weight-bold);
  line-height: var(--ui-line-tight);
}

.subtitle {
  color: #888;
  margin-bottom: 16px;
}

.label {
  font-size: var(--ui-font-label);
  color: #888;
}

.value {
  display: block;
  font-weight: var(--ui-weight-semibold);
}

.section-title {
  font-size: var(--ui-font-section-title);
  font-weight: var(--ui-weight-semibold);
  margin-bottom: 16px;
}

.info-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 16px;
  margin-bottom: 20px;
}

.actions {
  display: flex;
  gap: 10px;
}

/* Layout only; the action colours are global (assets/actions.css). */
.btn {
  padding: 8px 14px;
  border-radius: 6px;
  font-size: var(--ui-control-font-md);
  font-weight: var(--ui-weight-semibold);
  cursor: pointer;
  transition: all 0.2s ease;
}

.workflow {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.wf-item {
  padding: 14px;
  border-radius: 8px;
  font-size: var(--ui-font-small);
}

.wf-header {
  display: flex;
  justify-content: space-between;
  font-weight: var(--ui-weight-semibold);
}

.wf-date {
  font-size: var(--ui-font-caption);
  color: #666;
}

.wf-meta {
  font-size: var(--ui-font-caption);
  color: #666;
}

.wf-arrow {
  text-align: center;
  color: #bbb;
  font-size: var(--ui-font-section-title);
}

/* Workflow stage colours follow the shared status tones (assets/status.css). */
.success {
  background: var(--status-approved-bg);
  border: 1px solid var(--status-approved-border);
}

.current {
  background: var(--status-pending-bg);
  border: 1px solid var(--status-pending-border);
}

.pending {
  background: var(--status-neutral-bg);
  border: 1px solid var(--status-neutral-border);
}

.status-pill {
  margin-top: 8px;
  display: inline-block;
  padding: 4px 10px;
  font-size: var(--ui-font-caption);
  border-radius: 12px;
  font-weight: var(--ui-weight-semibold);
}

.files {
  list-style: none;
  padding: 0;
  margin: 0;
}

.files li {
  padding: 8px 0;
  font-size: var(--ui-font-body);
}

.error-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 80px 20px;
  gap: 16px;
}

.error-state p {
  color: #dc2626;
  font-size: var(--ui-font-small);
}

/* Layout only; the action colours are global (assets/actions.css). */
.btn-primary {
  padding: 10px 20px;
  border-radius: 8px;
  font-size: var(--ui-control-font-md);
  font-weight: var(--ui-weight-semibold);
  cursor: pointer;
}

.activity-log {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.log-item {
  border-radius: 8px;
  padding: 12px;
  font-size: var(--ui-font-small);
}

.log-header {
  display: flex;
  justify-content: space-between;
  margin-bottom: 6px;
}

.log-header span {
  font-size: var(--ui-font-caption);
  color: #555;
}

.log-item {
  background: #e8f5e9;
  border: 1px solid #a5d6a7;
}
</style>
