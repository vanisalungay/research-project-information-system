/**
 * Cascading address data for the Create Proposal form (section 01 "Address *").
 * Philippine-only: no Country control; country is always "Philippines". Region is the
 * first dropdown and lower levels cascade from it.
 *
 * Data is the bundled PSGC extract in public/locations/ph (regenerated with
 * `node scripts/fetch-psgc-data.mjs`), so dropdowns work offline without third-party calls:
 *   regions.json [{ code, name, regionName }]; provinces.json / districts.json (NCR only)
 *   [{ code, name, regionCode }]; cities-municipalities.json [{ code, name, regionCode,
 *   provinceCode, districtCode, isCity, isMunicipality }]; barangays/<regionCode>.json
 *   [{ code, name, city }].
 *
 * Selected unit *names* are stored (not PSGC codes) so persisted proposals and the legacy
 * combined "Address / Contact" text remain readable on all screens/exports; codes are
 * internal, used only to filter the next level.
 */
import { COUNTRIES, PHILIPPINES_COUNTRY_CODE } from './countries.js'

/** Base path of the bundled PSGC extract (Vite serves public/ from the root). */
const DATA_BASE = `${import.meta.env?.BASE_URL ?? '/'}locations/ph/`

/**
 * Address levels, widest first. `country` stays first so clearing a level clears narrower
 * ones, though it is not a proponent control (always the Philippines).
 */
export const ADDRESS_LEVELS = [
  'country',
  'region',
  'province',
  'district',
  'municipality',
  'barangay',
]

/** Country entry of the Philippines - the only country with structured data. */
export const PHILIPPINES = COUNTRIES.find((country) => country.code === PHILIPPINES_COUNTRY_CODE)

/** True when the selected country name is the Philippines. */
export const isPhilippines = (countryName) => countryName === PHILIPPINES.name

/**
 * True when an address is Philippine. Empty country (older records or partial payloads)
 * counts as Philippine; only a stored foreign country (from when the country control
 * existed) is not, and such records keep their manually typed parts.
 */
export const isPhilippineAddress = (countryName) => {
  const name = String(countryName ?? '').trim()
  return name === '' || isPhilippines(name)
}

/**
 * Fresh address state (also used on form reset). Country is always the Philippines, so
 * Region is immediately available; lower levels start empty and clear when a parent changes.
 */
export const emptyAddressDetails = () => ({
  country: PHILIPPINES.name,
  region: '',
  province: '',
  district: '',
  municipality: '',
  barangay: '',
})

/**
 * Address state for a loaded proposal (draft, revision, copy). Missing country is filled
 * as Philippines (older rows/clients) so address parts are not lost. Exception: a stored
 * foreign country with its own parts (from when the country control existed) is kept
 * exactly as saved. All other cases are Philippine.
 */
export function savedAddressDetails(saved = {}) {
  const values = {}
  for (const level of ADDRESS_LEVELS) {
    const value = saved?.[level]
    values[level] = value == null ? '' : String(value)
  }
  const hasArea = ADDRESS_LEVELS.some(
    (level) => level !== 'country' && values[level].trim() !== '',
  )
  const storedCountry = values.country.trim()
  const foreignAddress = hasArea && storedCountry !== '' && !isPhilippines(storedCountry)
  return { ...values, country: foreignAddress ? storedCountry : PHILIPPINES.name }
}

/** Session cache of bundled files; rejected entries are dropped so retry works. */
const cache = new Map()

const load = (path) => {
  if (!cache.has(path)) {
    const request = fetch(`${DATA_BASE}${path}`).then((response) => {
      if (!response.ok) throw new Error(`Location data request failed (HTTP ${response.status}).`)
      return response.json()
    })
    request.catch(() => cache.delete(path))
    cache.set(path, request)
  }
  return cache.get(path)
}

export const loadRegions = () => load('regions.json')
export const loadProvinces = () => load('provinces.json')
export const loadDistricts = () => load('districts.json')
export const loadCitiesMunicipalities = () => load('cities-municipalities.json')
export const loadBarangays = (regionCode) => load(`barangays/${regionCode}.json`)

/**
 * Clears every level below `level` so no stale child value survives when a parent
 * selection changes.
 */
