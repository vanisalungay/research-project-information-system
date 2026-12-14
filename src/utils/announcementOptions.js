/**
 * Extra information a Proposal Announcement carries: priority-agenda programs of the
 * active Priority Agenda framework (section 05) and standard announcement reminders.
 * Program keys are stable identifiers from `GET /api/priority-agendas/active`, not array
 * positions or labels; backend ProposalAnnouncementCatalog validates selections.
 */

export const ANNOUNCEMENT_REMINDERS = [
  {
    key: 'research-plan',
    text: 'Proposals must include a clear research plan, objectives, expected outcomes, and a detailed budget.',
  },
  {
    key: 'eligible-submitters',
    text: 'All full-time faculty, researchers, and staff of MSU at Naawan are eligible to submit proposals.',
  },
  {
    key: 'collaboration',
    text: 'Collaborative and interdisciplinary projects are highly encouraged.',
  },
]

/** Stable reminder identifiers, in display order. */
export const REMINDER_KEYS = ANNOUNCEMENT_REMINDERS.map((reminder) => reminder.key)

/** Default selection for a new announcement: every standard reminder is selected. */
export function defaultReminderKeys() {
  return [...REMINDER_KEYS]
}

/**
 * Normalizes a stored or edited selection into de-duplicated valid identifiers in
 * canonical order. Accepts an array or a legacy comma/semicolon/newline string;
 * case-insensitive, unknown/blank entries ignored.
 */
export function normalizeKeys(value, allowedKeys) {
  const allowed = allowedKeys || []
  const requested = new Set()
  const entries = Array.isArray(value)
    ? value
    : value === null || value === undefined
      ? []
      : String(value).split(/[,;\n\r]+/)
  for (const entry of entries) {
    if (entry === null || entry === undefined) continue
    requested.add(String(entry).trim().toLowerCase())
  }
  return allowed.filter((key) => requested.has(key))
}

/**
 * Normalizes a priority-agenda selection against the allowed keys. No keys (master
 * data not loaded) yields an empty selection rather than accepting unknown ids.
 */
export function normalizeProgramKeys(value, allowedKeys) {
  return normalizeKeys(value, allowedKeys || [])
}

/** Normalizes a stored announcement reminder selection. */
export function normalizeReminderKeys(value) {
  return normalizeKeys(value, REMINDER_KEYS)
}

/** True when every allowed identifier is currently selected. */
export function isAllSelected(selectedKeys, allowedKeys) {
  const allowed = allowedKeys || []
  const selected = new Set(normalizeKeys(selectedKeys, allowed))
  return allowed.length > 0 && allowed.every((key) => selected.has(key))
}

/**
 * Check All / Uncheck All: every allowed identifier, or an empty selection when all
 * are already selected.
 */
export function toggleAllSelection(selectedKeys, allowedKeys) {
  const allowed = allowedKeys || []
  return isAllSelected(selectedKeys, allowed) ? [] : [...allowed]
}
