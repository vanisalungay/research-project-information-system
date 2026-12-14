/**
 * Dean / Department Chair endorsement workflow: the Request for Endorsement, the
 * Dean's decision, and the issued endorsement letter filed under Certifications.
 * Presentation rules and client-side validation live here; the backend re-checks
 * ownership, Dean scope, status and letter template on every call.
 */
import api from './api.js'
import {
  CREATE_NEW_PROGRAM_TITLE,
  MAX_PROGRAM_TITLE_LENGTH,
  isCreatingProgramTitle,
} from './programTitleOptions.js'
import { formatPersonName } from './personName.js'
import { fundingProgramDisplayName } from './fundingProgram.js'
import { formatTimestamp } from './timestamps.js'
import { statusTone } from './statusTone.js'
import { statusLabel } from './statusLabel.js'
import { ENDORSEMENT_STATUS_LABELS } from './statusCatalog.js'

export { ENDORSEMENT_STATUS_LABELS }

/** Base path of the endorsement endpoints. */
export const ENDORSEMENTS_ENDPOINT = '/api/endorsements'

/** Base path of the Proponent's certification documents. */
export const CERTIFICATIONS_ENDPOINT = '/api/certifications'

/** Business states of an endorsement request. */
export const ENDORSEMENT_STATUS = {
  PENDING: 'PENDING',
  APPROVED: 'APPROVED',
  REJECTED: 'REJECTED',
}

/** Short explanation of each state. */
export const ENDORSEMENT_STATUS_DESCRIPTIONS = {
  [ENDORSEMENT_STATUS.PENDING]: 'Waiting for the authorized Dean to review the request.',
  [ENDORSEMENT_STATUS.APPROVED]:
    'Endorsed. The official endorsement letter has been issued and is in Certifications.',
  [ENDORSEMENT_STATUS.REJECTED]: 'Not endorsed. The Dean recorded a reason for the decision.',
}

/** The document type an issued endorsement letter is filed under. */
export const DOCUMENT_TYPE_ENDORSEMENT_LETTER = 'ENDORSEMENT_LETTER'

/** Label of a certification document type. */
export function documentTypeLabel(documentType) {
  return documentType === DOCUMENT_TYPE_ENDORSEMENT_LETTER ? 'Endorsement Letter' : 'Document'
}

/** Normalized status of a request ('' when there is none). */
export function normalizeEndorsementStatus(status) {
  return String(status ?? '')
    .trim()
    .toUpperCase()
}

/** Label of a request's state. */
export function endorsementStatusLabel(status) {
  const normalized = normalizeEndorsementStatus(status)
  return ENDORSEMENT_STATUS_LABELS[normalized] || statusLabel(normalized) || 'Unknown'
}

/** Explanation of a request's state. */
export function endorsementStatusDescription(status) {
  return ENDORSEMENT_STATUS_DESCRIPTIONS[normalizeEndorsementStatus(status)] || ''
}

/** Tone class of a state, from the one shared mapping (utils/statusTone.js). */
export function endorsementStatusTone(status) {
  const normalized = normalizeEndorsementStatus(status)
  // Exactly three states; anything else is treated as pending. Approved is green,
  // rejected red, pending amber.
  if (normalized === ENDORSEMENT_STATUS.APPROVED) return statusTone(ENDORSEMENT_STATUS.APPROVED)
  if (normalized === ENDORSEMENT_STATUS.REJECTED) return statusTone(ENDORSEMENT_STATUS.REJECTED)
  return statusTone(ENDORSEMENT_STATUS.PENDING)
}

/** True while the Dean still has to decide. */
export function isPending(status) {
  return normalizeEndorsementStatus(status) === ENDORSEMENT_STATUS.PENDING
}

/** True once the official letter has been issued. */
export function isApproved(status) {
  return normalizeEndorsementStatus(status) === ENDORSEMENT_STATUS.APPROVED
}

