import { ref, computed } from 'vue'
import { defineStore } from 'pinia'
import api from '@/utils/api'
import { normalizeEmailInput } from '@/utils/institutionalEmail'

export const UserRole = {
  PROPONENT: 'PROPONENT',
  RPS_ADMIN: 'RPS_ADMIN',
  RPS_STAFF: 'RPS_STAFF',
  // Dean / Department Chair: an independent role, not part of RPS. It is created or
  // assigned by an RPS administrator (Dean accounts) and authenticates through this
  // same login. It is deliberately not a privileged role: a Dean only reaches the
  // endorsement requests inside their authorized college.
  DEAN: 'DEAN',
  OVCRIGE: 'OVCRIGE',
  OVCAF: 'OVCAF',
  REC: 'REC',
  OC: 'OC',
}

const STORAGE_KEY = 'user_data'

/* Extracts the readable reason from an axios failure: the backend sends a plain
   string for refused logins and an object with `message` or `error` otherwise.
   Passing the raw object to `new Error(...)` would show "[object Object]". */
function loginErrorMessage(error, fallback) {
  const body = error?.response?.data
  if (typeof body === 'string' && body.trim() !== '') return body
  if (body && typeof body === 'object') {
    if (typeof body.message === 'string' && body.message.trim() !== '') return body.message
    if (typeof body.error === 'string' && body.error.trim() !== '') return body.error
  }
  return fallback
}

export const useUserDataStore = defineStore('userData', () => {
  const user = ref(null)
  const isLoading = ref(false)

  const isLoggedIn = computed(() => !!user.value)
  const displayName = computed(() => user.value?.name ?? 'Guest')

  function persist(payload) {
    if (payload) {
      localStorage.setItem(STORAGE_KEY, btoa(JSON.stringify(payload)))
    } else {
      localStorage.removeItem(STORAGE_KEY)
    }
  }

  function hydrate() {
    const stored = localStorage.getItem(STORAGE_KEY)
    if (stored) {
      user.value = JSON.parse(atob(stored))
    }
  }

  function setUser(payload) {
    user.value = payload
    persist(payload)
  }

  function clearUser() {
    user.value = null
    persist(null)
  }

  /* Authenticates against the backend, the only way in. There is deliberately no
     local/offline fallback account: every account comes from the backend, and an
     unreachable server is reported as such.
     @returns {Promise<boolean>} true when the backend accepted the credentials
     @throws {Error} backend refusal reason or unreachable-server error */
  async function login(email, password, role) {
    isLoading.value = true
    try {
      // The address is sent in its normalized form and the role in the one spelling the
      // backend compares, so a typed and a pasted sign-in are the same request.
      const response = await api.post('/api/users/login', {
        email: normalizeEmailInput(email),
        password,
        role: String(role ?? '').trim().toUpperCase(),
      })

      if (response.data) {
        setUser(response.data)
        return true
      }

      return false
    } catch (error) {
      // A response from the backend (401/403/...) carries the real reason.
      if (error.response) {
        throw new Error(loginErrorMessage(error, 'Invalid email, password, or role.'))
      }

      // No response at all: the server is unreachable. This is reported instead of
      // being masked by a local fallback account.
      throw new Error(
        'Cannot reach the RPIS server. Please check your connection and try again.',
      )
    } finally {
      isLoading.value = false
    }
  }

  async function googleLogin(token, role) {
    try {
      isLoading.value = true
      const response = await api.post(
        '/api/users/google-login',
        {
          token,
          role: String(role ?? '').trim().toUpperCase(),
        }
      )

      if (response.data) {
        setUser(response.data)
        return true
      }

      return false
    } catch (error) {
      console.error(error)
      throw new Error(loginErrorMessage(error, 'Google login failed.'))
    } finally {
      isLoading.value = false
    }
  }

  /* Discards the local session immediately so the UI signs out without waiting for
     the network. The captured token is sent explicitly so the server increments the
     account's token version and invalidates it everywhere; clearing localStorage
     alone would leave a copy that still authenticated until it expired. A failed
     revocation is logged and ignored.
     @returns {Promise<void>} resolves when the revocation attempt has settled */
  function logout() {
    const token = user.value?.token
    clearUser()
    if (!token) {
      return Promise.resolve()
    }
    return api.post('/api/users/logout', null, {
      // The stored session is gone, so the API client has nothing to attach; send
      // the captured token explicitly.
      headers: { Authorization: `Bearer ${token}` },
    }).catch((error) => {
      console.error(
        'Could not revoke the session on the server:',
        error?.response?.status ?? error?.message,
      )
    })
  }

  return {
    user,
    isLoading,
    isLoggedIn,
    displayName,
    hydrate,
    setUser,
    clearUser,
    login,
    googleLogin,
    logout,
  }
})

