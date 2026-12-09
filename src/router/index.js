import ActivityLog from '@/views/Admin/ActivityLog.vue'
import DeanRoleManagement from '@/views/Admin/DeanRoleManagement.vue'
import { createRouter, createWebHistory } from 'vue-router'
import ChangePassword from '@/views/Auth/ChangePassword.vue'
import { UserRole, useUserDataStore } from '../stores/userData'

import DefaultLayout from '../layouts/DefaultLayout.vue'
import NoNavLayout from '../layouts/NoNavLayout.vue'

import Dashboard from '../views/Dashboard/Index.vue'
import NotificationPage from '../views/Notifications/NotificationPage.vue'

/* Auth */
import Login from '../views/Auth/Login.vue'
import ForgotPassword from '../views/Auth/ForgotPassword.vue'
import CreateAccount from '../views/Auth/CreateAccount.vue'
import ProponentLogin from '../views/Auth/ProponentLogin.vue'
import ProponentRegister from '../views/Auth/ProponentRegister.vue'
import ProponentForgotPassword from '../views/Auth/ProponentForgotPassword.vue'

/* Shared */
import About from '../views/Shared/About.vue'
import BackendTest from '../views/Shared/BackendTest.vue'
import FundViewProp from '../views/Shared/FundViewProp.vue'
import ProfileSettings from '../views/Shared/ProfileSettings.vue'
import ProfileInformation from '../views/Shared/ProfileInformation.vue'

/* Admin */
import UserAccounts from '@/views/Admin/UserAccounts.vue'
import CreateUserModal from '@/views/Admin/CreateUserModal.vue'
import ProposalAnnouncements from '@/views/Admin/ProposalAnnouncements.vue'
import PriorityAgendas from '@/views/Admin/PriorityAgendas.vue'

/* OVCRIGE */
import OvcReviewProposal from '../views/Ovc/OvcReviewProposal.vue'
import OvcSubmittedProposal from '../views/Ovc/OvcSubmittedProposal.vue'
import OvcAssignReviewer from '../views/Ovc/OvcAssignReviewer.vue'
import OvcReturn4Revision from '../views/Ovc/OvcReturn4Revision.vue'

/* RPS */
import RpsAdminDashboard from '@/views/Dashboard/RpsAdminDashboard.vue'
import RpsStaffDashboard from '@/views/Dashboard/RpsStaffDashboard.vue'
import RpsAdminVerification from '@/views/Rps/RpsAdminVerification.vue'
import RpsEndPro from '@/views/Rps/RpsEndPro.vue'
import RpsReturn4Rev from '@/views/Rps/RpsReturn4Rev.vue'
import RpsSubmittedProposals from '@/views/Rps/RpsSubmittedProposals.vue'
import RpsEndorsedPro from '@/views/Rps/RpsEndorsedPro.vue'
import RpsProposalDetails from '../views/Rps/RpsProposalDetails.vue'
import RpsNotificationDetails from '../views/Notifications/RpsNotificationDetails.vue'
import RpsProposalReview from '../views/Rps/RpsProposalReview.vue'
import RpsBudgetProcessing from '../views/Rps/RpsBudgetProcessing.vue'
import RpsBudgetRelease from '../views/Rps/RpsBudgetRelease.vue'
import RpsProposalMonitoringDetails from '../views/Rps/RpsProposalMonitoringDetails.vue'
import RpsProposalMonitoring from '@/views/Rps/RpsProposalMonitoring.vue'
import RpsRevisionRequests from '@/views/Rps/RpsRevisionRequests.vue'
import RpsForwardRevision from '@/views/Rps/RpsForwardRevision.vue'

/* OVCAF */
import OvcafDashboard from '../views/Dashboard/OvcafDashboard.vue'
import OvcafProposalInbox from '../views/Ovcaf/OvcafProposalInbox.vue'
import OvcafQuarterlyReports from '../views/Ovcaf/OvcafQuarterlyReports.vue'
import OvcafProposalDetails from '../views/Ovcaf/OvcafProposalDetails.vue'
import OvcafFinancialValidation from '../views/Ovcaf/OvcafFinancialValidation.vue'

