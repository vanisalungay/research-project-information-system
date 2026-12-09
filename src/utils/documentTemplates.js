import api from './api.js'

/**
 * The dynamically managed document templates: the Dean's endorsement letter base
 * template, the institutional Line-Item Budget form and the institutional Special
 * Order form.
 *
 * The active template is never a file shipped with the frontend: every read and every
 * replacement goes through the backend, which resolves the caller's scope (a Dean sees
 * only their own endorsement template) and enforces the role checks. The helpers here
 * keep that access control in one place and turn the server's readable errors into
 * messages the screens can show.
 */

export const DOCUMENT_TEMPLATE_TYPE = {
  DEAN_ENDORSEMENT: 'dean-endorsement',
  LIB: 'lib',
  SPECIAL_ORDER: 'special-order',
}

export const TEMPLATE_MAX_BYTES = 10 * 1024 * 1024
export const TEMPLATE_MAX_LABEL = '10 MB'

export const TEMPLATE_TITLES = {
  [DOCUMENT_TEMPLATE_TYPE.DEAN_ENDORSEMENT]: 'Dean Endorsement Letter Template',
  [DOCUMENT_TEMPLATE_TYPE.LIB]: 'Line-Item Budget Template',
  [DOCUMENT_TEMPLATE_TYPE.SPECIAL_ORDER]: 'Special Order Template',
}

/**
 * The confirmation shown before a replacement is committed. It states the scope of the
 * change explicitly: future documents use the new template, documents that were
 * already issued or submitted are not touched.
 */
export const TEMPLATE_REPLACE_NOTICE = {
  [DOCUMENT_TEMPLATE_TYPE.DEAN_ENDORSEMENT]:
    'The active endorsement letter template will be replaced. Future endorsement letters will use the new template. Previously issued endorsement letters remain unchanged.',
  [DOCUMENT_TEMPLATE_TYPE.LIB]:
    'The existing Line-Item Budget template will be replaced. Proponents will use the new template. Previously submitted proposals and completed LIB documents remain unchanged.',
  [DOCUMENT_TEMPLATE_TYPE.SPECIAL_ORDER]:
    'The current Special Order template will be replaced. Future Special Orders will use it. Previously issued Special Orders and proposals remain unchanged.',
}

export const TEMPLATE_REPLACE_SUCCESS = {
  [DOCUMENT_TEMPLATE_TYPE.DEAN_ENDORSEMENT]:
    'The endorsement letter template was replaced. Future endorsement letters will use the new template.',
  [DOCUMENT_TEMPLATE_TYPE.LIB]:
    'The Line-Item Budget template was replaced. Proponents will now receive the new template.',
  [DOCUMENT_TEMPLATE_TYPE.SPECIAL_ORDER]:
    'The Special Order template was replaced. Future Special Orders will use the new template.',
}

/**
 * The confirmation shown before the first upload becomes active. No template exists
 * yet, so the uploaded PDF is not replacing anything - it is becoming the template.
 */
export const TEMPLATE_UPLOAD_NOTICE = {
  [DOCUMENT_TEMPLATE_TYPE.DEAN_ENDORSEMENT]:
    'The PDF you upload will become the active endorsement letter template. Future endorsement letters will be generated on it and signed with your saved electronic signature. Previously issued endorsement letters remain unchanged.',
  [DOCUMENT_TEMPLATE_TYPE.LIB]:
    'The PDF you upload will become the active Line-Item Budget template. Proponents will use it for new proposals. Previously submitted proposals and completed LIB documents remain unchanged.',
  [DOCUMENT_TEMPLATE_TYPE.SPECIAL_ORDER]:
    'The PDF you upload will become the active Special Order template. Future Special Orders will use it. It is a blank base document, not an issued Special Order, and no proposal is approved by uploading it.',
}

export const TEMPLATE_UPLOAD_SUCCESS = {
  [DOCUMENT_TEMPLATE_TYPE.DEAN_ENDORSEMENT]:
    'The endorsement letter template was uploaded and is now active. Future endorsement letters will use it.',
  [DOCUMENT_TEMPLATE_TYPE.LIB]:
    'The Line-Item Budget template was uploaded and is now active. Proponents will use it.',
  [DOCUMENT_TEMPLATE_TYPE.SPECIAL_ORDER]:
    'The Special Order template was uploaded and is now active. Future Special Orders will use it.',
}

/** The empty state: shown when no active template file exists yet. */
export const TEMPLATE_EMPTY_MESSAGE = 'No active template available.'

export const TEMPLATE_EMPTY_INSTRUCTION = {
  [DOCUMENT_TEMPLATE_TYPE.DEAN_ENDORSEMENT]:
    'The Dean must upload the official blank endorsement letter template before endorsement letters can be generated on it.',
  [DOCUMENT_TEMPLATE_TYPE.LIB]:
    'The RPS Administrator must upload the official blank Line-Item Budget form before Proponents can use it.',
  [DOCUMENT_TEMPLATE_TYPE.SPECIAL_ORDER]:
    "The Chancellor's Office must upload the official blank Special Order form before Special Orders can be prepared on it.",
}

