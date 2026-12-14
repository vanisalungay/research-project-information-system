/**
 * Ordering for the Submission & Revision History: revisionDate, then submissionDate,
 * then createdAt as a legacy fallback only. Newest first; ties fall back to version
 * number then id descending (deterministic); missing/unparseable timestamps sort last.
 */

export function versionEventTimestamp(version) {
  const raw = version?.revisionDate || version?.submissionDate || version?.createdAt
  if (!raw) return null
  const time = new Date(raw).getTime()
  return Number.isNaN(time) ? null : time
}

function numericDesc(a, b) {
  return (Number(b) || 0) - (Number(a) || 0)
}

/** A new array, newest submission/revision event first. The source is never mutated. */
export function sortVersionsNewestFirst(versions) {
  const list = Array.isArray(versions) ? [...versions] : []
  return list.sort((a, b) => {
    const timeA = versionEventTimestamp(a)
    const timeB = versionEventTimestamp(b)
    if (timeA === null && timeB === null) {
      return numericDesc(a?.versionNumber, b?.versionNumber) || numericDesc(a?.id, b?.id)
    }
    if (timeA === null) return 1
    if (timeB === null) return -1
    if (timeA !== timeB) return timeB - timeA
    return numericDesc(a?.versionNumber, b?.versionNumber) || numericDesc(a?.id, b?.id)
  })
}
