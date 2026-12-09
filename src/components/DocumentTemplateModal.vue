<template>
  <Teleport to="body">
    <div class="doc-template-overlay" @click.self="emit('close')">
      <div class="doc-template-modal" role="dialog" aria-modal="true" :aria-labelledby="titleId">
        <!-- HEADER: title, active file, Upload / Replace, Download and the close icon -->
        <header class="doc-template-header">
          <div class="doc-template-heading">
            <h2 :id="titleId">{{ displayTitle }}</h2>
            <p class="doc-template-file">{{ statusLine }}</p>
          </div>
          <div class="doc-template-header-actions">
            <button
              v-if="canManage"
              type="button"
              class="btn-primary btn-replace"
              :disabled="loading || uploading"
              @click="chooseReplacement"
            >
              {{ activeVersion ? 'Replace Template' : 'Upload Template' }}
            </button>
            <button
              type="button"
              class="btn-download"
              :disabled="
                downloading || loading || Boolean(loadError) || !activeVersion || activeFileMissing
              "
              @click="downloadActive"
            >
              <svg
                width="16"
                height="16"
                viewBox="0 0 24 24"
                fill="none"
                stroke="currentColor"
                stroke-width="2"
              >
                <path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4" />
                <polyline points="7 10 12 15 17 10" />
                <line x1="12" y1="15" x2="12" y2="3" />
              </svg>
              {{ downloading ? 'Downloading…' : 'Download' }}
            </button>
            <button
              ref="closeIconRef"
              type="button"
              class="doc-template-close"
              aria-label="Close template preview"
              @click="emit('close')"
            >
              ✕
            </button>
          </div>
        </header>

        <!-- FEEDBACK: replacement success and action errors -->
        <p v-if="notice" class="doc-template-notice" role="status">{{ notice }}</p>
        <p
          v-if="actionError && !showConfirm"
          class="doc-template-notice doc-template-notice-error"
          role="alert"
        >
          {{ actionError }}
        </p>

        <!-- BODY: one scroll area. The PDF frame fills it; the empty state and the
             version history scroll here instead, so a second scrollbar never appears. -->
        <div
          class="doc-template-body"
          :class="{ 'is-preview': showPreview, 'is-text': !showPreview }"
        >
          <div v-if="loading" class="doc-template-text">
            <p class="doc-template-state">Loading the active template…</p>
          </div>

          <div v-else-if="loadError" class="doc-template-text">
            <p class="doc-template-state doc-template-state-error">{{ loadError }}</p>
            <button type="button" class="btn-secondary doc-template-retry" @click="load()">
              Retry
            </button>
          </div>

          <template v-else-if="!activeVersion">
            <div class="doc-template-text">
              <p class="doc-template-empty-title">{{ TEMPLATE_EMPTY_MESSAGE }}</p>
              <p class="doc-template-empty-text">{{ emptyInstruction }}</p>
              <p class="doc-template-empty-text">
                Upload the official blank PDF to activate it as the {{ documentKind }} template. PDF
                only, up to {{ TEMPLATE_MAX_LABEL }}.
              </p>
              <button
                v-if="canManage"
                type="button"
                class="btn-primary doc-template-empty-upload"
                :disabled="uploading"
                @click="chooseReplacement"
              >
                Upload Template
              </button>
              <p v-else class="doc-template-empty-text">
                Only an authorized user can upload it. Signed-in readers can download it once it is
                active.
              </p>
            </div>
          </template>

          <div v-else-if="showHistory" class="doc-template-text">
            <table class="doc-template-history">
              <thead>
                <tr>
                  <th>Version</th>
                  <th>File</th>
                  <th>Uploaded by</th>
                  <th>Uploaded</th>
                  <th>Status</th>
                  <th></th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="version in versions" :key="version.id">
                  <td>v{{ version.versionNumber }}</td>
                  <td>
                    <span class="history-file">{{ version.originalFileName }}</span>
                    <span v-if="version.storedLocation" class="history-location">{{
                      version.storedLocation
                    }}</span>
                  </td>
                  <td>{{ version.uploadedByName || '—' }}</td>
                  <td>{{ formatTemplateDate(version.createdAt) || '—' }}</td>
                  <td>
                    <span :class="['history-status', version.active ? 'is-active' : 'is-inactive']">
                      {{ version.active ? 'Active' : 'Inactive' }}
                    </span>
                  </td>
                  <td>
                    <button
                      type="button"
                      class="history-download"
                      @click="downloadVersion(version)"
                    >
                      Download
                    </button>
                  </td>
                </tr>
              </tbody>
            </table>
          </div>

          <template v-else>
            <iframe
              v-if="previewUrl"
              class="doc-template-frame"
              :src="previewUrl"
              :title="displayTitle"
            ></iframe>
            <div v-else class="doc-template-text">
              <p class="doc-template-state doc-template-state-error">
                {{ previewError || 'The template preview could not be loaded.' }}
              </p>
              <p class="doc-template-empty-text">
                {{
                  activeFileMissing
                    ? 'The active record is still in place, but its stored PDF is missing. Replace the template to restore it.'
                    : 'Use Download to open the active template in your PDF viewer.'
                }}
              </p>
              <button type="button" class="btn-secondary doc-template-retry" @click="loadPreview()">
                Retry preview
              </button>
            </div>
          </template>
        </div>

        <!-- FOOTER: version history toggle and an always visible Close -->
        <footer class="doc-template-footer">
          <button
            v-if="hasHistory"
            type="button"
            class="doc-template-history-toggle"
            :aria-expanded="showHistory"
            @click="showHistory = !showHistory"
          >
            {{ showHistory ? 'Hide' : 'Show' }} version history ({{ versions.length }})
          </button>
          <span v-else></span>
          <button type="button" class="btn-secondary" @click="emit('close')">Close</button>
        </footer>

        <!-- Hidden picker: Replace only ever opens the file dialog -->
        <input
          ref="fileInput"
          class="doc-template-file-input"
          type="file"
          accept="application/pdf,.pdf"
          @change="onFileChosen"
        />
      </div>

      <!-- CONFIRMATION: the first upload and a replacement need an explicit confirmation -->
      <div v-if="showConfirm" class="doc-template-confirm-overlay" @click.self="cancelReplacement">
        <div
          class="doc-template-confirm"
          role="dialog"
          aria-modal="true"
          :aria-labelledby="`${titleId}-confirm`"
        >
          <h3 :id="`${titleId}-confirm`">
            {{
              isInitialUpload
                ? `Upload ${documentKind} template?`
                : `Replace ${documentKind} template?`
            }}
          </h3>
          <p class="doc-template-confirm-text">{{ uploadNotice }}</p>
          <p v-if="pendingFile" class="doc-template-confirm-file">
            {{ isInitialUpload ? 'File' : 'New file' }}: <strong>{{ pendingFile.name }}</strong> ({{
              formatFileSize(pendingFile.size)
            }})
          </p>
          <p v-if="actionError" class="doc-template-notice doc-template-notice-error" role="alert">
            {{ actionError }}
          </p>
          <div class="doc-template-confirm-actions">
            <button
              type="button"
              class="btn-secondary"
              :disabled="uploading"
              @click="cancelReplacement"
            >
              Cancel
            </button>
            <button
              type="button"
              class="btn-primary"
              :disabled="uploading"
              @click="confirmReplacement"
            >
              {{
                uploading
                  ? isInitialUpload
                    ? 'Uploading…'
                    : 'Replacing…'
                  : isInitialUpload
                    ? 'Confirm Upload'
                    : 'Confirm Replacement'
              }}
            </button>
          </div>
        </div>
      </div>
    </div>
  </Teleport>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import {
  TEMPLATE_EMPTY_INSTRUCTION,
  TEMPLATE_EMPTY_MESSAGE,
  TEMPLATE_MAX_LABEL,
  TEMPLATE_REPLACE_NOTICE,
  TEMPLATE_REPLACE_SUCCESS,
  TEMPLATE_UPLOAD_NOTICE,
  TEMPLATE_UPLOAD_SUCCESS,
  fetchDocumentTemplate,
  fetchDocumentTemplateBlob,
  fetchDocumentTemplateVersionBlob,
  formatFileSize,
  formatTemplateDate,
  replaceDocumentTemplate,
  saveTemplateBlob,
  templateErrorMessage,
  templateTitleOf,
  validateTemplateFile,
} from '@/utils/documentTemplates'

