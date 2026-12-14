<template>
  <!-- Request Endorsement section of My Endorsements; the page owns the heading, tabs,
       and confirmation, while this component owns the form and validation. -->
  <div>
    <div v-if="loading" class="end-card is-empty">
      <p>Loading the open Calls for Proposal…</p>
    </div>

    <div v-else-if="loadError" class="end-card is-error">
      <p>{{ loadError }}</p>
      <div class="end-actions">
        <button class="end-btn" @click="loadCalls">Retry</button>
      </div>
    </div>

    <template v-else>
      <div v-if="calls.length === 0" class="end-card is-empty">
        <p>
          There are currently no open Calls for Proposal. An endorsement request can only
          be raised for a call that is open for submissions.
        </p>
        <div class="end-actions">
          <BackButton label="Back to My Projects" to="/proposals" />
        </div>
      </div>

      <form v-else class="end-card" @submit.prevent="submit">
        <div v-if="errorMessage" class="end-banner is-error">
          <span>{{ errorMessage }}</span>
        </div>

        <!-- Independent fields, laid out like Create Proposal: optional Program Title
             (reuse existing or create new) on the left, required Project Title on the
             right; neither fills the other. -->
        <div class="end-row">
          <div class="end-field end-field--program-title">
            <label>Program Title</label>
            <ProgramTitleSelect
              v-model="form.programTitleChoice"
              :titles="existingProgramTitles"
              :loading="programTitlesLoading"
              @change="onProgramTitleChoiceChange"
              @create="startProgramTitleCreation"
            />
            <div v-if="form.programTitleChoice === CREATE_NEW_PROGRAM_TITLE"
              class="end-program-title-new-row">
              <input
                ref="newProgramTitleInput"
                v-model="form.programTitle"
                class="end-input end-program-title-new-input"
                type="text"
                :maxlength="MAX_PROGRAM_TITLE_LENGTH"
                placeholder="e.g. Community Development Program"
                :disabled="submitting"
              />
              <button type="button" class="end-program-title-new-cancel" :disabled="submitting"
                @click="cancelProgramTitleCreation">
                Cancel
              </button>
            </div>
            <span v-if="showValidation && errors.programTitle" class="end-field-error">
              {{ errors.programTitle }}
            </span>
            <span v-else-if="programTitlesError" class="end-field-hint is-error">
              {{ programTitlesError }}
            </span>
            <span v-else-if="programTitlesEmpty" class="end-field-hint">
              No previously submitted program titles yet — choose "Create New Program Title" to add
              one.
            </span>
          </div>

          <div class="end-field">
            <label for="projectTitle">Project Title <span class="end-req">*</span></label>
            <input
              id="projectTitle"
              v-model="form.projectTitle"
              class="end-input"
              type="text"
              :maxlength="MAX_PROJECT_TITLE_LENGTH"
              placeholder="e.g. Seaweed-Based Biostimulant for Mangrove Rehabilitation"
              :disabled="submitting"
            />
            <span v-if="showValidation && errors.projectTitle" class="end-field-error">
              {{ errors.projectTitle }}
            </span>
          </div>
        </div>

        <div class="end-field">
          <label for="proposalAnnouncementId">Call for Proposal <span class="end-req">*</span></label>
          <select
            id="proposalAnnouncementId"
            v-model="form.proposalAnnouncementId"
            class="end-select"
            :disabled="submitting"
          >
            <option value="">Select the call being applied to</option>
            <option v-for="call in calls" :key="call.id" :value="call.id">
              {{ call.name }} (deadline {{ call.endDate }})
            </option>
          </select>
          <span v-if="showValidation && errors.proposalAnnouncementId" class="end-field-error">
            {{ errors.proposalAnnouncementId }}
          </span>
        </div>

        <div v-if="selectedCall" class="end-note" :class="{ 'is-warning': !templateAvailable }">
          <strong>Funding program:</strong> {{ selectedProgramLabel }}
          <span v-if="!templateAvailable">
            — no official endorsement letter is configured for this program yet, so it
            cannot be endorsed at this time.
          </span>
        </div>

        <div class="end-field">
          <label for="college">Implementing College / Department <span class="end-req">*</span></label>
          <select id="college" v-model="form.college" class="end-select" :disabled="submitting">
            <option value="">Select College / Department</option>
            <option v-for="college in colleges" :key="college" :value="college">
              {{ college }}
            </option>
          </select>
          <span v-if="showValidation && errors.college" class="end-field-error">
            {{ errors.college }}
          </span>
        </div>

        <div class="end-field">
          <label for="department">Department / Unit (optional)</label>
          <input
            id="department"
            v-model="form.department"
            class="end-input"
            type="text"
            placeholder="e.g. Department of Marine Biology"
            :disabled="submitting"
          />
        </div>

        <div class="end-field">
          <label for="researchSummary">Brief Research Description (optional)</label>
          <textarea
            id="researchSummary"
            v-model="form.researchSummary"
            class="end-textarea"
            rows="4"
            placeholder="A short summary of what the project will do."
            :disabled="submitting"
          ></textarea>
        </div>

        <div class="end-field">
          <label for="notes">Notes for the Dean (optional)</label>
          <textarea
            id="notes"
            v-model="form.notes"
            class="end-textarea"
            rows="3"
            placeholder="Anything the Dean should know before reviewing the request."
            :disabled="submitting"
          ></textarea>
        </div>

        <div class="end-actions">
          <button class="end-btn" type="button" :disabled="submitting" @click="$emit('cancel')">
            Cancel
          </button>
          <button class="end-btn is-primary" type="submit" :disabled="submitting">
            {{ submitting ? 'Submitting…' : 'Submit Request for Endorsement' }}
          </button>
        </div>
      </form>
    </template>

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
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import api from '@/utils/api'
import '@/assets/endorsement.css'
import BackButton from '@/components/BackButton.vue'
import ConfirmDialog from '@/components/ConfirmDialog.vue'
import ProgramTitleSelect from '@/components/ProgramTitleSelect.vue'
import { useDialog } from '@/composables/useDialog'
import { RPIS_COLLEGES } from '@/utils/endorsementColleges.js'
import {
  MAX_PROGRAM_TITLE_LENGTH,
  CREATE_NEW_PROGRAM_TITLE,
  programTitlesFromProposals,
} from '@/utils/programTitleOptions.js'
import {
  MAX_PROJECT_TITLE_LENGTH,
  buildEndorsementRequestPayload,
  createEndorsementRequest,
  fundingProgramLabel,
  validateEndorsementRequest,
} from '@/utils/endorsement.js'

