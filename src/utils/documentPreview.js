/**
 * Pure helpers deciding how an uploaded report document can be previewed; bytes are
 * fetched from the authorized endpoint in utils/fileDownload.js. The decision uses the
 * stored file name's extension because the download endpoint serves every document as
 * application/octet-stream without the real media type.
 */

/** Preview kind: the browser renders the document with its built-in PDF viewer. */
export const PREVIEW_PDF = 'pdf'
/** Preview kind: the document is an image and is shown in an <img>. */
export const PREVIEW_IMAGE = 'image'
/** Preview kind: DOCX is converted to readable HTML; the original is never modified. */
export const PREVIEW_DOCX = 'docx'
/** Preview kind: no in-browser preview; the Download action stays available. */
export const PREVIEW_UNSUPPORTED = 'unsupported'

/** Image extensions the browser can display in an <img> without extra tooling. */
const IMAGE_EXTENSIONS = ['png', 'jpg', 'jpeg', 'gif', 'webp', 'bmp', 'svg']

/**
 * Media type restored from the extension for object URLs, since the server's
 * application/octet-stream is not rendered inline by browsers.
 */
const MIME_BY_EXTENSION = {
  pdf: 'application/pdf',
  png: 'image/png',
  jpg: 'image/jpeg',
  jpeg: 'image/jpeg',
  gif: 'image/gif',
  webp: 'image/webp',
  bmp: 'image/bmp',
  svg: 'image/svg+xml',
}

/** Lower-case extension of a file name without the dot, or '' when unusable. */
export function fileExtension(fileName) {
  const name = String(fileName ?? '')
    .trim()
    .toLowerCase()
  const dot = name.lastIndexOf('.')
  if (dot <= 0 || dot === name.length - 1) return ''
  return name.slice(dot + 1)
}

/**
 * How a stored document can be previewed in the browser:
 * 'pdf', 'image' or 'unsupported'.
 */
export function previewKindOf(fileName) {
  const extension = fileExtension(fileName)
  if (extension === 'pdf') return PREVIEW_PDF
  if (IMAGE_EXTENSIONS.includes(extension)) return PREVIEW_IMAGE
  return PREVIEW_UNSUPPORTED
}

/**
 * Preview kind for an uploaded Line-Item Budget: DOCX is converted to HTML; other
 * formats use {@link previewKindOf}, which deliberately keeps DOCX unsupported for
 * other report modals.
 */
export function previewKindForBudget(fileName) {
  return fileExtension(fileName) === 'docx' ? PREVIEW_DOCX : previewKindOf(fileName)
}

/** Media type for previewing the file, or '' when it cannot be previewed. */
export function previewMimeType(fileName) {
  return MIME_BY_EXTENSION[fileExtension(fileName)] || ''
}

/**
 * Re-tags a fetched blob with the media type implied by its name so the browser can
 * render it. Unknown extensions are returned unchanged for the download path.
 */
export function retypeForPreview(blob, fileName) {
  const type = previewMimeType(fileName)
  return type ? new Blob([blob], { type }) : blob
}

/** Short file-type label (e.g. "PDF"), or "FILE" without a usable extension. */
export function fileTypeLabel(fileName) {
  const extension = fileExtension(fileName)
  return extension ? extension.toUpperCase() : 'FILE'
}
