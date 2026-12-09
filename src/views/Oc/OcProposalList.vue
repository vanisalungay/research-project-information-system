<template>
  <!--
    The full listing behind one Chancellor dashboard section.

    The same component backs both "View all" destinations; the route supplies the
    `category`, which fixes the status filter, the heading and the row action. Search,
    every filter and the pagination are resolved by the server over the complete
    category, so the page never shows the other section's proposals and never slices
    only the rows the dashboard had loaded.
  -->
  <div class="end-page end-page--fluid oc-list-page">
    <header class="end-page-header oc-list-header">
      <div>
        <h2>{{ config.title }}</h2>
        <p class="end-subtitle">{{ config.subtitle }}</p>
      </div>
      <router-link to="/oc-dashboard" class="end-btn is-link">Back to Dashboard</router-link>
    </header>

    <div class="end-card">
      <!-- Search and filters. All applied on the server. -->
      <div class="end-toolbar oc-toolbar">
        <input
          v-model="filters.search"
          type="text"
          class="end-input oc-search"
          placeholder="Search by proposal title or proponent..."
          aria-label="Search proposals by title or proponent"
          @input="onSearchInput"
        />

        <select
          v-if="config.statusesFilterable"
          v-model="filters.status"
          class="end-select"
          aria-label="Filter by status"
          @change="onFilterChange"
        >
          <option value="All">All Statuses</option>
          <option v-for="status in config.statuses" :key="status" :value="status">
            {{ proposalStatusLabel(status) }}
          </option>
        </select>

        <select
          v-model="filters.college"
          class="end-select"
          aria-label="Filter by college"
          @change="onFilterChange"
        >
          <option value="All">All Colleges</option>
          <option v-for="college in colleges" :key="college" :value="college">
            {{ college }}
          </option>
        </select>

        <input
          v-model="filters.from"
          type="date"
          class="end-input date-input"
          aria-label="Submitted from"
          title="Submitted from"
          @change="onFilterChange"
        />
        <input
          v-model="filters.to"
          type="date"
          class="end-input date-input"
          aria-label="Submitted to"
          title="Submitted to"
          @change="onFilterChange"
        />

        <button type="button" class="end-btn is-link clear-btn" @click="clearFilters">
          Clear All
        </button>
      </div>

      <p v-if="loading" class="oc-state">Loading proposals...</p>
      <div v-else-if="error" class="oc-error" role="alert">
        <span>{{ error }}</span>
        <button type="button" class="end-btn is-view row-btn" @click="fetchProposals">Retry</button>
      </div>

      <template v-else>
        <div class="end-table-scroll">
          <table class="end-table oc-table">
            <thead>
              <tr>
                <th>Proposal Title</th>
                <th>Proponent</th>
                <th>Date Submitted</th>
                <th>Status</th>
                <th class="text-right">Action</th>
              </tr>
            </thead>
            <tbody v-if="rows.length === 0">
              <tr>
                <td colspan="5" class="oc-empty">
                  No proposals in this category match your search or filters.
                </td>
              </tr>
            </tbody>
            <tbody v-else>
              <tr v-for="p in rows" :key="p.id">
                <td class="cell-title">{{ p.title }}</td>
                <td>{{ p.adviser }}</td>
                <td class="cell-id">{{ p.date }}</td>
                <td>
                  <span class="end-badge" :class="statusTone(p.status)">
                    {{ proposalStatusLabel(p.status) }}
                  </span>
                  <!-- An SO form saved without finalizing the approval. -->
                  <span v-if="config.isFinalApproval && isSoDraft(p)" class="end-badge is-draft draft-badge">
                    SO Draft
                  </span>
                </td>
                <td class="text-right">
                  <div class="row-actions">
                    <button class="end-btn is-view row-btn" @click="openProposal(p.id)">
                      {{ config.isFinalApproval ? 'Review & Approve' : proposalActionLabel(p.status) }}
                    </button>
                  </div>
                </td>
              </tr>
            </tbody>
          </table>
        </div>

        <PaginationBar
          v-if="totalItems > 0"
          :page="page"
          :page-size="filters.limit"
          :total="totalItems"
          item-label="proposal"
          item-label-plural="proposals"
          @update:page="goToPage"
          @update:page-size="setPageSize"
        />
      </template>
    </div>
  </div>
</template>

<script setup>
import { computed, reactive, ref, onMounted, onBeforeUnmount } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import '@/assets/endorsement.css'
import PaginationBar from '@/components/PaginationBar.vue'
import api from '@/utils/api'
import { statusTone } from '@/utils/statusTone.js'
import { proposalActionLabel, proposalStatusLabel } from '@/utils/proposalStatus.js'
import { isSoDraft } from '@/utils/soDraft.js'

const props = defineProps({
  /** Which dashboard section this listing belongs to; supplied by the route. */
  category: { type: String, default: 'final-approval' },
})

const route = useRoute()
const router = useRouter()

/**
 * The two categories as the dashboard defines them. The status sets are exactly the
 * ones the dashboard fetches, so the listing and the preview can never disagree about
 * which proposals belong to a section.
 */
const CATEGORY_CONFIG = {
  'final-approval': {
    title: 'Proposals for Final Approval',
    subtitle: 'Proposals awaiting final approval by the Office of the Chancellor.',
    statuses: ['FOR_OC_APPROVAL'],
    statusesFilterable: false,
    isFinalApproval: true,
  },
  approved: {
    title: 'Implementation Approved Proposals',
    subtitle: 'Proposals given final approval by the Office of the Chancellor.',
    // FOR_OVCAF_APPROVAL is deliberately absent: that state belongs to OVCAF's
    // budget queue, never to the Chancellor's Office. READY_FOR_RELEASE and
    // RELEASED remain so proposals approved before the workflow correction stay
    // visible; no new row can enter them once OC approves.
    statuses: ['APPROVED', 'READY_FOR_RELEASE', 'RELEASED'],
    statusesFilterable: true,
    isFinalApproval: false,
  },
}

