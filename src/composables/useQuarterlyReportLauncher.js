/* Single entry point for opening the Quarterly Progress Reports overview from
   Project Details and Proposal Monitoring, so both agree on eligibility and route.
   It only navigates: the overview resolves the next required stage itself and
   nothing is created here. The backend re-checks the reporting rule, so the hidden
   button is never the authorization. */
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { isQuarterlyReportEligible } from '@/utils/quarterlyReport'

export function useQuarterlyReportLauncher() {
  const router = useRouter()

  /** Project currently being opened, for button progress state. */
  const openingReportId = ref(null)

  /** Shared eligibility rule (approved for implementation + issued SO). */
  const canCreateQuarterlyReport = (proposal) => isQuarterlyReportEligible(proposal)

  /** Navigates to the overview; never guesses a quarter or creates a report record. */
  async function openQuarterlyReport(proposal) {
    if (!proposal?.id || !canCreateQuarterlyReport(proposal) || openingReportId.value) return

    openingReportId.value = proposal.id
    try {
      await router.push({
        name: 'ProponentQuarterlyReports',
        params: { proposalId: proposal.id },
      })
    } finally {
      openingReportId.value = null
    }
  }

  return { openingReportId, canCreateQuarterlyReport, openQuarterlyReport }
}
