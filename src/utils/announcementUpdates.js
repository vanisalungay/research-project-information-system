/**
 * Deadline extension notice of a Call for Proposal for the Proponent view. A call keeps
 * only current values, so the backend records changes in `proposal_announcement_updates`
 * exposed as `announcement.updates` (oldest first). Only recorded entries are read:
 * each extension carries `previousEndDate` and `newEndDate`, so the previous deadline
 * never comes from the call's current or older values.
 */
import { announcementStatus, localTodayISO } from './announcementStatus.js'
import { formatCallDate } from './callForProposal.js'

/** The recorded type of a deadline that was moved later (see ProposalAnnouncementUpdate). */
export const UPDATE_DEADLINE_EXTENDED = 'DEADLINE_EXTENDED'

/** One recorded change, reduced to the deadlines it moved between. */
function normalizeEntry(update) {
  return {
    id: update?.id ?? null,
    type: String(update?.updateType ?? '')
      .trim()
      .toUpperCase(),
    // The deadline the call had before this change (empty for the first publication).
    previousEndDate: update?.previousEndDate || '',
    // The deadline the call had after this change.
    newEndDate: update?.newEndDate || '',
  }
}

/**
 * Recorded changes of one Call for Proposal, oldest first. No recorded history yields an
 * empty list. When ids are present entries sort by id (assigned in insertion order) so
 * changes stay chronological even if the array arrives unordered.
 */
export function announcementHistory(announcement) {
  const updates = announcement?.updates
  if (!Array.isArray(updates)) return []
  const entries = updates.map((update) => normalizeEntry(update))
  if (entries.every((entry) => Number.isInteger(entry.id))) {
    entries.sort((a, b) => a.id - b.id)
  }
  return entries
}

/**
 * Most recent recorded deadline extension, or null. Both deadlines belong to that one
 * event.
 */
export function latestDeadlineExtension(announcement) {
  const extensions = announcementHistory(announcement).filter(
    (entry) => entry.type === UPDATE_DEADLINE_EXTENDED && entry.newEndDate,
  )
  return extensions.length ? extensions[extensions.length - 1] : null
}

/**
 * Deadline-extension notice for call details, or null. Produced only when the call has a
 * recorded extension AND is Open under the status rule (stored status plus current
 * submission window), so an officially extended call is not reported closed because its
 * superseded deadline passed. Both deadlines come from the same extension event.
 */
export function extensionNotice(announcement, today = localTodayISO()) {
  const extension = latestDeadlineExtension(announcement)
  if (!extension) return null
  if (announcementStatus(announcement, today) !== 'Open') return null

  return {
    newDeadline: extension.newEndDate,
    previousDeadline: extension.previousEndDate,
    message: `This call for proposal has been extended until ${formatCallDate(extension.newEndDate)}.`,
    previousDeadlineMessage: extension.previousEndDate
      ? `Previous deadline: ${formatCallDate(extension.previousEndDate)}`
      : '',
  }
}
