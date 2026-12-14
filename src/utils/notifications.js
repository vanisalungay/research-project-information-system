/**
 * Pure notification rules shared by the header bell and sidebar badge, mirroring
 * `!notification.isRead` used by the notification pages.
 */

/** True when a notification has not been read yet. */
export function isUnreadNotification(notification) {
  if (!notification || typeof notification !== 'object') return false
  // The API serialises the flag as `isRead`; a couple of older screens read `read`.
  const read = notification.isRead ?? notification.read
  return !read
}

/** How many of the given notifications are unread (0 for a missing/invalid list). */
export function unreadCountOf(notifications) {
  return (Array.isArray(notifications) ? notifications : []).filter(isUnreadNotification).length
}

/**
 * The count as it is shown in a small badge: everything above 99 is capped, so a long
 * number can never break the row it sits in.
 */
export function unreadBadgeLabel(count) {
  const value = Number.isFinite(Number(count)) ? Math.max(0, Math.trunc(Number(count))) : 0
  if (value === 0) return ''
  return value > 99 ? '99+' : String(value)
}

/**
 * The most recent notifications (newest first, as the API returns them). Invalid lists
 * yield an empty preview; a non-positive limit returns nothing rather than the whole list.
 */
export function recentNotifications(notifications, limit = 5) {
  const list = Array.isArray(notifications) ? notifications : []
  const size = Number.isFinite(Number(limit)) && Number(limit) > 0 ? Math.trunc(Number(limit)) : 0
  return list.slice(0, size)
}