/** True when the Dean rejected the request. */
export function isRejected(status) {
  return normalizeEndorsementStatus(status) === ENDORSEMENT_STATUS.REJECTED
}

/**
 * Dashboard counts per business state. An unknown status is counted in the total only.
 */
export function endorsementSummaryCounts(requests) {
  const list = Array.isArray(requests) ? requests : []
  const counts = { total: list.length, pending: 0, approved: 0, rejected: 0 }
  for (const request of list) {
    const status = normalizeEndorsementStatus(request?.status)
    if (status === ENDORSEMENT_STATUS.PENDING) counts.pending += 1
    else if (status === ENDORSEMENT_STATUS.APPROVED) counts.approved += 1
    else if (status === ENDORSEMENT_STATUS.REJECTED) counts.rejected += 1
  }
  return counts
}

/**
 * Count of requests with an issued letter. Only approved requests carry one; the
 * backend creates the letter and its Certifications entry in the approval transaction.
 */
export function issuedLetterCount(requests) {
  return (Array.isArray(requests) ? requests : []).filter(
    (request) => request?.hasLetter === true,
  ).length
}

/** Filter options of the Dean's request list. */
export const ENDORSEMENT_FILTERS = [
  { value: '', label: 'All requests' },
  { value: ENDORSEMENT_STATUS.PENDING, label: 'Pending' },
  { value: ENDORSEMENT_STATUS.APPROVED, label: 'Approved' },
  { value: ENDORSEMENT_STATUS.REJECTED, label: 'Rejected' },
]

/**
 * Case-insensitive search over reference number, proponent name/email and both titles.
 * Applied to the full result set before table slicing so search spans all pages.
 */
export function filterEndorsementRequests(requests, query) {
  const list = Array.isArray(requests) ? requests : []
  const needle = typeof query === 'string' ? query.trim().toLowerCase() : ''
  if (!needle) return list

  return list.filter((request) =>
    [
      request?.referenceNumber,
      request?.proponentName,
      request?.proponentEmail,
      request?.projectTitle,
      request?.programTitle,
    ].some((value) => typeof value === 'string' && value.toLowerCase().includes(needle)),
  )
}

/**
 * Sections of the consolidated My Endorsements page, in display order. Declared here
 * so the page, `?tab=` deep links and tests share ids and wording.
 */
export const ENDORSEMENT_TABS = [
  {
    id: 'requests',
    label: 'My Requests',
    description:
      'Every Request for Endorsement you have raised, with its current status and the official letter once your Dean has endorsed it.',
  },
  {
    id: 'new',
    label: 'Request Endorsement',
    description:
      'Ask your College Dean / Department Chair to endorse your project before you fill in the full proposal. Only the preliminary information below is needed at this stage.',
  },
  {
    id: 'certifications',
    label: 'Issued Certifications',
    description:
      'The official endorsement letters your Dean has issued. A letter is filed here automatically once a request is approved — you never upload it yourself.',
  },
]

/** The section the consolidated page opens on: the tracking list of requests. */
export const DEFAULT_ENDORSEMENT_TAB = 'requests'

/** Section for a `?tab=` value; missing/unknown/non-string falls back to the default. */
export function endorsementTabFromQuery(value) {
  const candidate = typeof value === 'string' ? value.trim() : ''
  return ENDORSEMENT_TABS.some((tab) => tab.id === candidate) ? candidate : DEFAULT_ENDORSEMENT_TAB
}

/** The section definition of an id, or the default one when the id is unknown. */
export function endorsementTab(value) {
  const id = endorsementTabFromQuery(value)
  return ENDORSEMENT_TABS.find((tab) => tab.id === id)
}

/**
 * Label of a funding program (call type) as reported by the backend. IFP is shown as
 * its complete name "Internally Funded Proposal"; the stored key stays "IFP".
 */