const config = computed(
  () => CATEGORY_CONFIG[props.category] || CATEGORY_CONFIG['final-approval'],
)

const queryValue = (key) => (typeof route.query[key] === 'string' ? route.query[key] : '')

const loading = ref(true)
const error = ref('')
const rows = ref([])
const colleges = ref([])
const totalItems = ref(0)
const totalPages = ref(1)
const page = ref(1)

/** Filters start from the query the dashboard's "View all" link carried. */
const filters = reactive({
  search: queryValue('search'),
  status: config.value.statuses.includes(queryValue('status')) ? queryValue('status') : 'All',
  college: queryValue('college') || 'All',
  from: queryValue('from'),
  to: queryValue('to'),
  limit: 10,
})

let searchTimer = null

/** The fields the SO draft badge reads from a row. */
const soFields = (p) => ({
  soNumber: p.soNumber,
  soFileName: p.soFileName,
  soFilePath: p.soFilePath,
  soUploadedAt: p.soUploadedAt,
  needsBudget: p.needsBudget,
})

const fetchProposals = async () => {
  loading.value = true
  error.value = ''
  try {
    // Built by hand: Spring binds repeated `statusIn` parameters, which axios would
    // otherwise serialize as `statusIn[]=...`.
    const params = new URLSearchParams()
    for (const status of config.value.statuses) {
      params.append('statusIn', status)
    }
    params.set('sort', 'submittedAt')
    params.set('page', String(page.value))
    params.set('size', String(filters.limit))
    if (filters.search.trim()) params.set('search', filters.search.trim())
    if (filters.status !== 'All') params.set('status', filters.status)
    if (filters.college !== 'All') params.set('college', filters.college)
    if (filters.from) params.set('submittedFrom', filters.from)
    if (filters.to) params.set('submittedTo', filters.to)

    const response = await api.get(`/api/proposals/page?${params.toString()}`)
    const data = response.data || {}

    rows.value = (data.items || []).map((p) => ({
      id: p.id,
      title: p.projectTitle || 'Untitled Proposal',
      adviser: p.projectLeader || p.proponent?.name || 'Unknown',
      date: p.submittedAt?.substring(0, 10) || 'N/A',
      status: p.status,
      ...soFields(p),
    }))

    colleges.value = Array.isArray(data.colleges) ? data.colleges : []
    totalItems.value = Number(data.totalItems) || 0
    totalPages.value = Number(data.totalPages) || 1
    page.value = Number(data.page) || 1
  } catch (err) {
    console.error('Error fetching OC proposals:', err)
    error.value = 'Failed to load proposals. Please try again.'
    rows.value = []
    totalItems.value = 0
    totalPages.value = 1
  } finally {
    loading.value = false
  }
}

const onSearchInput = () => {
  page.value = 1
  if (searchTimer) clearTimeout(searchTimer)
  searchTimer = setTimeout(fetchProposals, 300)
}

const onFilterChange = () => {
  page.value = 1
  fetchProposals()
}

const clearFilters = () => {
  filters.search = ''
  filters.status = 'All'
  filters.college = 'All'
  filters.from = ''
  filters.to = ''
  page.value = 1
  fetchProposals()
}

const goToPage = (next) => {
  if (next < 1 || next > totalPages.value) return
  page.value = next
  fetchProposals()
}

/** A new page size reloads the server window from its first page. */
const setPageSize = (value) => {
  filters.limit = Math.max(1, Number(value) || 10)
  page.value = 1
  fetchProposals()
}

const openProposal = (id) => {
  router.push(`/oc/final-approval/${id}`)
}

onMounted(fetchProposals)
onBeforeUnmount(() => {
  if (searchTimer) clearTimeout(searchTimer)
})
</script>

<style scoped>
/* The shared .end-* layer owns the shell, toolbar, table, badges, buttons and pager.
   Only this page's column proportions and wrapping are declared here. */
.oc-list-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.oc-toolbar .oc-search {
  flex: 1 1 260px;
  min-width: 220px;
  width: auto;
}

.oc-toolbar .date-input {
  width: auto;
  min-width: 150px;
}

.oc-table th {
  background: #f6f7fd;
  color: #1c1a3c;
  font-weight: var(--ui-weight-semibold);
  white-space: nowrap;
}

.oc-table td {
  vertical-align: middle;
}

.oc-table th.text-right,
.oc-table td.text-right {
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

.row-btn {
  padding: 7px 14px;
  font-size: var(--ui-control-font-md);
}

.row-actions {
  display: inline-flex;
  align-items: center;
  justify-content: flex-end;
  gap: 8px;
  flex-wrap: wrap;
}

.draft-badge {
  margin-left: 8px;
}

.oc-empty {
  padding: 24px 12px;
  text-align: center;
  color: var(--ui-text-muted);
}

.oc-state {
  padding: 12px 4px;
  color: var(--ui-text-muted);
}

.oc-error {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px 14px;
  border-radius: 8px;
  background: #fef2f2;
  border: 1px solid #fecaca;
  color: #b91c1c;
  font-size: var(--ui-font-small);
}

@media (max-width: 720px) {
  .oc-toolbar .oc-search,
  .oc-toolbar .date-input {
    flex: 1 1 100%;
    min-width: 0;
  }
}
</style>
