<template>
  <div class="end-page end-page--fluid end-page--dean">
    <header class="end-page-header dean-page-header">
      <BackButton label="Back to Dashboard" to="/dean-dashboard" />
      <div>
        <h2>Endorsement Requests</h2>
        <p class="end-subtitle">
          The endorsement requests inside your authorized scope. You may only decide the
          requests of your own college.
        </p>
      </div>
    </header>

    <div v-if="loading" class="end-card is-empty">
      <p>Loading the requests…</p>
    </div>

    <div v-else-if="error" class="end-card is-error">
      <p>{{ error }}</p>
      <div class="end-actions">
        <button class="end-btn" @click="load">Retry</button>
      </div>
    </div>

    <template v-else>
      <div class="end-toolbar">
        <input
          v-model="searchQuery"
          type="search"
          class="end-input dean-search"
          placeholder="Search by reference, proponent, or project title..."
          aria-label="Search endorsement requests by reference, proponent, or project title"
        />
        <select v-model="statusFilter" class="end-select" @change="load">
          <option v-for="option in filters" :key="option.value" :value="option.value">
            {{ option.label }}
          </option>
        </select>
        <span class="end-muted end-toolbar-count">
          {{ filteredRequests.length }} request(s)
        </span>
      </div>

      <div v-if="requests.length === 0" class="end-card is-empty">
        <p>There are no endorsement requests{{ statusFilter ? ' with this status' : '' }}.</p>
      </div>
      <div v-else-if="filteredRequests.length === 0" class="end-card is-empty">
        <p>No endorsement requests match “{{ searchQuery.trim() }}”.</p>
      </div>

      <div v-else class="end-card end-table-scroll">
        <table class="end-table">
          <thead>
            <tr>
              <th>Reference</th>
              <th>Proponent</th>
              <th>Project title</th>
              <th>Call for Proposal</th>
              <th>College</th>
              <th>Submitted</th>
              <th>Status</th>
              <th>Actions</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="request in pagedRequests" :key="request.id">
              <td>{{ request.referenceNumber }}</td>
              <td>
                {{ request.proponentName }}
                <div class="end-muted">{{ request.proponentEmail }}</div>
              </td>
              <td>
                {{ request.projectTitle }}
                <div v-if="request.programTitle" class="end-muted">{{ request.programTitle }}</div>
              </td>
              <td>
                {{ request.proposalAnnouncementName || '—' }}
                <div class="end-muted">{{ fundingProgramLabel(request) }}</div>
              </td>
              <td>{{ request.college }}</td>
              <td>{{ formatEndorsementTimestamp(request.createdAt) }}</td>
              <td>
                <span class="end-badge" :class="endorsementStatusTone(request.status)">
                  {{ endorsementStatusLabel(request.status) }}
                </span>
              </td>
              <td>
                <router-link class="end-btn is-link" :to="`/dean-requests/${request.id}`">
                  {{ isPending(request.status) ? 'Review' : 'View' }}
                </router-link>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <PaginationBar
        v-if="filteredRequests.length"
        :page="page"
        :page-size="pageSize"
        :total="filteredRequests.length"
        item-label="request"
        item-label-plural="requests"
        @update:page="goToPage"
        @update:page-size="setPageSize"
      />
    </template>
  </div>
</template>

<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import '@/assets/endorsement.css'
import BackButton from '@/components/BackButton.vue'
import PaginationBar from '@/components/PaginationBar.vue'
import {
  ENDORSEMENT_FILTERS,
  endorsementStatusLabel,
  endorsementStatusTone,
  fetchEndorsementRequests,
  filterEndorsementRequests,
  formatEndorsementTimestamp,
  fundingProgramLabel,
  isPending,
} from '@/utils/endorsement.js'

const filters = ENDORSEMENT_FILTERS
const requests = ref([])
const loading = ref(true)
const error = ref('')
const statusFilter = ref('')
const searchQuery = ref('')

// The list endpoint returns every request in the Dean's scope, so the table pages it
// locally. The search filters that complete result set first, then the page slice is taken
// from the matches; the shared pager defaults to 10 rows and lets the Dean choose another
// size.
const filteredRequests = computed(() =>
  filterEndorsementRequests(requests.value, searchQuery.value),
)
const pageSize = ref(10)
const page = ref(1)
const totalPages = computed(() =>
  Math.max(1, Math.ceil(filteredRequests.value.length / pageSize.value)),
)
const pagedRequests = computed(() => {
  const start = (page.value - 1) * pageSize.value
  return filteredRequests.value.slice(start, start + pageSize.value)
})

// A changed query starts at the first page of the new matches.
watch(searchQuery, () => {
  page.value = 1
})

function goToPage(next) {
  if (next < 1 || next > totalPages.value) return
  page.value = next
}

function setPageSize(value) {
  pageSize.value = Math.max(1, Number(value) || 10)
  page.value = 1
}

async function load() {
  loading.value = true
  error.value = ''
  // A filter change starts at the first page of the new result set.
  page.value = 1
  try {
    requests.value = await fetchEndorsementRequests({ status: statusFilter.value })
  } catch (err) {
    error.value =
      err?.response?.data?.error || 'The endorsement requests could not be loaded.'
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<style scoped>
/* The Back control sits at the top left of the content area, above the title block, like the
   other detail pages. The toolbar, table and pager keep the shared .end-* layer. */
.dean-page-header {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 14px;
}

/* The search takes the free space of the toolbar; the status filter and the count keep
   their existing sizes. */
.dean-search {
  flex: 1 1 260px;
  min-width: 220px;
}

@media (max-width: 720px) {
  .dean-search {
    flex: 1 1 100%;
    min-width: 0;
  }
}
</style>
