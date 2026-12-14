/**
 * Status wording and colour tone for the proposal review / detailed-proposal pages,
 * derived only from the saved proposal status.
 */
import { STATUS_TONES, statusTone } from './statusTone.js'
import { proposalStatusLabel } from './proposalStatus.js'

/** Tones the design layer knows: the full approved palette (see statusCatalog.js). */
export const REVIEW_STATUS_TONES = STATUS_TONES

/**
 * Tone class for a saved status from the shared mapping (utils/statusTone.js); an empty
 * status reads as draft.
 */
export function reviewStatusTone(status) {
  const value = String(status ?? '').trim()
  if (!value) return 'is-draft'
  return statusTone(value)
}

/**
 * Badge text via the proposal-domain formatter (utils/proposalStatus.js) so canonical
 * labels apply everywhere (FOR REVIEW/SUBMITTED -> "For RPS Review", etc.).
 */
export function reviewStatusLabel(status) {
  const value = String(status ?? '').trim()
  if (!value) return 'Draft'
  return proposalStatusLabel(value)
}

/**
 * A saved timestamp as the short label the summary cards show ("Jul 29, 2026"). An empty or
 * unusable value yields '' so the row is simply not rendered.
 */
export function reviewDateLabel(value) {
  if (value === null || value === undefined || value === '') return ''
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return ''
  return date.toLocaleDateString('en-US', { month: 'short', day: 'numeric', year: 'numeric' })
}