/* OC */
import OCDashboard from '../views/Dashboard/OCDashboard.vue'
import OCFinalApproval from '../views/Oc/OCFinalApproval.vue'
import OcProposalList from '../views/Oc/OcProposalList.vue'
import OcDetailedProposal from '../views/Oc/OcDetailedProposal.vue'

/* REC */
import RecDashboard from '../views/Dashboard/RecDashboard.vue'
import RecAssignedProposal from '../views/Rec/RecAssignedProposal.vue'
import RecReviewForm from '../views/Rec/RecReviewForm.vue'
import RecMeetingDetails from '../views/Rec/RecMeetingDetails.vue'
import RecRejectProposal from '../views/Rec/RecRejectProposal.vue'
import RecReturn4Revision from '../views/Rec/RecReturn4Revision.vue'
import RecDetailedProp from '../views/Rec/RecDetailedProp.vue'

/* PROPONENT */
import ProponentDashboard from '../views/Dashboard/ProponentDashboard.vue'
import ProponentCalls from '../views/Proponent/ProponentCalls.vue'
import ProponentRevision from '@/views/Proponent/ProponentRevision.vue'
import ProponentProposals from '@/views/Proponent/ProponentProposals.vue'
import ProponentEvalCriteria from '@/views/Proponent/ProponentEvalCriteria.vue'
import ProponentFeedback from '@/views/Proponent/ProponentFeedback.vue'
import ProponentSubmitRev from '@/views/Proponent/ProponentSubmitRev.vue'
import ProponentPropDetails from '../views/Proponent/ProponentPropDetails.vue'
import ProponentDetiailedProp from '../views/Proponent/ProponentDetiailedProp.vue'
import ProponentAnnouncementDetails from '@/views/Proponent/ProponentAnnouncementDetails.vue'
import ProponentProposalMonitoring from '@/views/Proponent/ProponentProposalMonitoring.vue'
import ProponentQuarterlyReports from '@/views/Proponent/ProponentQuarterlyReports.vue'
import ProponentQuarterlyReportForm from '@/views/Proponent/ProponentQuarterlyReportForm.vue'
/* The Request for Endorsement form is no longer a route: it is a section of the
   consolidated ProponentEndorsements page, which imports it directly. */
import ProponentEndorsements from '@/views/Proponent/ProponentEndorsements.vue'
import ProponentEndorsementDetails from '@/views/Proponent/ProponentEndorsementDetails.vue'
import QuarterlyReportsMaster from '@/components/QuarterlyReportsMaster.vue'

/* DEAN / DEPARTMENT CHAIR */
import DeanDashboard from '../views/Dashboard/DeanDashboard.vue'
import DeanEndorsementRequests from '@/views/Dean/DeanEndorsementRequests.vue'
import DeanEndorsementReview from '@/views/Dean/DeanEndorsementReview.vue'