const props = defineProps({
  /** A DOCUMENT_TEMPLATE_TYPE slug; the API resolves the caller's scope. */
  type: { type: String, required: true },
  /** Overrides the template name reported by the backend when the screen wants one. */
  title: { type: String, default: '' },
})

const emit = defineEmits(['close', 'replaced'])

const titleId = computed(() => `doc-template-title-${props.type}`)

const meta = ref(null)
const loading = ref(true)
const loadError = ref('')
const previewUrl = ref('')
const previewError = ref('')
const notice = ref('')
const actionError = ref('')
const downloading = ref(false)

const pendingFile = ref(null)
const showConfirm = ref(false)
const uploading = ref(false)

const showHistory = ref(false)
const fileInput = ref(null)
const closeIconRef = ref(null)

const displayTitle = computed(
  () => props.title || meta.value?.templateName || templateTitleOf(props.type),
)
const activeVersion = computed(() => meta.value?.activeVersion || null)
/**
 * The scope has an active version whose stored PDF cannot be found. It is not the
 * empty state: the template stays "active", the header reports the missing file,
 * preview fails with the backend reason and Replace is still offered.
 */
const activeFileMissing = computed(() => Boolean(meta.value?.activeFileMissing))
const canManage = computed(() => Boolean(meta.value?.canManage && !loadError.value))
const versions = computed(() => meta.value?.versions || [])
const hasHistory = computed(() => versions.value.length > 1)
/** No active template file: the first upload, not a replacement. */
const isInitialUpload = computed(() => !activeVersion.value)
const showPreview = computed(
  () => Boolean(previewUrl.value) && !showHistory.value && !loading.value && !loadError.value,
)
const emptyInstruction = computed(
  () =>
    TEMPLATE_EMPTY_INSTRUCTION[props.type] ||
    'An authorized user must upload the official blank PDF before this template can be used.',
)

