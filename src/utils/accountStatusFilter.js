/**
 * Client-side status filter for the administrator's User Accounts page. GET /api/users
 * returns the whole list and the page pages/searches locally, so search, status filter
 * and pagination operate on one result set and the page counter stays accurate.
 *
 * Values are the stored account statuses (PENDING, APPROVED, REJECTED, INACTIVE);
 * wording and colour come from the shared status catalog. `REVOKED` is deliberately
 * not an account status: it is a Dean *appointment* state (DeanAssignment), while the
 * account stays APPROVED.
 */
import {
  ACCOUNT_STATUS_LABELS,
  accountStatusLabel,
  genericStatusLabel,
  normalizeStatusKey,
} from './statusCatalog.js'

/** The stored account statuses, in the order the filter offers them. */
export const ACCOUNT_STATUS_FILTER_ORDER = Object.freeze(
  Object.keys(ACCOUNT_STATUS_LABELS),
)

/** The comparison key of an account status (`approved`, `Approved` -> `APPROVED`). */
export function normalizeAccountStatus(value) {
  return normalizeStatusKey(value)
}

/**
 * Whether one account belongs to the selected status. An empty selection is the
 * "All Accounts" option and matches every row.
 */
export function matchesAccountStatus(user, status) {
  const wanted = normalizeAccountStatus(status)
  if (!wanted) return true
  return normalizeAccountStatus(user?.status) === wanted
}

/**
 * Filter options with real per-status counts. Every supported status is offered even
 * when empty, and uncatalogued statuses found in the data are appended, not hidden.
 *
 * @param {Array<object>} users the loaded account list
 * @returns {Array<{value: string, label: string, count: number}>}
 */
export function accountStatusFilterOptions(users) {
  const list = Array.isArray(users) ? users : []

  const counts = new Map()
  for (const user of list) {
    const key = normalizeAccountStatus(user?.status)
    if (!key) continue
    counts.set(key, (counts.get(key) || 0) + 1)
  }

  const values = ACCOUNT_STATUS_FILTER_ORDER.map(normalizeAccountStatus)
  for (const key of [...counts.keys()].sort()) {
    if (!values.includes(key)) values.push(key)
  }

  return values.map((value) => ({
    value,
    label: accountStatusLabel(value) || genericStatusLabel(value),
    count: counts.get(value) || 0,
  }))
}