export function fundingProgramLabel(request) {
  return fundingProgramDisplayName(request?.fundingProgram, request?.fundingProgramLabel)
}

/** Why Approve is unavailable, or '' when available. The backend remains the authority. */
export function approveBlockedReason(request, { hasSignature = true } = {}) {
  if (!isPending(request?.status)) {
    return `This request is already ${endorsementStatusLabel(request?.status).toLowerCase()}.`
  }
  if (request?.letterTemplateAvailable === false) {
    return `No official endorsement letter is configured for ${fundingProgramLabel(request)} yet, so it cannot be endorsed.`
  }
  if (!hasSignature) {
    return 'Save your electronic signature in Manage Profile → Electronic Signature before approving: the official letter is signed with it.'
  }
  return ''
}

/** The suggested file name of an issued letter. */
export function suggestedLetterFileName(referenceNumber) {
  const reference = String(referenceNumber ?? '').trim()
  return reference ? `Endorsement-Letter-${reference}.pdf` : 'Endorsement-Letter.pdf'
}

/** A date (YYYY-MM-DD) as "Month D, YYYY"; '' when it is missing. */
export function formatEndorsementDate(value) {
  const text = String(value ?? '').trim()
  if (!text) return ''
  const date = new Date(`${text}T00:00:00`)
  if (Number.isNaN(date.getTime())) return text
  return date.toLocaleDateString('en-US', { month: 'long', day: 'numeric', year: 'numeric' })
}

/** A timestamp as a readable local date and time; '' when it is missing. */
export function formatEndorsementTimestamp(value) {
  // The format itself is the application's shared one (utils/timestamps.js), so an
  // endorsement timestamp and a notification timestamp read the same way.
  return formatTimestamp(value)
}

/** Today as YYYY-MM-DD, the default of the endorsement date field. */
export function todayISO() {
  const now = new Date()
  const month = String(now.getMonth() + 1).padStart(2, '0')
  const day = String(now.getDate()).padStart(2, '0')
  return `${now.getFullYear()}-${month}-${day}`
}

/** True when the given string is blank. */
function isBlank(value) {
  return !String(value ?? '').trim()
}

/** Maximum length of the Project Title; it matches the stored column. */
export const MAX_PROJECT_TITLE_LENGTH = 500

/**
 * Mirrors the backend validation; the backend re-validates and is the authority.
 * Program Title (optional, but required when creating a new one) and Project Title
 * (always required) are validated independently and cannot satisfy each other.
 */
export function validateEndorsementRequest(form = {}) {
  const errors = {}

  const programTitle = String(form.programTitle ?? '').trim()
  if (isCreatingProgramTitle(form.programTitleChoice) && programTitle === '') {
    errors.programTitle = 'Enter the new program title, or cancel to choose an existing one.'
  } else if (programTitle.length > MAX_PROGRAM_TITLE_LENGTH) {
    errors.programTitle = `The program title must be ${MAX_PROGRAM_TITLE_LENGTH} characters or fewer.`
  }

  const projectTitle = String(form.projectTitle ?? '').trim()
  if (projectTitle === '') {
    errors.projectTitle = 'The project title is required.'
  } else if (projectTitle.length > MAX_PROJECT_TITLE_LENGTH) {
    errors.projectTitle = `The project title must be ${MAX_PROJECT_TITLE_LENGTH} characters or fewer.`
  }

  if (isBlank(form.proposalAnnouncementId)) {
    errors.proposalAnnouncementId = 'Select the Call for Proposal being applied to.'
  }

  if (isBlank(form.college)) {
    errors.college = 'Select the implementing college/department.'
  }

  return errors
}

/** True when the payload passes the client-side validation. */
export function isEndorsementRequestValid(form = {}) {
  return Object.keys(validateEndorsementRequest(form)).length === 0
}

