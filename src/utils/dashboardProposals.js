/**
 * Rule every role dashboard uses for its proposal preview: at most five distinct
 * proposals, newest first. `dateField` picks the primary date (e.g. createdAt for
 * submissions, updatedAt for status queues); known date fields fall back, ties break
 * by proposal id then original order for determinism.
 */

/** The maximum number of proposals a dashboard preview may show. */
export const DASHBOARD_PROPOSAL_LIMIT = 5

/** The date fields a proposal record may carry, most specific first after the requested one. */
const DATE_FALLBACKS = ['updatedAt', 'createdAt', 'submittedAt', 'submissionDate']

function timestamp(value) {
  if (!value) return 0
  const time = new Date(value).getTime()
  return Number.isFinite(time) ? time : 0
}

/**
 * Recency of one proposal in milliseconds; 0 when no usable date exists.
 * `fallbackDateFields` replaces default fallbacks so sorting by a specific event never
 * falls through to an unrelated timestamp.
 */
export function proposalRecency(proposal, dateField = 'updatedAt', fallbackDateFields = DATE_FALLBACKS) {
  if (!proposal || typeof proposal !== 'object') return 0
  const fallbacks = Array.isArray(fallbackDateFields) ? fallbackDateFields : DATE_FALLBACKS
  const fields = [dateField, ...fallbacks.filter((field) => field !== dateField)]
  for (const field of fields) {
    const time = timestamp(proposal[field])
    if (time) return time
  }
  return 0
}

/** Numeric id of a proposal, or 0 when it has none. */
function proposalId(proposal) {
  const id = Number(proposal?.id)
  return Number.isFinite(id) ? id : 0
}

/**
 * A new array of the same proposals, newest first. Used for a dashboard's full-listing
 * view so a "View all" table reads in the same order as its five-item preview.
 */
export function sortProposalsNewestFirst(proposals, options = {}) {
  const { dateField = 'updatedAt', fallbackDateFields = DATE_FALLBACKS } = options
  const source = Array.isArray(proposals) ? proposals : []
  return source
    .map((proposal, index) => ({
      proposal,
      index,
      time: proposalRecency(proposal, dateField, fallbackDateFields),
      id: proposalId(proposal),
    }))
    .sort((a, b) => {
      if (b.time !== a.time) return b.time - a.time
      if (b.id !== a.id) return b.id - a.id
      return a.index - b.index
    })
    .map((entry) => entry.proposal)
}

/**
 * The latest proposals for a dashboard preview.
 *
 * @param {Array} proposals the authorized proposals already loaded for the dashboard
 * @param {{ limit?: number, dateField?: string, fallbackDateFields?: string[] }} options
 * @returns {Array} a new array with at most `limit` distinct proposals, newest first
 */
export function latestProposalSnippets(proposals, options = {}) {
  const {
    limit = DASHBOARD_PROPOSAL_LIMIT,
    dateField = 'updatedAt',
    fallbackDateFields = DATE_FALLBACKS,
  } = options
  const safeLimit = Math.max(0, Number.isFinite(Number(limit)) ? Number(limit) : DASHBOARD_PROPOSAL_LIMIT)
  const ordered = sortProposalsNewestFirst(proposals, { dateField, fallbackDateFields })

  const result = []
  const seen = new Set()
  let position = 0
  for (const proposal of ordered) {
    if (result.length >= safeLimit) break
    position += 1
    const key = proposal?.id ?? `position:${position}`
    if (seen.has(key)) continue
    seen.add(key)
    result.push(proposal)
  }
  return result
}
