import { computed, ref } from 'vue'

import api from '@/utils/api'
import {
  agendaLabelIndex,
  agendaPrograms as toPrograms,
  frameworkLabel,
} from '@/utils/priorityAgendas'

/* Loads Priority Agenda master data (section 05) from the backend so headings and
   checkboxes reflect the administrator's configuration, never a hard-coded list.
   `load()` reads the active configuration for Create Proposal, Revision and Call for
   Proposal forms; `resolveLabels(keys)` resolves display names (including deactivated
   keys) for saved-proposal printouts/exports. `loading`, `error` and "loaded but
   empty" stay separate; a failed request never falls back to hard-coded agendas. */
function extractErrorMessage(err, fallback) {
  const data = err?.response?.data
  if (data && typeof data === 'object' && data.error) return data.error
  if (typeof data === 'string' && data.trim()) return data
  return fallback
}

export function usePriorityAgenda() {
  const agendaConfig = ref(null)
  const loading = ref(false)
  const error = ref(null)
  const loaded = ref(false)

  /** Active agenda items in display order: `[{ key, label, subLabel }]`. */
  const agendaPrograms = computed(() => toPrograms(agendaConfig.value?.agendas))

  const agendaLabel = computed(() => frameworkLabel(agendaConfig.value))

  const hasAgendas = computed(() => agendaPrograms.value.length > 0)

  /** Resolves to the active configuration, or null on error. */
  async function load() {
    loading.value = true
    error.value = null
    try {
      const response = await api.get('/api/priority-agendas/active')
      agendaConfig.value = response.data || null
      return agendaConfig.value
    } catch (err) {
      console.error(err)
      error.value = extractErrorMessage(err, 'Failed to load the priority agenda configuration.')
      agendaConfig.value = null
      return null
    } finally {
      loading.value = false
      loaded.value = true
    }
  }

  /** Resolves stable keys to `{ agendaKey: { name, subLabel } }`; failure yields an
   * empty index so printouts degrade to raw keys instead of breaking. */
  async function resolveLabels(keys) {
    const requested = (Array.isArray(keys) ? keys : []).filter(Boolean)
    if (requested.length === 0) return {}
    try {
      const response = await api.get('/api/priority-agendas/lookup', {
        params: { keys: requested.join(',') },
      })
      return agendaLabelIndex(response.data)
    } catch (err) {
      console.error(err)
      return {}
    }
  }

  return {
    agendaConfig,
    agendaPrograms,
    agendaLabel,
    hasAgendas,
    loading,
    error,
    loaded,
    load,
    resolveLabels,
  }
}
