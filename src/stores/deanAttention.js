/* The Dean's pending endorsement-request count, shared by the sidebar badge and
   Dean dashboard. It reads GET /api/endorsements, which the backend scopes to the
   signed-in Dean's college so no Dean can count another college's requests. */
import { computed, ref } from 'vue'
import { defineStore } from 'pinia'

import { ENDORSEMENT_STATUS, fetchEndorsementRequests } from '@/utils/endorsement.js'
import { UserRole } from '@/stores/userData'

export const useDeanAttentionStore = defineStore('deanAttention', () => {
  /** How many endorsement requests are still waiting for this Dean's decision. */
  const pendingCount = ref(0)
  const loading = ref(false)

  const hasPending = computed(() => pendingCount.value > 0)

  /* Only a Dean has endorsement requests to decide, so other roles resolve to zero
     without a request. A failure keeps the last known count instead of a wrong 0. */
  async function refresh(role = null) {
    if (role !== UserRole.DEAN) {
      pendingCount.value = 0
      return pendingCount.value
    }
    loading.value = true
    try {
      const requests = await fetchEndorsementRequests({ status: ENDORSEMENT_STATUS.PENDING })
      pendingCount.value = requests.length
    } catch (error) {
      console.error('Failed to load the Dean pending request count:', error?.message)
    } finally {
      loading.value = false
    }
    return pendingCount.value
  }

  /** Called on logout so the next user never sees the previous count. */
  function reset() {
    pendingCount.value = 0
  }

  /* The Dean dashboard publishes the count from the requests it already loaded
     instead of triggering a second request. */
  function setPendingCount(value) {
    const n = Number(value)
    pendingCount.value = Number.isFinite(n) && n > 0 ? Math.trunc(n) : 0
  }

  return { pendingCount, loading, hasPending, refresh, reset, setPendingCount }
})
