/**
 * Session helpers. The authenticated user is persisted (btoa-encoded JSON) under
 * `user_data` by the Pinia user store, so pages can verify response ownership and a
 * previous account's records never linger after switching users.
 */

/** Id of the currently authenticated user, or null when not logged in. */
export function currentUserId() {
  const stored = localStorage.getItem('user_data')
  if (!stored) return null
  try {
    return JSON.parse(atob(stored))?.id ?? null
  } catch {
    return null
  }
}
