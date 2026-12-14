/**
 * Technology Map upload rules (Create Proposal section 13 - "Technology Roadmap").
 * PNG or JPEG, max 10 MB; validated on selection and again by the backend
 * (POST /api/proposals/{id}/technology-map). MIME/extension are only hints: the first
 * bytes are checked so a renamed text file is rejected.
 */
import api from './api.js'

export const TECHNOLOGY_MAP_MIME_TYPES = ['image/png', 'image/jpeg']

export const TECHNOLOGY_MAP_EXTENSIONS = ['png', 'jpg', 'jpeg']

/** 10 x 1024 x 1024 bytes. */
export const TECHNOLOGY_MAP_MAX_BYTES = 10 * 1024 * 1024

export const TECHNOLOGY_MAP_LABEL = 'Technology Map'

export const TECHNOLOGY_MAP_HINT =
  'Upload your technology map as an image (PNG or JPEG, maximum file size: 10 MB).'

/** Messages the proponent sees; the backend reports the same reasons. */
export const TECHNOLOGY_MAP_SIZE_ERROR =
  'File size exceeds the 10 MB limit. Please upload a smaller image.'
export const TECHNOLOGY_MAP_FORMAT_ERROR =
  'Invalid file format. Please upload a PNG or JPEG image.'
export const TECHNOLOGY_MAP_EMPTY_ERROR = 'Please choose a Technology Map image first.'

const PNG_SIGNATURE = [0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]
/** JPEG files always start with FF D8 FF (SOI + first marker). */
const JPEG_SIGNATURE = [0xff, 0xd8, 0xff]

/** Lower-case extension without the dot ('' when none). */
export function fileExtension(name) {
  const clean = String(name ?? '').trim().toLowerCase()
  const dot = clean.lastIndexOf('.')
  return dot === -1 ? '' : clean.slice(dot + 1)
}

export function formatFileSize(bytes) {
  const size = Number(bytes)
  if (!Number.isFinite(size) || size < 0) return ''
  if (size < 1024) return `${size} B`
  if (size < 1024 * 1024) return `${(size / 1024).toFixed(1)} KB`
  return `${(size / (1024 * 1024)).toFixed(1)} MB`
}

/** Declared MIME type ('' if absent); never trusted on its own. */
export function declaredMimeType(file) {
  return String(file?.type ?? '').trim().toLowerCase()
}

/** Size and declared type/extension checks; returns `{ valid, error }`. */
export function validateTechnologyMapFile(file) {
  if (!file) {
    return { valid: false, error: TECHNOLOGY_MAP_EMPTY_ERROR }
  }
  if (Number(file.size) > TECHNOLOGY_MAP_MAX_BYTES) {
    return { valid: false, error: TECHNOLOGY_MAP_SIZE_ERROR }
  }
  const looksLikeImage =
    TECHNOLOGY_MAP_MIME_TYPES.includes(declaredMimeType(file)) ||
    TECHNOLOGY_MAP_EXTENSIONS.includes(fileExtension(file.name))
  if (!looksLikeImage) {
    return { valid: false, error: TECHNOLOGY_MAP_FORMAT_ERROR }
  }
  return { valid: true, error: '' }
}

function readHead(file, length) {
  const slice = typeof file.slice === 'function' ? file.slice(0, length) : file
  if (typeof slice.arrayBuffer === 'function') {
    return slice.arrayBuffer()
  }
  return new Promise((resolve, reject) => {
    const reader = new FileReader()
    reader.onload = () => resolve(reader.result)
    reader.onerror = () => reject(reader.error || new Error('The file could not be read.'))
    reader.readAsArrayBuffer(slice)
  })
}

const startsWith = (bytes, signature) =>
  signature.every((byte, index) => bytes[index] === byte)

/** Image type from content: 'image/png', 'image/jpeg' or ''. */
export async function detectTechnologyMapType(file) {
  const head = new Uint8Array(await readHead(file, 12))
  if (startsWith(head, PNG_SIGNATURE)) return 'image/png'
  if (startsWith(head, JPEG_SIGNATURE)) return 'image/jpeg'
  return ''
}

/** Full validation (size, type/extension, signature); invalid files are never stored. */
export async function verifyTechnologyMapFile(file) {
  const basic = validateTechnologyMapFile(file)
  if (!basic.valid) return { ...basic, type: '' }

  let type = ''
  try {
    type = await detectTechnologyMapType(file)
  } catch (err) {
    return { valid: false, error: TECHNOLOGY_MAP_FORMAT_ERROR, type: '' }
  }
  if (!type) {
    return { valid: false, error: TECHNOLOGY_MAP_FORMAT_ERROR, type: '' }
  }
  return { valid: true, error: '', type }
}

/** Identifies the exact file so draft-save then submit does not re-upload it. */
export function technologyMapKey(file) {
  if (!file) return ''
  return [file.name || '', file.size ?? '', file.lastModified ?? ''].join(':')
}

/** After choosing a file: valid replaces selection, invalid keeps previous selection. */
export function nextTechnologyMapSelection(currentFile, verification, chosenFile) {
  if (!verification?.valid) {
    return {
      file: currentFile || null,
      error: verification?.error || TECHNOLOGY_MAP_FORMAT_ERROR,
    }
  }
  return { file: chosenFile || null, error: '' }
}

export function clearedTechnologyMapSelection() {
  return { file: null, error: '' }
}

/** Uploads the image and returns the saved proposal (`roadmapFileName` / `roadmapFilePath`). */
export async function uploadTechnologyMap(proposalId, file) {
  const form = new FormData()
  form.append('file', file, file.name || 'technology-map')
  const res = await api.post(`/api/proposals/${proposalId}/technology-map`, form, {
    headers: { 'Content-Type': 'multipart/form-data' },
  })
  return res.data
}

/** Failed-upload message, with a readable fallback. */
export function technologyMapUploadError(
  error,
  fallback = 'The Technology Map image could not be uploaded. Please try again.',
) {
  const body = error?.response?.data
  if (body && typeof body === 'object' && body.error) return String(body.error)
  if (typeof body === 'string' && body.trim() !== '') return body
  return fallback
}
