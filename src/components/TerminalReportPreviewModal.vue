<template>
  <div class="modal-overlay modal-overlay--terminal" @click.self="emit('close')">
    <div
      class="modal modal--terminal"
      role="dialog"
      aria-modal="true"
      aria-labelledby="terminal-report-modal-title"
    >
      <div class="modal-header">
        <div class="modal-header-text">
          <h2 id="terminal-report-modal-title" :title="fileName || 'Terminal Report'">
            {{ fileName || 'Terminal Report' }}
          </h2>
          <p v-if="fileName" class="modal-header-sub">
            {{ typeLabel }}
            <template v-if="periodLabel"> · {{ periodLabel }}</template>
          </p>
        </div>
        <div class="modal-header-actions">
          <button class="btn-primary" :disabled="!fileName || downloading" @click="download">
            {{ downloading ? 'Downloading…' : 'DOWNLOAD' }}
          </button>
          <button class="close-btn" @click="emit('close')" aria-label="Close">✕</button>
        </div>
      </div>
      <div class="modal-body">
        <p v-if="downloadError" class="terminal-preview-error">{{ downloadError }}</p>

        <div class="terminal-preview">
          <p v-if="!fileName" class="terminal-preview-state">
            <span class="terminal-preview-text">
              No Terminal Report file is attached to this report.
            </span>
          </p>
          <div v-else-if="previewLoading" class="terminal-preview-state">
            <span class="terminal-preview-spinner" aria-hidden="true"></span>
            <span class="terminal-preview-text">Loading the Terminal Report…</span>
          </div>
          <div
            v-else-if="previewError"
            class="terminal-preview-state terminal-preview-state--error"
          >
            <span class="terminal-preview-text">{{ previewError }}</span>
            <button class="btn-secondary" @click="loadPreview">Try again</button>
          </div>
          <p v-else-if="previewKind === 'unsupported'" class="terminal-preview-state">
            <span class="terminal-preview-text">
              In-browser preview is not available for {{ typeLabel }} files. Use Download to open
              the file in its own application.
            </span>
          </p>
          <iframe
            v-else-if="previewKind === 'pdf'"
            class="terminal-preview-frame"
            :src="previewUrl"
            :title="fileName"
            @error="onPreviewError"
          ></iframe>
          <img
            v-else-if="previewKind === 'image'"
            class="terminal-preview-image"
            :src="previewUrl"
            :alt="fileName"
            @error="onPreviewError"
          />
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import {
  downloadReportDocument,
  fetchReportDocumentPreviewUrl,
  releaseObjectUrl,
} from '@/utils/fileDownload'
import { fileTypeLabel, previewKindOf } from '@/utils/documentPreview'

/**
 * Read-only preview modal for a submitted Terminal Report: PDF in an iframe, contained
 * image, or an explanatory message for formats the browser cannot display (DOC/DOCX).
 * Download uses the same authorized endpoint with the original file name; nothing edits,
 * replaces or deletes the report.
 */
const props = defineProps({
  /** Report row id used by the existing document endpoint. */
  reportId: { type: [Number, String], required: true },
  /** Stored file name (the original name of the upload). */
  fileName: { type: String, default: '' },
  /** Reporting period shown under the file name, when the host knows it. */
  periodLabel: { type: String, default: '' },
  /**
   * The authorized documents route to read from. The default is the shared
   * quarterly-report endpoint used by ORPS/OVCRIGE; OVCAF passes its own
   * read-only route because it has no access to the generic one.
   */
  documentsBasePath: { type: String, default: '/api/quarterly-reports' },
})

const emit = defineEmits(['close'])

const typeLabel = computed(() => fileTypeLabel(props.fileName))

// Bytes come from the authorized endpoint and display via an object URL: the route
// needs the bearer token, so a plain <iframe src="/api/…"> could not authenticate.
// The object URL is released when the modal closes.
const previewUrl = ref('')
const previewKind = ref('')
const previewLoading = ref(false)
const previewError = ref('')

function clearPreview() {
  releaseObjectUrl(previewUrl.value)
  previewUrl.value = ''
  previewKind.value = ''
  previewLoading.value = false
  previewError.value = ''
}

/**
 * Loads the attached file for preview. Formats the browser cannot display in-app
 * skip the fetch and fall back to an explanatory message.
 */
async function loadPreview() {
  clearPreview()
  if (!props.fileName) return

  previewKind.value = previewKindOf(props.fileName)
  if (previewKind.value === 'unsupported') return

  previewLoading.value = true
  try {
    previewUrl.value = await fetchReportDocumentPreviewUrl(
      props.reportId,
      'terminal',
      props.fileName,
      props.documentsBasePath,
    )
  } catch (e) {
    previewError.value = 'The Terminal Report file could not be loaded for preview.'
  } finally {
    previewLoading.value = false
  }
}

function onPreviewError() {
  clearPreview()
  previewError.value = 'The Terminal Report file could not be displayed.'
}

// Download keeps the preview open and never touches the report record.
const downloading = ref(false)
const downloadError = ref('')

async function download() {
  if (!props.fileName || downloading.value) return
  downloading.value = true
  downloadError.value = ''
  try {
    await downloadReportDocument(props.reportId, 'terminal', props.fileName, props.documentsBasePath)
  } catch (e) {
    downloadError.value = 'Failed to download the Terminal Report. Please try again.'
  } finally {
    downloading.value = false
  }
}

