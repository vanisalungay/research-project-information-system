/**
 * Groups the Create Proposal form's validation errors by owning section so the error
 * banner can name each incomplete section and navigate to it. Section number/title
 * come from PROPOSAL_SECTIONS, page number from PROPOSAL_SUBSTEPS, and errors from the
 * validator; `sectionRefs` maps field keys to section refs.
 */
import { PROPOSAL_SECTIONS } from './proposalSections.js'
import { PROPOSAL_SUBSTEPS } from './proposalSubsteps.js'

/** Every section ref with its number, title and substep, built from PROPOSAL_SUBSTEPS. */
export const SECTION_NAVIGATION = (() => {
  const navigation = {}
  let sectionIndex = 0
  PROPOSAL_SUBSTEPS.forEach((substep, substepIndex) => {
    substep.sections.forEach((ref) => {
      const section = PROPOSAL_SECTIONS[sectionIndex]
      if (section) {
        navigation[ref] = {
          ref,
          number: section.key,
          title: section.label,
          substep: substepIndex + 1,
        }
      }
      sectionIndex += 1
    })
  })
  return navigation
})()

/** The navigation record of one section ref, or null. */
export function sectionNavigation(ref) {
  return SECTION_NAVIGATION[ref] || null
}

/**
 * Groups validator `{ field, message }` errors by their field's section, preserving
 * validation order. Unmapped fields are kept under a fallback group, never hidden.
 *
 * @param {{field: string, message: string}[]} errors
 * @param {Record<string, string>} sectionRefs field -> section ref
 * @returns {{ref: string, number: string, title: string, substep: number|null, errors: object[]}[]}
 */
export function groupErrorsBySection(errors, sectionRefs) {
  const groups = []
  const byRef = new Map()

  for (const entry of Array.isArray(errors) ? errors : []) {
    const ref = sectionRefs?.[entry?.field] || ''
    const navigation = sectionNavigation(ref)
    const key = navigation?.ref || 'unknown'
    let group = byRef.get(key)
    if (!group) {
      group = {
        ref: navigation?.ref || '',
        number: navigation?.number || '',
        title: navigation?.title || 'Other required information',
        substep: navigation?.substep ?? null,
        errors: [],
      }
      byRef.set(key, group)
      groups.push(group)
    }
    group.errors.push(entry)
  }

  return groups
}
