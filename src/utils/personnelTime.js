/**
 * Section 24 (Personnel Requirement) "% Time Devoted" column. Stored values are plain
 * numbers 0-100 (decimals allowed); the % symbol is display-only. Legacy rows may hold
 * "50%", "50 %" or prose; readable percentages normalize losslessly, while unreadable
 * values are preserved verbatim and flagged for correction instead of being rewritten.
 */

/** Column heading, unchanged from the official form. */
export const TIME_DEVOTED_LABEL = '% Time Devoted'

/** The accepted range: a percentage of the personnel member's time. */
export const TIME_DEVOTED_MIN = 0
export const TIME_DEVOTED_MAX = 100

/** Decimals are supported (half a day a week is 10%, a quarter day is 5%, ...). */
export const TIME_DEVOTED_STEP = 0.01

export const TIME_DEVOTED_PLACEHOLDER = 'e.g. 50'

/** Shown under the table, so the rule is visible before a value is typed. */
export const TIME_DEVOTED_HINT =
  'Enter a number from 0 to 100. The % symbol is added automatically.'

/** Messages the proponent sees; the backend reports the same reason. */
export const TIME_DEVOTED_RANGE_ERROR = 'Enter a number between 0 and 100.'
export const TIME_DEVOTED_CLAMPED_NOTICE = 'Maximum is 100%.'

/** True when a value is neither null nor whitespace-only. */
const isBlank = (value) => value == null || String(value).trim() === ''

/**
 * Keeps only digits and a single decimal point (dropping "%", spaces, "-", "e", "+" and
 * other browser-permitted input). Values outside the range are capped and `clamped` is
 * reported so the form can explain the change.
 */
export function sanitizeTimeDevotedInput(raw) {
  const text = String(raw ?? '')

  let cleaned = text.replace(/[^\d.]/g, '')
  const firstDot = cleaned.indexOf('.')
  if (firstDot !== -1) {
    cleaned = cleaned.slice(0, firstDot + 1) + cleaned.slice(firstDot + 1).replace(/\./g, '')
  }

  // ".5" is the decimal 0.5; "007" is 7.
  if (cleaned.startsWith('.')) {
    cleaned = '0' + cleaned
  }
  cleaned = cleaned.replace(/^0+(?=\d)/, '')

  let clamped = false
  if (cleaned !== '' && cleaned !== '.') {
    const number = Number(cleaned)
    if (!Number.isFinite(number) || number > TIME_DEVOTED_MAX) {
      cleaned = String(TIME_DEVOTED_MAX)
      clamped = true
    } else if (number < TIME_DEVOTED_MIN) {
      cleaned = String(TIME_DEVOTED_MIN)
      clamped = true
    }
  }

  return { value: cleaned, clamped }
}

/** Sanitized value without a dangling decimal point ("50." -> "50"); '' if empty. */
export function finalizeTimeDevoted(raw) {
  const { value } = sanitizeTimeDevotedInput(raw)
  return value.endsWith('.') ? value.slice(0, -1) : value
}

/** Normalizes spacing, leading "+" and trailing "%" for validation; other chars remain so validation rejects them. */
function percentCandidate(raw) {
  let text = String(raw ?? '').trim()
  text = text.replace(/^\+/, '')
  text = text.replace(/%\s*$/, '').trim()
  text = text.replace(/\s+/g, '')
  return text.endsWith('.') ? text.slice(0, -1) : text
}

/** Numeric percentage capped like the form/backend ("-25" -> 0, "150" -> 100); null if non-numeric. */
export function timeDevotedNumber(raw) {
  const candidate = percentCandidate(raw)
  if (candidate === '' || !Number.isFinite(Number(candidate))) return null
  return Math.min(TIME_DEVOTED_MAX, Math.max(TIME_DEVOTED_MIN, Number(candidate)))
}

/** True for a plain number 0-100 (digits and optional one decimal point only). */
export function isValidTimeDevoted(raw) {
  const candidate = percentCandidate(raw)
  if (!/^\d+(\.\d+)?$/.test(candidate)) return false
  const number = Number(candidate)
  return number >= TIME_DEVOTED_MIN && number <= TIME_DEVOTED_MAX
}

/**
 * Form value of a stored percentage: strips "%" and spacing and caps out-of-range
 * values; non-numeric legacy text is returned unchanged and flagged for correction.
 */
export function parseTimeDevoted(stored) {
  if (isBlank(stored)) return ''
  const text = String(stored).trim()
  const withoutSymbol = text.replace(/%\s*$/, '').trim()
  if (withoutSymbol === '') return text
  if (/[A-Za-z]/.test(withoutSymbol)) return text
  // A legacy negative percentage is clamped to 0 here, exactly as the backend clamps
  // it. The field drops a minus sign as it is typed, so without this check reopening
  // an old "-25" row would silently turn it into +25.
  if (/^-\s*\d+(?:\.\d+)?$/.test(withoutSymbol)) return String(TIME_DEVOTED_MIN)
  const { value } = sanitizeTimeDevotedInput(withoutSymbol)
  const finished = value.endsWith('.') ? value.slice(0, -1) : value
  if (finished === '' || !Number.isFinite(Number(finished))) return text
  return finished
}

/** Display form with "%" symbol; unreadable legacy text kept as-is, empty -> ''. */
export function formatTimeDevoted(raw) {
  if (isBlank(raw)) return ''
  const number = timeDevotedNumber(raw)
  if (number === null) return String(raw).trim()
  return `${number}%`
}

/** The value the API receives: the plain number, never the % symbol. */
export function timeDevotedPayload(raw) {
  const number = timeDevotedNumber(raw)
  if (number === null) {
    // An unreadable legacy value is passed through unchanged, so saving never loses it.
    return isBlank(raw) ? '' : String(raw).trim()
  }
  return String(number)
}

/**
 * Validates every personnel row's % Time Devoted. Blank cells are skipped (the section
 * handles required-field errors); present non-numeric/out-of-range values report the
 * row number in `rowErrors[index]`. Returns `{ valid, rowErrors, message }`.
 */
export function validateTimeDevotedRows(rows) {
  const list = Array.isArray(rows) ? rows : []
  const rowErrors = []
  let invalid = 0

  list.forEach((row, index) => {
    const value = row ? (row.effort ?? row.timeDevoted) : ''
    if (isBlank(value)) return
    if (!isValidTimeDevoted(value)) {
      rowErrors[index] = `${TIME_DEVOTED_LABEL}: ${TIME_DEVOTED_RANGE_ERROR}`
      invalid += 1
    }
  })

  if (!invalid) return { valid: true, rowErrors, message: '' }

  const rowsWithErrors = rowErrors
    .map((message, index) => (message ? index + 1 : null))
    .filter((position) => position !== null)
  const label = rowsWithErrors.length === 1 ? 'personnel entry' : 'personnel entries'
  return {
    valid: false,
    rowErrors,
    message:
      `${TIME_DEVOTED_LABEL} must be a number between 0 and 100 ` +
      `(${label} #${rowsWithErrors.join(', #')}).`,
  }
}