function onKeydown(e) {
  if (e.key === 'Escape') emit('close')
}

onMounted(() => {
  window.addEventListener('keydown', onKeydown)
  loadPreview()
})

onBeforeUnmount(() => {
  window.removeEventListener('keydown', onKeydown)
  clearPreview()
})
</script>

<style scoped>
/* Chrome mirrors the report view modal: fixed overlay, white card, header with file
   name, Download and close. */
.modal-overlay {
  position: fixed;
  inset: 0;
  background: rgba(0, 0, 0, 0.5);
  display: flex;
  justify-content: center;
  align-items: flex-start;
  z-index: 200;
  padding: 24px;
  /* The modal card below owns the only scrollbar (and, with a PDF, the browser's
     viewer scrolls inside it). The overlay never scrolls, so a second scrollbar
     can never appear beside the card. */
  overflow-y: hidden;
}
.modal {
  background: #fff;
  width: 100%;
  max-width: 1000px;
  border-radius: 12px;
  max-height: 90vh;
  overflow-y: auto;
}
.modal-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 16px 20px;
  border-bottom: 1px solid #e2e8f0;
  position: sticky;
  top: 0;
  background: #fff;
}
.modal-header h2 {
  margin: 0;
  font-size: var(--ui-font-card-title);
}
.close-btn {
  width: 32px;
  height: 32px;
  border-radius: 8px;
  border: none;
  background: #f1f5f9;
  cursor: pointer;
}
.modal-body {
  padding: 16px 20px 24px;
}
/* Layout only; the action colours come from assets/actions.css. */
.btn-primary {
  padding: 12px 20px;
  border-radius: 8px;
  font-weight: var(--ui-weight-semibold);
  cursor: pointer;
}
.btn-primary:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}
.btn-secondary {
  padding: 12px 20px;
  border-radius: 8px;
  font-weight: var(--ui-weight-semibold);
  cursor: pointer;
}
/* Column layout: the header stays put and only the document area scrolls. The modal
   uses most of the viewport height (capped so it never leaves the screen). */
.modal-overlay--terminal .modal {
  /* Centre the modal vertically. Auto margins (instead of align-items: center)
     keep the top of the modal reachable if the overlay has to scroll on a very
     short viewport. */
  margin: auto 0;
}
.modal.modal--terminal {
  display: flex;
  flex-direction: column;
  overflow: hidden; /* the modal itself never scrolls */
  height: 90vh;
  height: 90dvh; /* dynamic viewport unit where supported (mobile toolbars) */
  /* 48px = the overlay's 24px padding above and below, so the modal can never
     extend beyond the screen. */
  max-height: calc(100vh - 48px);
  max-height: calc(100dvh - 48px);
}
.modal--terminal .modal-header {
  flex-shrink: 0;
  gap: 12px;
}
.modal--terminal .modal-body {
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  padding: 0; /* the preview area owns its own padding */
}
.modal--terminal .modal-header-text {
  min-width: 0;
}
.modal--terminal .modal-header h2 {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.modal-header-sub {
  margin: 3px 0 0;
  font-size: var(--ui-font-caption);
  color: var(--ui-text-muted);
}
.modal-header-actions {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 10px;
}
/* The document fills the modal body: PDFs scroll inside the iframe without moving the
   header, and images are contained (never stretched, cropped or distorted). */
.terminal-preview {
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
  background: #f8fafc;
}
.terminal-preview-state {
  flex: 1 1 auto;
  min-height: 0;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 14px;
  margin: 0;
  padding: 32px 24px;
  text-align: center;
  color: var(--ui-text-muted);
  font-size: var(--ui-font-body);
  line-height: var(--ui-line-body);
}
.terminal-preview-state--error {
  color: #dc2626;
}
.terminal-preview-text {
  max-width: 560px;
}
.terminal-preview-spinner {
  width: 22px;
  height: 22px;
  border: 3px solid #e2e8f0;
  border-top-color: #1c2145;
  border-radius: 50%;
  animation: terminalPreviewSpin 0.8s linear infinite;
}
@keyframes terminalPreviewSpin {
  to {
    transform: rotate(360deg);
  }
}
.terminal-preview-frame {
  flex: 1 1 auto;
  width: 100%;
  min-height: 0;
  border: 0;
  background: #fff;
}
.terminal-preview-image {
  flex: 1 1 auto;
  width: 100%;
  min-height: 0;
  padding: 16px;
  box-sizing: border-box;
  object-fit: contain;
}
/* A failed Download keeps the preview in place and reports itself above it. */
.terminal-preview-error {
  flex-shrink: 0;
  margin: 0;
  padding: 10px 20px;
  border-bottom: 1px solid #fecaca;
  background: #fef2f2;
  color: #dc2626;
  font-size: var(--ui-font-caption);
  font-weight: var(--ui-weight-semibold);
}

/* Small screens: header actions wrap below the file name and the document keeps the
   modal width (no horizontal overflow or distortion). */
@media (max-width: 640px) {
  .modal--terminal .modal-header {
    flex-wrap: wrap;
  }
  .modal--terminal .modal-header-text {
    min-width: 180px;
  }
  .terminal-preview-state {
    padding: 24px 16px;
  }
}
</style>