/** `submitted` hands the created request to the page; `cancel` asks it to return to the request list. The form never navigates on its own. */
const emit = defineEmits(['submitted', 'cancel'])

const { dialogState, showConfirm } = useDialog()

const colleges = RPIS_COLLEGES
const calls = ref([])
const loading = ref(true)
const loadError = ref('')
const submitting = ref(false)
const showValidation = ref(false)
const errorMessage = ref('')

const form = reactive({
  // Control value: '', the "create new" sentinel, or an existing title; never submitted.
  programTitleChoice: '',
  // Submitted Program Title: '' or a real title; the sentinel can never reach it.
  programTitle: '',
  // Separate required field, never filled from the program title.
  projectTitle: '',
  proposalAnnouncementId: '',
  college: '',
  department: '',
  researchSummary: '',
  notes: '',
})

// Shares programTitleOptions.js and ProgramTitleSelect.vue with Create Proposal so both
// forms behave identically; titles come from the proponent's own proposals.
const existingProgramTitles = ref([])
const programTitlesLoading = ref(false)
const programTitlesError = ref('')
const newProgramTitleInput = ref(null)
const programTitleBeforeCreation = ref(null)

// No reusable titles yet is an empty state, not an error.
const programTitlesEmpty = computed(
  () =>
    !programTitlesLoading.value &&
    !programTitlesError.value &&
    existingProgramTitles.value.length === 0,
)

/**
 * Loads reusable program titles from `/api/proposals`, same as Create Proposal. Failures
 * are shown inline and never block the form.
 */