/**
 * Trimmed request payload. Program Title (omitted when empty) and Project Title travel
 * separately and are never substituted for each other. The deprecated `proposalTitle`
 * alias is still sent for older backend instances that validate only that field; the
 * current backend reads `projectTitle` first and both store the same column.
 */
export function buildEndorsementRequestPayload(form = {}) {
  const programTitle = String(form.programTitle ?? '').trim()
  const projectTitle = String(form.projectTitle ?? '').trim()
  return {
    // The sentinel that marks "create a new program title" is a control value, never a
    // title: only what the Proponent actually typed can be submitted.
    programTitle:
      programTitle === '' || isCreatingProgramTitle(programTitle) ? null : programTitle,
    projectTitle,
    // Deprecated alias of the project title: an API instance built before the two titles
    // were split validates this field, and the current API reads projectTitle first.
    proposalTitle: projectTitle,
    proposalAnnouncementId: form.proposalAnnouncementId ? Number(form.proposalAnnouncementId) : null,
    college: String(form.college ?? '').trim(),
    department: isBlank(form.department) ? null : String(form.department).trim(),
    researchSummary: isBlank(form.researchSummary) ? null : String(form.researchSummary).trim(),
    notes: isBlank(form.notes) ? null : String(form.notes).trim(),
  }
}

/**
 * Create Proposal prefill values (camelCase DTO keys read by `loadProposal`). The two
 * titles stay independent; legacy records carry their single title as `proposalTitle`.
 */
export function endorsementProposalPrefill(endorsement = {}) {
  const programTitle = String(endorsement?.programTitle ?? '').trim()
  const projectTitle = String(endorsement?.projectTitle ?? endorsement?.proposalTitle ?? '').trim()
  return {
    programTitle,
    projectTitle,
    college: String(endorsement?.college ?? '').trim(),
  }
}

/** Validation of the approval form: the endorsement details the Dean confirms. */
export function validateApproval(form = {}) {
  const errors = {}

  if (isBlank(form.endorserName)) {
    errors.endorserName = 'The full name of the endorser is required.'
  }
  if (isBlank(form.endorserDesignation)) {
    errors.endorserDesignation = 'The designation/title is required.'
  }
  if (isBlank(form.endorsementDate)) {
    errors.endorsementDate = 'The date of the endorsement is required.'
  }

  return errors
}

/** Validation of the rejection form: the reason is required. */
export function validateRejection(form = {}) {
  const errors = {}
  if (isBlank(form.rejectionReason)) {
    errors.rejectionReason = 'A reason is required to reject an endorsement request.'
  }
  return errors
}

/** The payload of an approval, trimmed and in the standard person-name format. */
export function buildApprovalPayload(form = {}) {
  return {
    endorserName: formatPersonName(String(form.endorserName ?? '').trim()),
    endorserDesignation: String(form.endorserDesignation ?? '').trim(),
    endorsementDate: String(form.endorsementDate ?? '').trim(),
  }
}

/** The payload of a rejection, trimmed. */
export function buildRejectionPayload(form = {}) {
  return { rejectionReason: String(form.rejectionReason ?? '').trim() }
}

// Calls use the shared axios client (bearer token); the backend resolves the caller
// from that token, so nothing here can act on another account's behalf.

/** Every request the authenticated caller may see (own, or Dean-scoped). */
export async function fetchEndorsementRequests({ status = '' } = {}) {
  const params = status ? { status } : {}
  const response = await api.get(ENDORSEMENTS_ENDPOINT, { params })
  return Array.isArray(response.data) ? response.data : []
}

/** One request. */
export async function fetchEndorsementRequest(id) {
  const response = await api.get(`${ENDORSEMENTS_ENDPOINT}/${id}`)
  return response.data
}

/** The audit trail of one request. */
export async function fetchEndorsementEvents(id) {
  const response = await api.get(`${ENDORSEMENTS_ENDPOINT}/${id}/events`)
  return Array.isArray(response.data) ? response.data : []
}

