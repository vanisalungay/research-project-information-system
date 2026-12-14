/**
 * Implementing college/department values. Must match the Create Proposal form
 * (ProponentSubmitProp.vue, section 01) so an endorsement request routes to the
 * authorized Dean; keep both lists in sync when adding a college.
 */
export const RPIS_COLLEGES = [
  'College of Fisheries and Marine Sciences (CFMS)',
  'College of Environment and Life Sciences (CELS)',
  'College of Education and Social Sciences (CESS)',
  'College of Business and Information Technology (CBIT)',
  'Integrated Development School (IDS)',
]

/** True when the given value is one of the official colleges. */
export function isKnownCollege(value) {
  return RPIS_COLLEGES.includes(String(value ?? '').trim())
}