export function templateTitleOf(type, fallbackName) {
  return TEMPLATE_TITLES[type] || fallbackName || 'Document Template'
}

export function formatFileSize(bytes) {
  const size = Number(bytes)
  if (!Number.isFinite(size) || size <= 0) return '0 KB'
  if (size < 1024) return `${size} B`
  if (size < 1024 * 1024) return `${(size / 1024).toFixed(1)} KB`
  return `${(size / (1024 * 1024)).toFixed(1)} MB`
}

export function formatTemplateDate(value) {
  if (!value) return ''
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return ''
  return date.toLocaleString(undefined, {
    year: 'numeric',
    month: 'short',
    day: 'numeric',
    hour: 'numeric',
    minute: '2-digit',
  })
}

/**
 * Client-side guard before the file leaves the browser. The backend repeats every
 * check (extension, declared type, real PDF signature and the 10 MB ceiling), so this
 * only exists to fail fast with a clear message. Returns '' when the file is usable.
 */
export function validateTemplateFile(file) {
  if (!file) return 'Choose a PDF file to upload as the template.'
  const name = String(file.name || '')
  const looksLikePdf = /\.pdf$/i.test(name)
  const declaredType = String(file.type || '')
  if (!looksLikePdf || (declaredType && declaredType !== 'application/pdf')) {
    return 'The template must be a PDF file.'
  }
  if (!file.size) return 'The selected file is empty. Choose a valid PDF file.'
  if (file.size > TEMPLATE_MAX_BYTES) {
    return `The template must be ${TEMPLATE_MAX_LABEL} or smaller. This file is ${formatFileSize(file.size)}.`
  }
  return ''
}

/**
 * Spring's stock reason phrases ("Not Found", "Internal Server Error", ...) carry no
 * information for the user. They are never shown: a route or storage failure gets an
 * actionable message based on the status instead, so an empty template is only ever
 * reported as an empty template by an actual empty state (HTTP 200 with no active
 * version), never inferred from an error.
 */
const STOCK_ERROR_TEXT = new Set([
  'Bad Request',
  'Unauthorized',
  'Forbidden',
  'Not Found',
  'Method Not Allowed',
  'Conflict',
  'Unsupported Media Type',
  'Payload Too Large',
  'Internal Server Error',
  'Service Unavailable',
  'Gateway Timeout',
])

function statusMessage(error, fallback) {
  const status = Number(error?.response?.status)
  if (status === 401) return 'Your session has expired. Sign in again, then retry.'
  if (status === 403) return 'You are not allowed to manage this template.'
  if (status === 404) {
    return 'The template could not be found on the server. The template service may not be running the current version. Retry, and contact the system administrator if it persists.'
  }
  if (status === 413) return `The template must be ${TEMPLATE_MAX_LABEL} or smaller.`
  if (status >= 500) {
    return 'The template service is unavailable right now. Try again in a moment.'
  }
  return fallback
}

/** The reason from the backend's JSON error body, or a readable fallback. */
export function templateErrorMessage(
  error,
  fallback = 'The template could not be updated. Try again.',
) {
  const data = error?.response?.data
  let reason = ''
  if (typeof data === 'string') reason = data.trim()
  else if (data && typeof data === 'object' && typeof data.error === 'string') {
    reason = data.error.trim()
  }
  if (reason && !STOCK_ERROR_TEXT.has(reason)) return reason
  return statusMessage(error, fallback)
}

// ==================== API ====================

export async function fetchDocumentTemplates() {
  const response = await api.get('/api/document-templates')
  return response.data
}

export async function fetchDocumentTemplate(type) {
  const response = await api.get(`/api/document-templates/${encodeURIComponent(type)}`)
  return response.data
}

async function fetchTemplateBlob(url) {
  const response = await api.get(url, { responseType: 'blob' })
  return response.data
}

/** The active file itself: inline for the viewer, or as a download. */
export async function fetchDocumentTemplateBlob(type, { download = false } = {}) {
  const action = download ? 'download' : 'preview'
  return fetchTemplateBlob(`/api/document-templates/${encodeURIComponent(type)}/${action}`)
}

/** A preserved older version, for the version history's Download action. */
export async function fetchDocumentTemplateVersionBlob(type, versionNumber) {
  return fetchTemplateBlob(
    `/api/document-templates/${encodeURIComponent(type)}/versions/${versionNumber}?download=true`,
  )
}

export async function replaceDocumentTemplate(type, file) {
  const formData = new FormData()
  formData.append('file', file, file.name)
  const response = await api.put(`/api/document-templates/${encodeURIComponent(type)}`, formData)
  return response.data
}

/** Saves an authenticated blob under the name the server sent. */
export function saveTemplateBlob(blob, fileName) {
  const url = window.URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = fileName || 'template.pdf'
  link.rel = 'noopener'
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  window.URL.revokeObjectURL(url)
}