const documentKind = computed(() => {
  if (props.type === 'dean-endorsement') return 'endorsement letter'
  if (props.type === 'lib') return 'Line-Item Budget'
  if (props.type === 'special-order') return 'Special Order'
  return 'document'
})

const statusLine = computed(() => {
  const version = activeVersion.value
  if (!version) return TEMPLATE_EMPTY_MESSAGE
  const updated = formatTemplateDate(version.createdAt)
  const parts = [
    `Filename: ${version.originalFileName || 'template.pdf'}`,
    updated ? `Last Updated: ${updated}` : '',
    activeFileMissing.value ? 'File missing on server' : '',
    `v${version.versionNumber}`,
  ]
  return parts.filter(Boolean).join(' · ')
})

/** The confirmation copy: the first upload activates, a replacement supersedes. */
const uploadNotice = computed(() => {
  if (isInitialUpload.value) {
    return (
      TEMPLATE_UPLOAD_NOTICE[props.type] ||
      `The PDF you upload will become the active template. Previously issued documents remain unchanged.`
    )
  }
  return (
    TEMPLATE_REPLACE_NOTICE[props.type] ||
    `The active template will be replaced. The new template must be a PDF of at most ${TEMPLATE_MAX_LABEL}. Previously issued documents remain unchanged.`
  )
})

function releasePreview() {
  if (previewUrl.value) {
    window.URL.revokeObjectURL(previewUrl.value)
    previewUrl.value = ''
  }
}

async function loadPreview() {
  releasePreview()
  previewError.value = ''
  try {
    const blob = await fetchDocumentTemplateBlob(props.type)
    previewUrl.value = window.URL.createObjectURL(new Blob([blob], { type: 'application/pdf' }))
  } catch (error) {
    previewError.value = templateErrorMessage(error, 'The template preview could not be loaded.')
  }
}

async function load() {
  loading.value = true
  loadError.value = ''
  previewError.value = ''
  try {
    // The metadata decides whether a template exists at all. Only an active, accessible
    // template is previewed; a genuine empty state is not a load failure.
    meta.value = await fetchDocumentTemplate(props.type)
  } catch (error) {
    loadError.value = templateErrorMessage(error, 'The template could not be loaded.')
    loading.value = false
    return
  }
  loading.value = false
  if (activeVersion.value) {
    await loadPreview()
  } else {
    releasePreview()
  }
}

async function downloadActive() {
  downloading.value = true
  actionError.value = ''
  try {
    const blob = await fetchDocumentTemplateBlob(props.type, { download: true })
    saveTemplateBlob(blob, activeVersion.value?.originalFileName || `${props.type}.pdf`)
  } catch (error) {
    actionError.value = templateErrorMessage(error, 'The template could not be downloaded.')
  } finally {
    downloading.value = false
  }
}

