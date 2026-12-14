/**
 * Percentage value rules for the Quarterly Progress Report. Stored as a numeric value
 * only ("75", "75.5"); "%" is display treatment. Input always stays digits with at
 * most one decimal point in 0..100, and empty stays empty. Legacy non-numeric values
 * are kept verbatim (never discarded) and flagged invalid until corrected.
 */

export const PERCENTAGE_MIN = 0
export const PERCENTAGE_MAX = 100

const NUMBER_PATTERN = /^(\d+(?:\.\d*)?|\.\d+)$/

/** True for null, undefined and whitespace-only values. */
function isBlank(value) {
  return value === null || value === undefined || String(value).trim() === ''
}

/**
 * Reads a percentage as a number; a trailing "%" (legacy "80%") is tolerated. Returns
 * null outside 0..100 or when non-numeric.
 *
 * @param {string|number} value
 * @returns {number|null}
 */
export function parsePercentage(value) {
  if (isBlank(value)) return null
  const text = String(value).replace(/%/g, '').trim()
  if (!NUMBER_PATTERN.test(text)) return null
  const number = Number(text)
  if (!Number.isFinite(number)) return null
  if (number < PERCENTAGE_MIN || number > PERCENTAGE_MAX) return null
  return number
}

/** True when a value is empty or a valid percentage. */
export function isValidPercentage(value) {
  return isBlank(value) || parsePercentage(value) !== null
}

/** A number without unnecessary trailing zeros ("75.50" -> "75.5", "60.00" -> "60"). */
function formatNumber(number) {
  return String(Number(number.toFixed(2)))
}

/**
 * Value held in form state: valid values become numeric text; non-numeric legacy
 * values are preserved verbatim. Empty stays empty.
 */
export function percentageFormValue(value) {
  if (isBlank(value)) return ''
  const number = parsePercentage(value)
  return number === null ? String(value).trim() : String(number)
}

/**
 * Sanitizes typed input: removes non-digits (including "%"), keeps one decimal point,
 * caps at 100, never negative.
 */
export function sanitizePercentageInput(value) {
  if (isBlank(value)) return ''
  const digits = String(value).replace(/%/g, '').replace(/[^\d.]/g, '')
  const firstDot = digits.indexOf('.')
  let cleaned = digits
  if (firstDot !== -1) {
    cleaned = `${digits.slice(0, firstDot + 1)}${digits.slice(firstDot + 1).replace(/\./g, '')}`
  }
  if (cleaned === '' || cleaned === '.') return ''
  if (Number(cleaned) > PERCENTAGE_MAX) return String(PERCENTAGE_MAX)
  return cleaned
}

/**
 * Canonical stored value: no "%", no redundant trailing zeros. Non-numeric legacy
 * values are returned unchanged so the backend rejects them for correction.
 */
export function normalizePercentage(value) {
  return percentageFormValue(value)
}

/**
 * The displayed text of a percentage: the number followed by one "%" (never two,
 * even when the stored value still carries the legacy sign). Empty stays empty.
 */
export function formatPercentage(value) {
  if (isBlank(value)) return ''
  const number = parsePercentage(value)
  return number === null ? String(value) : `${formatNumber(number)}%`
}

/**
 * Automatic AVERAGE TOTAL of one Project Workplan row: mean of entered monthly
 * percentages, excluding empty months from sum and divisor. Returns numeric text
 * ('' when none, "50.33" rounded to 2 decimals).
 *
 * @param {Array<string|number>} months
 * @returns {string}
 */
export function averagePercentage(months) {
  const values = (Array.isArray(months) ? months : [])
    .map(parsePercentage)
    .filter((number) => number !== null)
  if (values.length === 0) return ''
  const total = values.reduce((sum, number) => sum + number, 0)
  return String(Number((total / values.length).toFixed(2)))
}

/** The AVERAGE TOTAL as displayed, including the "%" sign; empty when no months. */
export function formatAverageTotal(months) {
  const average = averagePercentage(months)
  return average === '' ? '' : `${average}%`
}
