/** Shared readable timestamp format, e.g. "Oct 29, 2026, 4:12 AM". */

/**
 * A stored timestamp as a readable local date and time. Unusable values are returned
 * unchanged (never "Invalid Date") and missing ones as ''.
 */
export function formatTimestamp(value) {
  const text = String(value ?? '').trim()
  if (!text) return ''
  const date = new Date(text)
  if (Number.isNaN(date.getTime())) return text
  return date.toLocaleString('en-US', {
    month: 'short',
    day: 'numeric',
    year: 'numeric',
    hour: 'numeric',
    minute: '2-digit',
  })
}
