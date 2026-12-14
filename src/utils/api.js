import axios from 'axios'

/**
 * The one HTTP client every view uses. Base URL comes from `VITE_API_BASE_URL` (default
 * `http://localhost:8081`) so deployments behind a load balancer/gateway work. The 30s
 * timeout keeps overloaded/unreachable requests from hanging the UI indefinitely.
 */
export const API_BASE_URL = import.meta.env?.VITE_API_BASE_URL ?? 'http://localhost:8081'

export const API_TIMEOUT_MS = Number(import.meta.env?.VITE_API_TIMEOUT_MS ?? 30000)

const api = axios.create({
  baseURL: API_BASE_URL,
  timeout: API_TIMEOUT_MS,
})

api.interceptors.request.use(
  (config) => {
    const stored = localStorage.getItem('user_data')
    if (stored) {
      try {
        const user = JSON.parse(atob(stored))
        if (user && user.token) {
          if (!config.headers) {
             config.headers = {}
          }
          if (typeof config.headers.set === 'function') {
            config.headers.set('Authorization', `Bearer ${user.token}`)
          } else {
            config.headers['Authorization'] = `Bearer ${user.token}`
          }
        }
      } catch (e) {
        console.error('Error parsing user data for API auth', e)
      }
    }
    return config
  },
  (error) => {
    return Promise.reject(error)
  }
)

/**
 * A 401 on a request that carried a token means the server no longer accepts it
 * (signed out elsewhere, password changed, or removed). Drop the stored session and
 * reload so the router guard sends this tab to /login. Refused sign-in also answers
 * 401 and is excluded: it must show as wrong credentials, not session expiry.
 */
api.interceptors.response.use(
  (response) => response,
  (error) => {
    const status = error?.response?.status
    const config = error?.config
    const headers = config?.headers
    const authorization = headers
      ? (typeof headers.get === 'function' ? headers.get('Authorization') : headers.Authorization)
      : null
    const url = typeof config?.url === 'string' ? config.url : ''
    // Signing in answers 401 for wrong credentials; signing out can answer 401 when
    // the token was already revoked. Neither means "this session just ended".
    const isAuthEndpoint = url.includes('/api/users/login')
      || url.includes('/api/users/google-login')
      || url.includes('/api/users/logout')

    if (status === 401 && authorization && !isAuthEndpoint) {
      localStorage.removeItem('user_data')
      if (typeof window !== 'undefined' && typeof window.location?.reload === 'function') {
        window.location.reload()
      }
    }

    return Promise.reject(error)
  }
)

export default api

