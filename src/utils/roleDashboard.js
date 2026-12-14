/**
 * Dashboard each role lands on after sign-in, shared by the login and change-password
 * pages so both send the user to the same place.
 */
export const ROLE_DASHBOARDS = {
  PROPONENT: '/proponent-dashboard',
  RPS_ADMIN: '/rpsadmin-dash',
  RPS_STAFF: '/rpsstaff-dash',
  DEAN: '/dean-dashboard',
  OVCRIGE: '/home',
  OVCAF: '/ovcaf-dash',
  REC: '/rec-dash',
  OC: '/oc-dashboard',
}

/** The dashboard path for a role, or the shared home when the role is unknown. */
export function dashboardForRole(role) {
  return ROLE_DASHBOARDS[role] || '/home'
}