/**
 * Audit trail ordered newest first (API returns oldest first). Missing/unparseable
 * timestamps sort last; equal timestamps keep API order for stable refreshes.
 */
export function sortEndorsementEventsNewestFirst(events) {
  const list = Array.isArray(events) ? [...events] : []
  return list.sort((a, b) => {
    const timeA = Date.parse(a?.createdAt)
    const timeB = Date.parse(b?.createdAt)
    const validA = !Number.isNaN(timeA)
    const validB = !Number.isNaN(timeB)
    if (!validA && !validB) return 0
    if (!validA) return 1
    if (!validB) return -1
    return timeB - timeA
  })
}

/** Raises a Request for Endorsement. */
export async function createEndorsementRequest(payload) {
  const response = await api.post(ENDORSEMENTS_ENDPOINT, payload)
  return response.data
}

/** Approves a pending request and issues the official letter. */
export async function approveEndorsementRequest(id, payload) {
  const response = await api.put(`${ENDORSEMENTS_ENDPOINT}/${id}/approve`, payload)
  return response.data
}

/** Rejects a pending request. */
export async function rejectEndorsementRequest(id, payload) {
  const response = await api.put(`${ENDORSEMENTS_ENDPOINT}/${id}/reject`, payload)
  return response.data
}

/** Explicitly reissues an issued letter as a new version. */
export async function reissueEndorsementLetter(id, payload) {
  const response = await api.put(`${ENDORSEMENTS_ENDPOINT}/${id}/reissue`, payload)
  return response.data
}

/** Links an approved endorsement to the proposal the Proponent continued to. */
export async function linkEndorsementToProposal(id, proposalId) {
  const response = await api.put(`${ENDORSEMENTS_ENDPOINT}/${id}/proposal`, { proposalId })
  return response.data
}

/** The Proponent's certification documents. */
export async function fetchCertifications() {
  const response = await api.get(CERTIFICATIONS_ENDPOINT)
  return Array.isArray(response.data) ? response.data : []
}

/** Fetches an issued endorsement letter as a Blob. */
export async function fetchEndorsementDocument(id, { download = false } = {}) {
  const response = await api.get(`${ENDORSEMENTS_ENDPOINT}/${id}/document`, {
    params: download ? { download: true } : {},
    responseType: 'blob',
  })
  return response.data
}

/**
 * Preserved letter versions, newest first; the current version is flagged and older
 * versions remain viewable/downloadable after a reissue.
 */
export async function fetchEndorsementLetterVersions(id) {
  const response = await api.get(`${ENDORSEMENTS_ENDPOINT}/${id}/document/versions`)
  return Array.isArray(response.data) ? response.data : []
}

/** One preserved letter version as a Blob, for preview or download. */
export async function fetchEndorsementLetterVersion(id, versionId, { download = false } = {}) {
  const response = await api.get(
    `${ENDORSEMENTS_ENDPOINT}/${id}/document/versions/${versionId}`,
    {
      params: download ? { download: true } : {},
      responseType: 'blob',
    },
  )
  return response.data
}

/** Fetches a certification document as a Blob. */
export async function fetchCertificationDocument(id, { download = false } = {}) {
  const response = await api.get(`${CERTIFICATIONS_ENDPOINT}/${id}/document`, {
    params: download ? { download: true } : {},
    responseType: 'blob',
  })
  return response.data
}

/**
 * Opens a fetched Blob in a new tab (preview) or saves it (download); both request
 * the same stored file.
 */
export function openDocumentBlob(blob, fileName) {
  const url = window.URL.createObjectURL(blob)
  window.open(url, '_blank')
  setTimeout(() => window.URL.revokeObjectURL(url), 60000)
  return url
}

/** Saves a fetched document Blob under the given file name. */
export function saveDocumentBlob(blob, fileName) {
  const url = window.URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = fileName
  link.rel = 'noopener'
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  window.URL.revokeObjectURL(url)
}

