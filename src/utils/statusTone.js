/**
 * Maps workflow statuses to colour tones via statusCatalog.js so the same saved status
 * has the same colour on every page. Colours come from assets/css/base.css and the tone
 * classes are styled by assets/status.css.
 */
import {
  STATUS_PALETTE,
  STATUS_VARIANT_CLASSES,
  statusColor,
  statusVariant,
  statusVariantClass,
} from './statusCatalog.js'

export { STATUS_PALETTE, statusColor, statusVariant }

/** Every tone class the shared stylesheet styles, one per semantic variant. */
export const STATUS_TONES = Object.freeze(Object.values(STATUS_VARIANT_CLASSES))

/** The saved status as the uppercase text the rules compare against ('' when there is none). */
export function normalizeStatus(status) {
  return String(status ?? '')
    .trim()
    .toUpperCase()
}

/**
 * Tone class of a saved status. Never returns '' - empty/unknown values are gray, so an
 * unrecognised value can never appear approved or completed.
 */
export function statusTone(status) {
  return statusVariantClass(status)
}
