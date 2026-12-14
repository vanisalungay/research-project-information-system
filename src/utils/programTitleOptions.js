/**
 * Choices of the optional Program Title field: placeholder (empty), create action
 * (flagged `create`), then the proponent's previously used titles. `selected` marks
 * the option matching the current value.
 */

/** Value of the "create a new program title" choice (never a real title). */
export const CREATE_NEW_PROGRAM_TITLE = '__CREATE_NEW_PROGRAM_TITLE__'

/** Text of the empty option; it is also the placeholder of the closed field. */
export const PROGRAM_TITLE_PLACEHOLDER = 'Select a program title or create a new program title'

/** Label of the create action (unchanged from the previous dropdown). */
export const CREATE_NEW_PROGRAM_TITLE_LABEL = 'Create New Program Title'

/**
 * Maximum length of a program title. It matches the `program_title` column of a
 * proposal, so a title created here can be carried over to a proposal unchanged.
 */
export const MAX_PROGRAM_TITLE_LENGTH = 255

/**
 * Distinct program titles a Proponent may reuse from their own proposals: trimmed,
 * non-empty, de-duplicated and sorted alphabetically. Shared by the Create Proposal and
 * Request for Endorsement forms.
 */
export function programTitlesFromProposals(proposals) {
  const titles = (Array.isArray(proposals) ? proposals : [])
    .map((proposal) =>
      proposal && typeof proposal.programTitle === 'string' ? proposal.programTitle.trim() : '',
    )
    .filter((title) => title !== '')
  return [...new Set(titles)].sort((a, b) => a.localeCompare(b))
}

/**
 * The options of the field, in the order they are listed.
 * `titles` are the proponent's own reusable titles; `selected` is the current value.
 */
export function programTitleOptions({
  titles = [],
  selected = '',
  placeholder = PROGRAM_TITLE_PLACEHOLDER,
  createLabel = CREATE_NEW_PROGRAM_TITLE_LABEL,
} = {}) {
  const value = typeof selected === 'string' ? selected : ''
  return [
    { value: '', label: placeholder, selected: value === '' },
    {
      value: CREATE_NEW_PROGRAM_TITLE,
      label: createLabel,
      create: true,
      selected: value === CREATE_NEW_PROGRAM_TITLE,
    },
    ...(Array.isArray(titles) ? titles : []).map((title) => ({
      value: title,
      label: title,
      selected: value === title,
    })),
  ]
}

/**
 * What the closed field shows: the label of the selected option, or the placeholder
 * while nothing is selected (the field is optional, so an empty value is normal).
 */
export function programTitleLabel(options, placeholder = PROGRAM_TITLE_PLACEHOLDER) {
  return (Array.isArray(options) ? options : []).find((option) => option.selected)?.label || placeholder
}

/** True when the value means "the proponent is creating a new title". */
export function isCreatingProgramTitle(value) {
  return value === CREATE_NEW_PROGRAM_TITLE
}

/**
 * What a click on the field means: `'open'`, `'close'` or `'create'`.
 *
 * A single click opens the list (or closes it again). A double click - the second
 * click of a pair - asks for the "create a new program title" flow instead, so the
 * pair of clicks can never end up selecting an unrelated title.
 */
export function programTitleClickAction(clickCount, isOpen) {
  if (Number(clickCount) >= 2) return 'create'
  return isOpen ? 'close' : 'open'
}