export function clearDependentLevels(details, level) {
  const next = { ...details }
  const index = ADDRESS_LEVELS.indexOf(level)
  if (index < 0) return next
  for (const key of ADDRESS_LEVELS.slice(index + 1)) next[key] = ''
  return next
}

/** Applies one level and clears everything below it. */
export function setAddressLevel(details, level, value) {
  const next = clearDependentLevels(details, level)
  if (ADDRESS_LEVELS.includes(level)) next[level] = value == null ? '' : String(value)
  return next
}

export const findByName = (items, name) => (items || []).find((item) => item.name === name) || null

/** PSGC code of a unit selected by name ('' when not in the loaded list). */
export const codeOf = (items, name) => findByName(items, name)?.code || ''

export const provincesOfRegion = (provinces, regionCode) =>
  regionCode ? (provinces || []).filter((province) => province.regionCode === regionCode) : []

export const districtsOfRegion = (districts, regionCode) =>
  regionCode ? (districts || []).filter((district) => district.regionCode === regionCode) : []

export const citiesOfProvince = (cities, provinceCode) =>
  provinceCode ? (cities || []).filter((city) => city.provinceCode === provinceCode) : []

export const citiesOfDistrict = (cities, districtCode) =>
  districtCode ? (cities || []).filter((city) => city.districtCode === districtCode) : []

export const citiesOfRegion = (cities, regionCode) =>
  regionCode ? (cities || []).filter((city) => city.regionCode === regionCode) : []

export const barangaysOfCity = (barangays, cityCode) =>
  cityCode ? (barangays || []).filter((barangay) => barangay.city === cityCode) : []

/**
 * Independent (highly urbanised) cities with no province or district (e.g. City of
 * Isabela, City of Cotabato), recorded directly under their region by PSGC; offered
 * even before a province is chosen.
 */
export const independentCitiesOfRegion = (cities, regionCode) =>
  regionCode
    ? (cities || []).filter(
        (city) => city.regionCode === regionCode && !city.provinceCode && !city.districtCode,
      )
    : []

/** True when a city/municipality belongs to no province and no district. */
export const isIndependentCity = (cities, cityName) => {
  const city = findByName(cities, cityName)
  return Boolean(city) && !city.provinceCode && !city.districtCode
}

/**
 * Municipalities/cities of the selected area: the district if the region has districts
 * (NCR), the province if it has provinces, otherwise the region itself.
 *
 * `districtRequired`: when true (region has districts), offer nothing until a district is
 * chosen. `provinceRequired`: when true, offer only the region's independent cities
 * before a province is chosen, preventing cross-province submissions.
 */
export function citiesForArea(
  cities,
  {
    provinceCode,
    districtCode,
    regionCode,
    districtRequired = false,
    provinceRequired = false,
  } = {},
) {
  if (districtRequired) return citiesOfDistrict(cities, districtCode)
  if (provinceRequired) {
    return provinceCode
      ? citiesOfProvince(cities, provinceCode)
      : independentCitiesOfRegion(cities, regionCode)
  }
  if (provinceCode) return citiesOfProvince(cities, provinceCode)
  if (districtCode) return citiesOfDistrict(cities, districtCode)
  return citiesOfRegion(cities, regionCode)
}

/** "Region VIII - Eastern Visayas" (falls back to plain PSGC name). */
export function regionLabel(region) {
  if (!region) return ''
  const { name, regionName } = region
  return regionName && regionName !== name ? `${regionName} \u2013 ${name}` : name
}

/** "Naawan (Municipality)" / "City of Manila (City)". */
export function cityLabel(city) {
  if (!city) return ''
  if (city.isCity) return `${city.name} (City)`
  if (city.isMunicipality) return `${city.name} (Municipality)`
  return city.name
}

/** Alphabetical copy of a PSGC list, for the dropdowns. */
export const sortedByName = (items) =>
  [...(items || [])].sort((a, b) => a.name.localeCompare(b.name))

/**
 * Combined address text, narrowest first (Barangay, Municipality, District, Province,
 * Region) - the order of the old free-text "Address / Contact" field.
 */