async function fetchExistingProgramTitles() {
  programTitlesLoading.value = true
  programTitlesError.value = ''
  try {
    const response = await api.get('/api/proposals')
    existingProgramTitles.value = programTitlesFromProposals(response.data)
  } catch (error) {
    // A genuine API failure must never be reported as "no titles exist".
    console.error(
      'Failed to load existing program titles:',
      error?.response?.status,
      error?.response?.data || error?.message,
    )
    existingProgramTitles.value = []
    programTitlesError.value =
      'Unable to load existing program titles. You can still create a new one.'
  } finally {
    programTitlesLoading.value = false
  }
}

// Choosing "Create New Program Title" clears any selected existing title so a stale
// value is never submitted.
const onProgramTitleChoiceChange = () => {
  if (form.programTitleChoice === CREATE_NEW_PROGRAM_TITLE) {
    form.programTitle = ''
  } else {
    form.programTitle = form.programTitleChoice || ''
  }
}

/** Opens the inline new-title flow; repeat calls keep typed input and only move focus. */
const startProgramTitleCreation = () => {
  if (form.programTitleChoice === CREATE_NEW_PROGRAM_TITLE) {
    newProgramTitleInput.value?.focus()
    return
  }
  programTitleBeforeCreation.value = {
    choice: form.programTitleChoice,
    title: form.programTitle,
  }
  form.programTitleChoice = CREATE_NEW_PROGRAM_TITLE
  onProgramTitleChoiceChange()
  nextTick(() => newProgramTitleInput.value?.focus())
}

const cancelProgramTitleCreation = () => {
  form.programTitleChoice = programTitleBeforeCreation.value?.choice ?? ''
  form.programTitle = programTitleBeforeCreation.value?.title ?? ''
  programTitleBeforeCreation.value = null
}

const errors = computed(() => validateEndorsementRequest(form))

const selectedCall = computed(
  () => calls.value.find((call) => String(call.id) === String(form.proposalAnnouncementId)) || null,
)

const selectedProgramLabel = computed(() =>
  fundingProgramLabel({
    fundingProgram: selectedCall.value?.fundingProgram,
    fundingProgramLabel: selectedCall.value?.fundingProgramLabel,
  }),
)

/**
 * Only the Internally Funded Project (IFP) letter is implemented; other programs are
 * reported as not endorseable here and refused by the backend.
 */
const templateAvailable = computed(() => {
  const program = String(selectedCall.value?.fundingProgram ?? 'IFP').toUpperCase()
  return program === 'IFP' || program === ''
})

async function loadCalls() {
  loading.value = true
  loadError.value = ''
  try {
    // Same endpoint as Create Proposal: only published calls inside their submission window.
    const response = await api.get('/api/proposal-announcements/available')
    calls.value = Array.isArray(response.data) ? response.data : []
  } catch (error) {
    loadError.value =
      error?.response?.data?.error ||
      'The open Calls for Proposal could not be loaded. Please try again.'
  } finally {
    loading.value = false
  }
}

async function submit() {
  if (submitting.value) return
  showValidation.value = true
  errorMessage.value = ''

  if (Object.keys(errors.value).length > 0) {
    return
  }

  const confirmed = await showConfirm(
    `Submit the endorsement request for "${form.projectTitle || 'this project'}" to the Dean? ` +
      'The request will be sent to the assigned college Dean for a decision.',
    { title: 'Submit Endorsement Request', type: 'warning', confirmText: 'Submit Request' },
  )
  if (!confirmed) return

  submitting.value = true
  try {
    const created = await createEndorsementRequest(buildEndorsementRequestPayload(form))
    form.programTitleChoice = ''
    form.programTitle = ''
    form.projectTitle = ''
    programTitleBeforeCreation.value = null
    form.proposalAnnouncementId = ''
    form.college = ''
    form.department = ''
    form.researchSummary = ''
    form.notes = ''
    showValidation.value = false
    emit('submitted', created)
  } catch (error) {
    errorMessage.value =
      error?.response?.data?.error ||
      'The request could not be submitted. Please check the details and try again.'
  } finally {
    submitting.value = false
  }
}

onMounted(() => {
  loadCalls()
  fetchExistingProgramTitles()
})
</script>
