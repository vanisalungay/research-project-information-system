/**
 * The one place RPIS formats a person's name: last-name-first title case, preserving
 * punctuation. Roman-numeral suffixes (II, III, IV) stay upper case; every other word
 * has its first letter capitalised and the rest lower-cased. Applied on blur and before
 * submit; mirrored by PersonNameFormatter on the backend.
 */

/** The instruction shown beside every name field. */
export const PERSON_NAME_FORMAT =
  'Last Name, First Name, Middle Initial (optional), Suffix (optional)'

/** The one example shown with the instruction. */
export const PERSON_NAME_EXAMPLE = 'Dela Cruz, Juan, M., Jr.'

/** One complete sentence, for fields that have room for only one line of help. */
export const PERSON_NAME_HINT = `${PERSON_NAME_FORMAT}. Example: ${PERSON_NAME_EXAMPLE}.`

/** The account/profile form's one example: First Name first, then Last Name. */
export const FULL_NAME_EXAMPLE = 'Juan Dela Cruz'

/**
 * The account-creation/profile name rule: one plain "First Name Last Name" entry, at
 * least two words, and no comma order. Returns '' when valid, otherwise the readable
 * message the form shows. Existing stored names are never re-derived or reordered.
 */
export function firstLastNameError(value) {
  const text = String(value ?? '').replace(/\s+/g, ' ').trim()
  if (!text) return 'The full name is required.'
  if (text.includes(',')) {
    return 'Enter the first name and last name only, without commas - for example, Juan Dela Cruz.'
  }
  if (text.split(' ').filter(Boolean).length < 2) {
    return 'Enter both the first name and the last name - for example, Juan Dela Cruz.'
  }
  return ''
}

/** II, III, IV ... are suffixes and keep their capitals; "Jr" is title-cased. */
const ROMAN_NUMERAL = /^(i{1,3}|iv|v|vi{1,3}|ix|x)$/i

/** One run of letters, accents included, so Dela Cruz / O'Brien / Ana-Maria all work. */
const LETTER_RUN = /\p{L}+/gu

/** Title-case one word without disturbing its punctuation. */
function titleCaseWord(word) {
  return word.replace(LETTER_RUN, (run) => {
    if (ROMAN_NUMERAL.test(run)) return run.toUpperCase()
    return run.charAt(0).toUpperCase() + run.slice(1).toLowerCase()
  })
}

/**
 * Standard name format for a single name. Each comma-separated component is cased on
 * its own; empty components are dropped and a blank value stays blank.
 */
export function formatPersonName(value) {
  if (value === null || value === undefined) return value
  const text = String(value).replace(/\s+/g, ' ').trim()
  if (!text) return ''

  return text
    .split(',')
    .map((segment) => segment.trim())
    .filter((segment) => segment !== '')
    .map((segment) => segment.split(' ').map(titleCaseWord).join(' '))
    .join(', ')
}

/**
 * The same rule for a field that holds several names, one per line (the
 * terminal report's Project Team). Each line is formatted independently and
 * the line structure - including blank lines - is preserved.
 */
export function formatPersonNameLines(value) {
  if (value === null || value === undefined) return value
  return String(value)
    .split(/\r\n|\r|\n/)
    .map((line) => formatPersonName(line))
    .join('\n')
}