async function downloadVersion(version) {
  actionError.value = ''
  try {
    const blob = await fetchDocumentTemplateVersionBlob(props.type, version.versionNumber)
    saveTemplateBlob(blob, version.originalFileName || `version-${version.versionNumber}.pdf`)
  } catch (error) {
    actionError.value = templateErrorMessage(error, 'That version could not be downloaded.')
  }
}

function chooseReplacement() {
  actionError.value = ''
  notice.value = ''
  if (!fileInput.value) return
  fileInput.value.value = ''
  fileInput.value.click()
}

function onFileChosen(event) {
  const file = event.target.files?.[0]
  event.target.value = ''
  if (!file) return
  const problem = validateTemplateFile(file)
  if (problem) {
    actionError.value = problem
    pendingFile.value = null
    showConfirm.value = false
    return
  }
  actionError.value = ''
  pendingFile.value = file
  showConfirm.value = true
}

function cancelReplacement() {
  if (uploading.value) return
  showConfirm.value = false
  pendingFile.value = null
  actionError.value = ''
}

async function confirmReplacement() {
  if (!pendingFile.value || uploading.value) return
  const initialUpload = isInitialUpload.value
  uploading.value = true
  actionError.value = ''
  try {
    const data = await replaceDocumentTemplate(props.type, pendingFile.value)
    pendingFile.value = null
    showConfirm.value = false
    meta.value = data
    // The response carries the new active version; refresh the history list if the
    // service did not include it.
    if (!data?.versions) {
      try {
        meta.value = await fetchDocumentTemplate(props.type)
      } catch {
        /* the success message already reflects the new active version */
      }
    }
    showHistory.value = false
    await loadPreview()
    notice.value = initialUpload
      ? TEMPLATE_UPLOAD_SUCCESS[props.type] ||
        'The template was uploaded and is now active. Future documents will use it.'
      : TEMPLATE_REPLACE_SUCCESS[props.type] ||
        'The template was replaced. Future documents will use the new template.'
    emit('replaced', data)
  } catch (error) {
    actionError.value = templateErrorMessage(error)
  } finally {
    uploading.value = false
  }
}

function onKeydown(event) {
  if (event.key !== 'Escape') return
  if (showConfirm.value) {
    cancelReplacement()
    return
  }
  emit('close')
}

// The page behind the modal must not scroll; the modal's own body is the only
// vertical scroll area while it is open.
let previousBodyOverflow = ''

onMounted(async () => {
  window.addEventListener('keydown', onKeydown)
  previousBodyOverflow = document.body.style.overflow
  document.body.style.overflow = 'hidden'
  await load()
  await nextTick()
  closeIconRef.value?.focus()
})

onBeforeUnmount(() => {
  window.removeEventListener('keydown', onKeydown)
  document.body.style.overflow = previousBodyOverflow
  releasePreview()
})
</script>

<style scoped>
/* The chrome mirrors the other RPIS document modals: fixed overlay, card, header
   with title and actions, the document itself filling the body, and a footer with
   Close. Teleported to <body> so it covers whichever workflow modal opened it. */
.doc-template-overlay {
  position: fixed;
  inset: 0;
  z-index: 1400; /* above the workflow modals (1000-1100) that open it */
  display: flex;
  justify-content: center;
  align-items: center;
  padding: 20px;
  background: var(--ui-overlay-backdrop);
  backdrop-filter: blur(4px);
}

.doc-template-modal {
  display: flex;
  flex-direction: column;
  width: 100%;
  max-width: 1000px;
  height: 90vh;
  height: 90dvh;
  max-height: calc(100vh - 40px);
  max-height: calc(100dvh - 40px);
  background: var(--ui-surface-card);
  border-radius: var(--ui-radius-modal);
  box-shadow: var(--ui-shadow-overlay);
  overflow: hidden;
}

/* ===== HEADER ===== */
.doc-template-header {
  flex-shrink: 0;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  padding: 18px 24px;
  background: var(--ui-surface-card);
  border-bottom: 1px solid var(--ui-border-color);
}

.doc-template-heading {
  min-width: 0;
}