const routes = [
  {
    path: '/',
    component: DefaultLayout,
    meta: { requiresAuth: true },
    children: [
      { path: 'notifications', component: NotificationPage },
      { path: 'change-password', name: 'ChangePassword', component: ChangePassword },
      { path: 'home', component: Dashboard },
      { path: 'manage-profile', component: ProfileSettings },
      { path: 'profile-info', component: ProfileInformation },
      // The old placeholder page had no save handler. Profile Settings is the one
      // place notification preferences are actually persisted.
      { path: 'manage-notifications', redirect: '/manage-profile' },

      { path: '/user-accounts', name: 'UserAccounts', component: UserAccounts },
      { path: '/dean-role-management', name: 'DeanRoleManagement', component: DeanRoleManagement },
      { path: '/create-user-modal', name: 'CreateUserModal', component: CreateUserModal },
      { path: '/proposal-announcements', name: 'ProposalAnnouncements', component: ProposalAnnouncements },
      { path: '/priority-agendas', name: 'PriorityAgendas', component: PriorityAgendas },
      { path: '/activity-log', name: 'ActivityLog', component: ActivityLog },

      // ================= RPS =================
      { path: 'proposal/:id', name: 'ProposalDetails', component: RpsProposalDetails },
      { path: 'notification/:id', name: 'NotificationDetails', component: RpsNotificationDetails },
      { path: 'proposal/:id/review', name: 'ProposalReview', component: RpsProposalReview },
      // Kept as a route for old links/bookmarks; it renders the same canonical proposal
      // details page (and therefore the same header and history) as every other entry.
      { path: 'review-viewer/:id', name: 'ReviewResultViewer', component: RpsProposalDetails },

      { path: 'budget-processing', name: 'BudgetProcessing', component: RpsBudgetProcessing },
      { path: 'budgetrelease', name: 'BudgetRelease', component: RpsBudgetRelease },

      {
        path: 'proposal-monitoring-details/:id',
        name: 'RpsProposalMonitoringDetails',
        component: RpsProposalMonitoringDetails
      },

      { path: 'rps-proposal-monitoring', component: RpsProposalMonitoring },

      { path: 'rpsadmin-ver', component: RpsAdminVerification },
      { path: 'rpsadmin-dash', component: RpsAdminDashboard },
      { path: 'rpsadmin-notif', component: NotificationPage },

      { path: 'rpsstaff-dash', component: RpsStaffDashboard },
      { path: 'rpsstaff-notification', component: NotificationPage },

      { path: 'rps-endorse', component: RpsEndPro },
      { path: 'rps-return4rev', component: RpsReturn4Rev },
      { path: 'rps-subproposal', component: RpsSubmittedProposals },
      { path: 'rpsendorsed-prop', component: RpsEndorsedPro },
      { path: 'rps-revision-requests', name: 'RpsRevisionRequests', component: RpsRevisionRequests },
      { path: 'rps-forward-revision/:id', name: 'RpsForwardRevision', component: RpsForwardRevision },
      { path: 'rps-quarterly-reports', name: 'RpsQuarterlyReports', component: QuarterlyReportsMaster },

      { path: 'fundviewprop', component: FundViewProp },

      // ================= OVCAF =================
      { path: 'ovcaf-dash', component: OvcafDashboard },
      { path: 'ovcaf/validate/:id?', name: 'OvcafValidate', component: OvcafFinancialValidation },
      { path: 'ovcaf-notification', component: NotificationPage },
      { path: 'ovcaf/proposals', name: 'OvcafProposals', component: OvcafProposalInbox },
      { path: 'ovcaf/proposals/:id', component: OvcafProposalDetails },
      // The old destinations remain reachable for bookmarks and older links.
      { path: '/ovcaf/inbox', redirect: '/ovcaf/proposals' },
      { path: 'ovcaf/quarterly-reports', name: 'OvcafQuarterlyReports', component: OvcafQuarterlyReports },
      { path: '/ovcaf/reports', redirect: '/ovcaf/quarterly-reports' },
      { path: 'ovcaf-validate', redirect: '/ovcaf/proposals' },

      // ================= OVCRIGE =================
      { path: 'review-prop', component: OvcReviewProposal },
      { path: 'review-prop/:id', name: 'OvcReviewProposal', component: OvcReviewProposal },
      { path: 'submit-proposals', component: OvcSubmittedProposal },
      // The sidebar's "Endorsed Proposals" page is the same complete RPS-endorsed
      // pipeline list as the dashboard's View All: the old OC-only page is gone.
      { path: 'endorsed-proposals', component: OvcSubmittedProposal },
      { path: 'ovc-quarterly-reports', name: 'OvcQuarterlyReports', component: QuarterlyReportsMaster },
      { path: 'assign-reviewer', component: OvcAssignReviewer },
      { path: 'assign-reviewer/:id', name: 'OvcAssignReviewer', component: OvcAssignReviewer },
      { path: 'notifications', component: NotificationPage },
      { path: 'return4-revision', component: OvcReturn4Revision },
      { path: 'return4-revision/:id', name: 'OvcReturn4Revision', component: OvcReturn4Revision },

      // ================= REC =================
      { path: 'rec-dash', component: RecDashboard },
      { path: 'assigned-proposals', component: RecAssignedProposal },
      { path: 'review-form', component: RecReviewForm },
      { path: 'review-form/:id', name: 'RecReviewForm', component: RecReviewForm },
      { path: 'meeting-details', component: RecMeetingDetails },
      { path: 'meeting-details/:id', name: 'RecMeetingDetails', component: RecMeetingDetails },
      { path: 'reject-proposal', name: 'RecRejectProposal', component: RecRejectProposal },
      { path: 'reject-proposal/:id', name: 'RecRejectProposalWithId', component: RecRejectProposal },
      { path: 'return-proposals', name: 'RecReturn4Revision', component: RecReturn4Revision },
      { path: 'return-proposals/:id', name: 'RecReturn4RevisionWithId', component: RecReturn4Revision },
      { path: 'rec-notif', component: NotificationPage },
      { path: 'rec-prop', component: RecDetailedProp },
      // ================= PROPONENT =================

      // ================= PROPONENT =================
      { path: 'proponent-dashboard', component: ProponentDashboard },
      {
        path: 'proponent-calls',
        name: 'ProponentCalls',
        component: ProponentCalls,
      },
      { path: 'proponent-notification', component: NotificationPage },
      {
        path: 'proponent-announcement/:id',
        name: 'ProponentAnnouncementDetails',
        component: ProponentAnnouncementDetails,
      },
      { path: 'proposals', component: ProponentProposals },
      {
        // The whole endorsement workflow is one page with three sections: raising a
        // Request for Endorsement, tracking the submitted requests and opening the
        // official letters the Dean has issued (see ProponentEndorsements.vue).
        path: 'endorsements',
        name: 'ProponentEndorsements',
        component: ProponentEndorsements,
      },
      {
        path: 'endorsements/:id',
        name: 'ProponentEndorsementDetails',
        component: ProponentEndorsementDetails,
      },
      // The two URLs that used to be separate pages stay alive as redirects: they are in
      // bookmarks, in the browser history and in messages already sent, and each one now
      // opens the section of the consolidated page that replaced it.
      {
        path: 'request-endorsement',
        redirect: { path: '/endorsements', query: { tab: 'new' } },
      },
      {
        path: 'certifications',
        redirect: { path: '/endorsements', query: { tab: 'certifications' } },
      },
      { path: 'revisions', component: ProponentRevision },
      { path: 'evalCriteria', component: ProponentEvalCriteria },
      { path: 'proponent-feedback', component: ProponentFeedback },
      { path: 'submit-revision/:id?', component: ProponentSubmitRev },
      {
        path: 'proponent-prop-details/:id?',
        name: 'ProponentPropDetails',
        component: ProponentPropDetails,
      },
      {
        path: 'detailed-proposal',
        name: 'ProponentDetiailedProp',
        component: ProponentDetiailedProp
      },
      {
        path: 'proponent-proposal-monitoring',
        name: 'ProponentProposalMonitoring',
        component: ProponentProposalMonitoring
      },
      {
        path: 'quarterly-reports/:proposalId',
        name: 'ProponentQuarterlyReports',
        component: ProponentQuarterlyReports
      },
      {
        path: 'quarterly-reports/:proposalId/new',
        name: 'ProponentQuarterlyReportNew',
        component: ProponentQuarterlyReportForm
      },
      {
        path: 'quarterly-reports/:proposalId/edit/:reportId',
        name: 'ProponentQuarterlyReportEdit',
        component: ProponentQuarterlyReportForm
      },

      // ================= CHANCELLOR =================
      { path: 'oc-dashboard', component: OCDashboard },
      { path: 'oc-notification', component: NotificationPage },
      { path: 'oc-detailed', component: OcDetailedProposal },
      // Each dashboard section's "View all" has its own route and its own status set.
      {
        path: 'oc/proposals/final-approval',
        name: 'OCFinalApprovalList',
        component: OcProposalList,
        props: { category: 'final-approval' },
      },
      {
        path: 'oc/proposals/approved',
        name: 'OCApprovedList',
        component: OcProposalList,
        props: { category: 'approved' },
      },
      // Old bookmark target: the section never meant "forwarded to OVCAF", so the
      // link was renamed when the workflow was corrected.
      { path: 'oc/proposals/budget-forwarded', redirect: (to) => ({ path: '/oc/proposals/approved', query: to.query }) },
      { path: 'oc/final-approval/:id', name: 'OCFinalApproval', component: OCFinalApproval },

      // ================= DEAN / DEPARTMENT CHAIR =================
      { path: 'dean-dashboard', name: 'DeanDashboard', component: DeanDashboard },
      { path: 'dean-requests', name: 'DeanEndorsementRequests', component: DeanEndorsementRequests },
      {
        path: 'dean-requests/:id',
        name: 'DeanEndorsementReview',
        component: DeanEndorsementReview,
      },
      { path: 'dean-notification', component: NotificationPage },
    ],
  },

  {
    path: '/',
    component: NoNavLayout,
    meta: { public: true },
    children: [
      { path: 'login', component: Login },
      { path: 'about', component: About },
      { path: 'create-account', component: CreateAccount },
      { path: 'register', component: ForgotPassword },

      { path: 'test-backend', component: BackendTest },
    ],
  },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
})

