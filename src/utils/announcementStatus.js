/**
 * Announcement status display helpers. Stored/API status stays DRAFT / ACTIVE / CLOSED;
 * the UI label is derived from it plus the date window:
 * DRAFT -> Draft; ACTIVE before startDate -> Scheduled, within range -> Open,
 * after endDate -> Closed; CLOSED -> Closed.
 */
import { statusLabel } from './statusLabel.js'
import { ANNOUNCEMENT_STATUS_LABELS, statusVariantClass } from './statusCatalog.js'

export { ANNOUNCEMENT_STATUS_LABELS }

/**
 * Colour tone class per status: open -> green, scheduled -> blue, draft/closed -> gray.
 * The label is always rendered next to the colour.
 */
export const ANNOUNCEMENT_STATUS_TONES = Object.freeze({
  DRAFT: statusVariantClass('DRAFT'),
  SCHEDULED: statusVariantClass('SCHEDULED'),
  OPEN: statusVariantClass('OPEN'),
  CLOSED: statusVariantClass('CLOSED'),
})

/** Normalised status key, or '' for unusable input. */
function statusKey(value) {
  return String(value ?? '')
    .trim()
    .toUpperCase()
}

/** Readable label, or '' for an unknown status. */
export function announcementStatusLabel(value) {
  return ANNOUNCEMENT_STATUS_LABELS[statusKey(value)] || ''
}

/** Badge colour tone, or '' for an unknown status. */
export function announcementStatusTone(value) {
  return ANNOUNCEMENT_STATUS_TONES[statusKey(value)] || ''
}

/** Local today as YYYY-MM-DD (matches the backend LocalDate serialization). */
export function localTodayISO() {
  const d = new Date()
  const m = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  return `${d.getFullYear()}-${m}-${day}`
}

/** Human-readable status (Draft, Scheduled, Open or Closed); `today` is injectable for tests. */
export function announcementStatus(announcement, today = localTodayISO()) {
  if (!announcement) return ''
  const status = String(announcement.status || '').toUpperCase()
  if (status === 'DRAFT') return ANNOUNCEMENT_STATUS_LABELS.DRAFT
  if (status === 'CLOSED') return ANNOUNCEMENT_STATUS_LABELS.CLOSED
  if (status === 'ACTIVE') {
    if (announcement.startDate && announcement.startDate > today) {
      return ANNOUNCEMENT_STATUS_LABELS.SCHEDULED
    }
    if (announcement.endDate && announcement.endDate < today) {
      return ANNOUNCEMENT_STATUS_LABELS.CLOSED
    }
    return ANNOUNCEMENT_STATUS_LABELS.OPEN
  }
  return statusLabel(announcement.status)
}