.doc-template-heading h2 {
  margin: 0;
  font-size: var(--ui-font-card-title);
  font-weight: var(--ui-weight-semibold);
  color: var(--ui-text-heading);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.doc-template-file {
  margin: 3px 0 0;
  font-size: var(--ui-font-caption);
  color: var(--ui-text-muted);
  overflow-wrap: anywhere;
}

.doc-template-header-actions {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 10px;
}

/* Layout only; the colours are global (assets/actions.css). */
.btn-replace,
.btn-download {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 8px 14px;
  border-radius: 8px;
  font-family: inherit;
  font-size: var(--ui-control-font-md);
  font-weight: var(--ui-weight-semibold);
  text-decoration: none;
  cursor: pointer;
  transition: all 0.15s;
}

.doc-template-close {
  width: 36px;
  height: 36px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: none;
  border: none;
  border-radius: 8px;
  font-size: var(--ui-icon-xl);
  color: var(--ui-text-muted);
  cursor: pointer;
  transition: all 0.15s;
}

.doc-template-close:hover {
  background: var(--ui-surface-hover);
  color: var(--ui-text-body);
}

.doc-template-close:focus-visible,
.btn-replace:focus-visible,
.btn-download:focus-visible {
  outline: 2px solid var(--ui-focus-color);
  outline-offset: 2px;
}

/* ===== FEEDBACK ===== */
.doc-template-notice {
  flex-shrink: 0;
  margin: 0;
  padding: 10px 24px;
  font-size: var(--ui-font-body);
  line-height: var(--ui-line-body);
  background: var(--ui-surface-selected);
  color: var(--ui-text-body);
  border-bottom: 1px solid var(--ui-border-color);
}

.doc-template-notice-error {
  background: #fef2f2;
  color: #991b1b;
  border-bottom-color: #fecaca;
}

@media (prefers-color-scheme: dark) {
  .doc-template-notice-error {
    background: #450a0a;
    color: #fecaca;
    border-bottom-color: #7f1d1d;
  }
}

/* ===== TEMPLATE AREA ===== */
/* One scroll area only. With a PDF the frame fills the body and the viewer inside
   it scrolls; with text (empty state, error, history) this body scrolls. */
.doc-template-body {
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
  background: var(--ui-surface-sunken);
}

.doc-template-body.is-text {
  overflow-y: auto;
  overscroll-behavior: contain;
}

.doc-template-body.is-preview {
  overflow: hidden;
}

.doc-template-text {
  flex: 0 0 auto;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
  padding: 24px;
}

.doc-template-frame {
  flex: 1 1 auto;
  width: 100%;
  min-height: 0;
  border: 0;
  background: #fff; /* PDF pages are white in both themes */
}

.doc-template-state {
  margin: 0;
  text-align: center;
  font-size: var(--ui-font-body);
  line-height: var(--ui-line-body);
  color: var(--ui-text-muted);
}

.doc-template-empty-title {
  margin: 8px 0 0;
  font-size: var(--ui-font-card-title);
  font-weight: var(--ui-weight-semibold);
  color: var(--ui-text-heading);
  text-align: center;
}

.doc-template-empty-text {
  max-width: 520px;
  margin: 0;
  font-size: var(--ui-font-body);
  line-height: var(--ui-line-body);
  color: var(--ui-text-muted);
  text-align: center;
}

.doc-template-empty-upload,
.doc-template-retry {
  margin-top: 6px;
}

.doc-template-state-error {
  color: #991b1b;
}

@media (prefers-color-scheme: dark) {
  .doc-template-state-error {
    color: #fecaca;
  }
}

/* ===== VERSION HISTORY ===== */
/* The table scrolls with the modal body; it is not a second scroll container. */
.doc-template-history {
  width: 100%;
  border-collapse: collapse;
  font-size: var(--ui-font-table-cell-compact);
  background: var(--ui-surface-card);
}

.doc-template-history th,
.doc-template-history td {
  padding: 8px 16px;
  text-align: left;
  vertical-align: top;
  border-bottom: 1px solid var(--ui-border-color);
  color: var(--ui-text-body);
}

.doc-template-history th {
  position: sticky;
  top: 0;
  background: var(--ui-surface-sunken);
  font-size: var(--ui-font-table-header);
  font-weight: var(--ui-weight-semibold);
  color: var(--ui-text-muted);
  text-transform: uppercase;
  letter-spacing: 0.04em;
}

.history-file {
  display: block;
  font-weight: var(--ui-weight-semibold);
  overflow-wrap: anywhere;
}

.history-location {
  display: block;
  margin-top: 2px;
  font-size: var(--ui-font-caption);
  color: var(--ui-text-muted);
  overflow-wrap: anywhere;
}

.history-status {
  display: inline-block;
  padding: 2px 8px;
  border-radius: var(--ui-radius-pill);
  font-size: var(--ui-font-caption);
  font-weight: var(--ui-weight-semibold);
}

.history-status.is-active {
  background: #dcfce7;
  color: #166534;
}

.history-status.is-inactive {
  background: var(--ui-surface-hover);
  color: var(--ui-text-muted);
}

@media (prefers-color-scheme: dark) {
  .history-status.is-active {
    background: #14532d;
    color: #bbf7d0;
  }
}

.history-download {
  padding: 4px 10px;
  border: 1px solid var(--ui-border-color);
  border-radius: 6px;
  background: var(--ui-surface-card);
  color: var(--ui-text-body);
  font-family: inherit;
  font-size: var(--ui-font-caption);
  cursor: pointer;
}

.history-download:hover {
  background: var(--ui-surface-hover);
}

/* ===== FOOTER ===== */
.doc-template-footer {
  flex-shrink: 0;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  padding: 14px 24px;
  background: var(--ui-surface-card);
  border-top: 1px solid var(--ui-border-color);
}

.doc-template-history-toggle {
  padding: 6px 0;
  border: none;
  background: none;
  color: var(--ui-text-muted);
  font-family: inherit;
  font-size: var(--ui-font-caption);
  font-weight: var(--ui-weight-semibold);
  text-decoration: underline;
  cursor: pointer;
}

.doc-template-history-toggle:hover {
  color: var(--ui-text-body);
}

.doc-template-file-input {
  position: absolute;
  width: 1px;
  height: 1px;
  margin: -1px;
  padding: 0;
  overflow: hidden;
  clip: rect(0 0 0 0);
  border: 0;
}

/* ===== CONFIRMATION ===== */
.doc-template-confirm-overlay {
  position: fixed;
  inset: 0;
  z-index: 1500;
  display: flex;
  justify-content: center;
  align-items: center;
  padding: 20px;
  background: var(--ui-overlay-backdrop);
}

.doc-template-confirm {
  width: 100%;
  max-width: 460px;
  max-height: calc(100vh - 40px);
  overflow: auto;
  padding: 24px;
  background: var(--ui-surface-card);
  border-radius: var(--ui-radius-modal);
  box-shadow: var(--ui-shadow-overlay);
}

.doc-template-confirm h3 {
  margin: 0 0 10px;
  font-size: var(--ui-font-card-title);
  font-weight: var(--ui-weight-semibold);
  color: var(--ui-text-heading);
}

.doc-template-confirm-text {
  margin: 0 0 12px;
  font-size: var(--ui-font-body);
  line-height: var(--ui-line-body);
  color: var(--ui-text-body);
}

.doc-template-confirm-file {
  margin: 0 0 16px;
  padding: 10px 12px;
  border-radius: 8px;
  background: var(--ui-surface-sunken);
  font-size: var(--ui-font-table-cell);
  color: var(--ui-text-body);
  overflow-wrap: anywhere;
}

.doc-template-confirm .doc-template-notice {
  margin-bottom: 16px;
  padding: 10px 12px;
  border: 1px solid #fecaca;
  border-radius: 8px;
}

.doc-template-confirm-actions {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
}

/* Small screens: actions wrap below the title and Close spans the footer. */
@media (max-width: 640px) {
  .doc-template-overlay {
    padding: 8px;
  }
  .doc-template-modal {
    max-height: calc(100vh - 16px);
    max-height: calc(100dvh - 16px);
  }
  .doc-template-header {
    flex-wrap: wrap;
    padding: 14px 16px;
  }
  .doc-template-heading {
    min-width: 160px;
  }
  .doc-template-footer {
    padding: 12px 16px;
  }
  .doc-template-text {
    padding: 16px;
  }
  .doc-template-history th,
  .doc-template-history td {
    padding: 8px 10px;
  }
  .doc-template-confirm {
    padding: 20px 16px;
  }
  .doc-template-confirm-actions {
    flex-direction: column-reverse;
  }
  .doc-template-confirm-actions .btn-secondary,
  .doc-template-confirm-actions .btn-primary {
    width: 100%;
  }
}
</style>