router.beforeEach((to, from, next) => {
  const userStore = useUserDataStore()
  userStore.hydrate()

  if (to.matched.some(record => record.meta.public)) {
    return next()
  }

  if (to.matched.some(record => record.meta.requiresAuth)) {
    if (!userStore.isLoggedIn) {
      return next('/login')
    }
  }

  // An account that still holds an administrator-issued temporary password may only be on the
  // change-password page: every other route bounces back there, including on a refresh. The
  // backend refuses its other API calls as well, so this guard is never the boundary.
  if (userStore.isLoggedIn && userStore.user?.mustChangePassword && to.path !== '/change-password') {
    return next('/change-password')
  }

  next()
})

/**
 * Routes that only specific roles may open. The guard is a convenience - it keeps a
 * signed-in user from landing on a page that is not theirs - and never a security
 * boundary: every endpoint behind these pages re-checks the caller's role, the
 * ownership of the record and the Dean's authorized scope on the backend.
 */
const ROLE_ONLY_ROUTES = [
  {
    match: (path) =>
      path.startsWith('/dean-dashboard') || path.startsWith('/dean-requests'),
    roles: [UserRole.DEAN, UserRole.RPS_ADMIN],
  },
  {
    // The Priority Agenda master data belongs to the administrator. It was transferred from
    // ORPS Staff, and this guard is what stops an ORPS Staff account reaching the page by
    // typing its URL - the sidebar item alone would never be enough.
    match: (path) => path.startsWith('/priority-agendas'),
    roles: [UserRole.RPS_ADMIN],
  },
  {
    // The Activity Log is the administrator's own history. The endpoint re-checks both the
    // role and the ownership of every entry, so this guard is only a convenience.
    match: (path) => path.startsWith('/activity-log'),
    roles: [UserRole.RPS_ADMIN],
  },
  {
    // The Dean role has its own page. The endpoints behind it re-check the caller, so
    // this guard is only a convenience that keeps the page off another role's screen.
    match: (path) => path.startsWith('/dean-role-management'),
    roles: [UserRole.RPS_ADMIN],
  },
  {
    // The consolidated endorsement page and its detail route. The two URLs that are now
    // redirects are listed too: they still belong to the Proponent, so a redirect can
    // never be used to reach that page from another role.
    match: (path) =>
      path.startsWith('/request-endorsement') ||
      path.startsWith('/endorsements') ||
      path.startsWith('/certifications'),
    roles: [UserRole.PROPONENT],
  },
]

router.beforeEach((to, from, next) => {
  const restricted = ROLE_ONLY_ROUTES.find((rule) => rule.match(to.path))
  if (restricted && !restricted.roles.includes(useUserDataStore().user?.role)) {
    // Send the user to the dashboard their own role owns instead of a blank page.
    return next('/home')
  }
  next()
})

export default router