export function formatAddress(details = {}) {
  return [
    details.barangay,
    details.municipality,
    details.district,
    details.province,
    details.region,
    details.country,
  ]
    .map((part) => (part || '').trim())
    .filter(Boolean)
    .join(', ')
}

/**
 * Legacy combined "Address / Contact" value written back to the single `address` column
 * read by all screens/exports/print; structured address and contact are never dropped.
 */
export function formatAddressContact(details, contact) {
  const address = formatAddress(details)
  const value = (contact?.value || '').trim()
  if (!address) return value
  return value ? `${address} / ${value}` : address
}

/**
 * Required-field check for the Address section. Missing country validates as Philippine
 * ({@link #isPhilippineAddress}); only a stored foreign country falls back to manual rules.
 *
 * `hasProvinces`: regions without provinces (NCR) need none; no district is required since
 * the District control was removed. `manual`: dropdowns unavailable (foreign/bundled data
 * missing), so parts are typed and province is required. `independentCity`: selected city
 * has no province/district, so neither applies. `hasDistricts` is ignored (kept for callers).
 */
export function validateAddress(
  details = {},
  {
    hasProvinces = true,
    // Kept in the signature for older callers; no longer required by section 01.
    // eslint-disable-next-line no-unused-vars
    hasDistricts = false,
    manual = false,
    manualBarangay = false,
    independentCity = false,
  } = {},
) {
  const philippines = isPhilippineAddress(details.country)
  if (!details.region)
    return philippines ? 'Please select a region.' : 'Please enter the state / region.'
  if (manual) {
    if (!details.province) return 'Please enter the province / administrative area.'
    if (!details.municipality) return 'Please enter the city / municipality.'
    if (!details.barangay) return 'Please enter the barangay / district.'
    return ''
  }
  if (hasProvinces && !independentCity && !details.province) return 'Please select a province.'
  if (!details.municipality) return 'Please select a municipality / city.'
  if (!details.barangay)
    return manualBarangay ? 'Please enter the barangay.' : 'Please select a barangay.'
  return ''
}

/**
 * Address part labels in cascade order. `country` is stored/printed but is not a control
 * (always "Philippines"); Region is the first control.
 */
export const ADDRESS_LEVEL_LABELS = {
  country: 'Country',
  region: 'Region',
  province: 'Province',
  district: 'District',
  municipality: 'Municipality / City',
  barangay: 'Barangay',
}

/**
 * First option of each dropdown, doubling as the level's status line: "Select ..." when
 * answerable, or an explanation while waiting for a parent, loading, or not applicable
 * (e.g. NCR has no provinces). Never invents records or treats a non-applicable level as
 * missing. Region's placeholder is "Select Region" or its loading/empty state.
 * `provinceRequired`: when true, city/municipality waits for a province, except the
 * region's independent cities.
 */
export function addressLevelPlaceholders({
  region = '',
  province = '',
  municipality = '',
  loadingBase = false,
  loadingCities = false,
  loadingBarangays = false,
  citiesFailed = false,
  provinceRequired = false,
  regionCount = 0,
  provinceCount = 0,
  districtCount = 0,
  cityCount = 0,
  barangayCount = 0,
} = {}) {
  return {
    region: loadingBase
      ? 'Loading regions...'
      : regionCount
        ? 'Select Region'
        : 'No regions available',
    province: !region
      ? 'Select a region first'
      : provinceCount
        ? 'Select Province'
        : 'Not applicable - this region has no provinces',
    district: !region
      ? 'Select a region first'
      : districtCount
        ? 'Select District'
        : 'Not applicable - no districts in this area',
    municipality: !region
      ? 'Select a region first'
      : loadingCities
        ? 'Loading municipalities / cities...'
        : citiesFailed
          ? 'Municipalities / cities could not be loaded'
          : provinceRequired && !province && !cityCount
            ? 'Select a province first'
            : cityCount
              ? 'Select Municipality / City'
              : 'Select the area above first',
    barangay: !municipality
      ? 'Select a municipality / city first'
      : loadingBarangays
        ? 'Loading barangays...'
        : barangayCount
          ? 'Select Barangay'
          : 'No barangays found',
  }
}
