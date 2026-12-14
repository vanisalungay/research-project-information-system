/**
 * Site location state for section 03 (Sites of Implementation) of the Create Proposal
 * form. Dropdowns reuse the same PSGC data and `useAddressCascade` as section 01; this
 * module only shapes one site row.
 *
 * Country defaults to the Philippines (the only country with structured data) so old
 * drafts stay editable; an existing foreign country is preserved.
 */
import { PHILIPPINES } from './philippineLocations.js'

const SITE_PART_KEYS = ['region', 'province', 'district', 'municipality', 'barangay']

const text = (value) => (value == null ? '' : String(value))

/** A blank site, with the country the dropdown is seeded to. */
export function emptySiteLocation() {
  return {
    country: PHILIPPINES.name,
    region: '',
    province: '',
    district: '',
    municipality: '',
    barangay: '',
  }
}

/**
 * One site loaded from a saved proposal. The stored country wins; an empty one becomes
 * the Philippines, matching the form default and backend behavior.
 */
export function siteLocationFromSaved(saved = {}) {
  return {
    country: text(saved?.country).trim() || PHILIPPINES.name,
    region: text(saved?.region),
    province: text(saved?.province),
    district: text(saved?.district),
    municipality: text(saved?.municipality),
    barangay: text(saved?.barangay),
  }
}

/** True when every part except the country is empty. */
export function isEmptySiteLocation(site) {
  return SITE_PART_KEYS.every((key) => text(site?.[key]).trim() === '')
}

/**
 * Whether a site's chosen city still needs a province. Cities directly under a region
 * (NCR, independent cities) carry no `provinceCode`, so a blank Province is valid.
 * The city list is passed in to keep this pure; when unavailable nothing is reported
 * here (step 1 and the backend still enforce normal requirements).
 */
export function siteNeedsProvince(cities, site) {
  const municipality = text(site?.municipality).trim()
  if (!municipality) return false
  // `some`, not `find`: a municipality name can occur more than once. If any match
  // belongs to a province, the province is required.
  return (Array.isArray(cities) ? cities : []).some(
    (row) => row?.name === municipality && Boolean(row?.provinceCode),
  )
}
