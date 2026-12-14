/**
 * Validation and payload rules of the ORPS Call for Proposal modal. Creating sends the
 * complete announcement, so a new call requires a name. Updating sends only the submission
 * window, status and funding program; restricted fields are never in an update payload.
 * Priority-agenda selections are normalized against the active framework's keys passed by
 * the caller.
 */
import { normalizeProgramKeys, normalizeReminderKeys } from './announcementOptions.js'

/** The only fields an update of an existing call may send. */
export const ANNOUNCEMENT_UPDATE_FIELDS = ['startDate', 'endDate', 'status', 'fundingProgram']

/** True for a missing, non-string or whitespace-only value. */
function isBlank(value) {
  return typeof value !== 'string' || value.trim() === ''
}

/**
 * Message blocking save, or ''. Only a new call requires the name; window rules apply
 * to both.
 */
export function announcementFormError(form, { isEditing = false } = {}) {
  if (!isEditing && isBlank(form?.name)) {
    return 'Announcement name is required.'
  }
  if (isBlank(form?.startDate) || isBlank(form?.endDate)) {
    return 'Start date and end date are required.'
  }
  if (form.endDate < form.startDate) {
    return 'End date cannot be earlier than the start date.'
  }
  return ''
}

/**
 * Update payload: window, status and funding program only. Restricted fields (name,
 * priority agenda, reminders, additional text) are omitted so stored values are never
 * replaced by empty ones.
 */
export function announcementUpdatePayload(form) {
  return {
    startDate: form?.startDate,
    endDate: form?.endDate,
    status: form?.status,
    // The funding program decides which official endorsement letter the call may use,
    // so an administrator can correct it after the call was created. Omitted keeps the
    // stored program.
    fundingProgram: normalizeFundingProgram(form?.fundingProgram),
  }
}

/**
 * Stable key of a call's funding program. IFP is the default and an empty selection
 * means IFP.
 */
export function normalizeFundingProgram(value) {
  const key = String(value ?? '')
    .trim()
    .toUpperCase()
  return key || 'IFP'
}

/**
 * The funding programs an administrator may select. Only the wording of the IFP
 * endorsement letter exists, so a call for another program cannot be endorsed until
 * the university supplies that program's official letter.
 */
export const FUNDING_PROGRAMS = [
  { key: 'IFP', label: 'Internally Funded Proposal', letterAvailable: true },
]

/**
 * The payload of a new call: the complete announcement, with normalised selections.
 * {@code allowedProgramKeys} is the key list of the currently active Priority Agenda
 * framework; an identifier outside it is dropped rather than persisted.
 */
export function announcementCreatePayload(form, allowedProgramKeys) {
  return {
    name: (form?.name || '').trim(),
    startDate: form?.startDate,
    endDate: form?.endDate,
    status: form?.status,
    priorityAgendas: normalizeProgramKeys(form?.priorityAgendas, allowedProgramKeys),
    reminderIds: normalizeReminderKeys(form?.reminderIds),
    additionalAnnouncement: (form?.additionalAnnouncement || '').trim(),
    fundingProgram: normalizeFundingProgram(form?.fundingProgram),
  }
}
