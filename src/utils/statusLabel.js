/**
 * Category-agnostic fallback status formatter. Screens must use their category's
 * helper in statusCatalog.js so a token such as `APPROVED` or `ACTIVE` cannot pick
 * up another category's wording. Never changes the stored value.
 */
import {
  STATUS_ACRONYMS,
  genericStatusLabel,
  normalizeStatusKey,
} from './statusCatalog.js'

export { STATUS_ACRONYMS, normalizeStatusKey }

/** Display label of a status with no category mapping; empty/unusable values return ''. */
export function statusLabel(value) {
  return genericStatusLabel(value)
}
