/**
 * The Line-Item Budget (official form section 25) is an uploaded PDF/DOCX, not
 * recomputable amounts. The stored name lives in legacy `beneficiaries_filename`
 * (`beneficiariesFileName`; the Proponent form also uses `budgetFileName`); the path is
 * `beneficiariesFilePath` (form field `budget_file_path`).
 *
 * Generators must print the attached document's name (or say none is attached) and never
 * rebuild the old budget table from `budget` rows - those are empty for recent proposals
 * and would fabricate a blank/zero budget.
 *
 * Older drafts may keep the stored path while losing the display name; derive a readable
 * reference from the path because the document is still attached and downloadable.
 */

/** The stored path of the attached budget document, or '' when none is stored. */
export function budgetDocumentPath(proposal) {
  const p = proposal || {}
  return String(
    p.budgetFilePath || p.beneficiariesFilePath || p.budget_file_path || ''
  ).trim()
}

/**
 * Readable document name derived from a stored path. Storage prefixes generated
 * uniqueness (`<uuid>_<name>.<ext>`), so the prefix is removed. A directory-only or
 * blank value yields ''.
 *
 * @param {string} [path] stored path, e.g. "budget-files/<uuid>_line-item-budget.docx"
 * @returns {string}
 */
export function budgetDocumentNameFromPath(path) {
  const cleaned = String(path || '').trim().replace(/\\/g, '/')
  if (!cleaned) return ''
  const base = cleaned.slice(cleaned.lastIndexOf('/') + 1).trim()
  if (!base) return ''
  const withoutGeneratedPrefix = base.replace(
    /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}[_-]?/i,
    ''
  )
  return withoutGeneratedPrefix || base
}

/**
 * Name of the budget document attached to a proposal, or '' when none is attached.
 * `budgetFileName` wins over `beneficiariesFileName`. When the name was lost but a
 * stored path survives, derive it from the path since the document is still attached.
 *
 * @param {object} [proposal]
 * @returns {string}
 */
export function budgetDocumentName(proposal) {
  const p = proposal || {}
  const explicit = String(
    p.budgetFileName || p.beneficiariesFileName || p.budget_file_name || ''
  ).trim()
  if (explicit) return explicit
  return budgetDocumentNameFromPath(budgetDocumentPath(p))
}
