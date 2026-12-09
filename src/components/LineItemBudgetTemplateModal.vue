<template>
  <Teleport to="body">
    <div class="budget-template-overlay" @click.self="emit('close')">
      <div
        class="budget-template-modal"
        role="dialog"
        aria-modal="true"
        aria-labelledby="line-item-budget-template-title"
      >
        <!-- HEADER: title, file name, Download and the close icon -->
        <header class="budget-template-header">
          <div class="budget-template-heading">
            <h2 id="line-item-budget-template-title">{{ title }}</h2>
            <p class="budget-template-file">{{ loading ? 'Loading…' : fileLine }}</p>
          </div>
          <div class="budget-template-header-actions">
            <button
              class="btn-download"
              :disabled="
                loading || downloading || Boolean(loadError) || !activeVersion || activeFileMissing
              "
              @click="downloadTemplate"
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
              class="close-btn"
              aria-label="Close template preview"
              @click="emit('close')"
            >
              ✕
            </button>
          </div>
        </header>

        <!-- BODY: the active template itself, fetched from the backend and rendered in
             place. This is the modal's only scroll area; with a PDF the viewer inside
             the frame scrolls instead. -->
        <div
          class="budget-template-body"
          :class="{ 'is-preview': showPreview, 'is-text': !showPreview }"
        >
          <p v-if="loading" class="budget-template-state">Loading the Line-Item Budget template…</p>
          <div v-else-if="loadError" class="budget-template-state">
            <p role="alert">{{ loadError }}</p>
            <button class="btn-secondary" @click="loadTemplate">Retry</button>
          </div>
          <div v-else-if="!activeVersion" class="budget-template-state">
            <p class="budget-template-empty-title">{{ TEMPLATE_EMPTY_MESSAGE }}</p>
            <p>{{ emptyInstruction }}</p>
            <p>
              Once the RPS Administrator uploads the official blank form, it appears here and can be
              downloaded.
            </p>
          </div>
          <template v-else>
            <iframe
              v-if="previewUrl"
              class="budget-template-frame"
              :src="previewUrl"
              :title="title"
            ></iframe>
            <div v-else class="budget-template-state">
              <p class="budget-template-preview-error" role="alert">
                {{ previewError || 'The template preview could not be loaded.' }}
              </p>
              <p v-if="activeFileMissing">
                The official blank form is still recorded as active, but its stored file is
                missing from the server. Contact the RPS Administrator so it can be uploaded again.
              </p>
              <p v-else>Use Download to open the active template in your PDF viewer.</p>
              <button class="btn-secondary" @click="loadPreview">Retry preview</button>
            </div>
          </template>
        </div>
        <p v-if="actionError" class="budget-template-error" role="alert">{{ actionError }}</p>

        <!-- FOOTER: an always visible Close action besides the header icon -->
        <footer class="budget-template-footer">
          <button class="btn-close btn-secondary" @click="emit('close')">Close</button>
        </footer>
      </div>
    </div>
  </Teleport>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import {
  DOCUMENT_TEMPLATE_TYPE,
  TEMPLATE_EMPTY_INSTRUCTION,
  TEMPLATE_EMPTY_MESSAGE,
  fetchDocumentTemplate,
  fetchDocumentTemplateBlob,
  formatTemplateDate,
  saveTemplateBlob,
  templateErrorMessage,
} from '@/utils/documentTemplates'
import {
  LINE_ITEM_BUDGET_TEMPLATE_FALLBACK_FILE_NAME,
  LINE_ITEM_BUDGET_TEMPLATE_TITLE,
} from '@/utils/budgetTemplate'

/**
 * Read-only viewer for the active Line-Item Budget template of the Create
 * Proposal form (section 25).
 *
 * The template is not a file shipped with the frontend any more: the modal asks the
 * backend for the template that is active right now and renders those bytes in an
 * iframe, so a replacement made by the administrator is visible immediately, with no
 * rebuild or redeploy. Download uses the same authenticated endpoint.
 *
 * The modal is teleported to <body> so it is never clipped by the Create Proposal
 * modal it is opened from, and Escape closes it like the other modals of the app.
 * Nothing here edits the proposal: the template is reference material only.
 */
const props = defineProps({
  /** Modal title. */
  title: { type: String, default: LINE_ITEM_BUDGET_TEMPLATE_TITLE },
})

const emit = defineEmits(['close'])

const loading = ref(true)
const loadError = ref('')
const actionError = ref('')
const downloading = ref(false)
/** Metadata of the active LIB template; null activeVersion means none was uploaded. */
const meta = ref(null)
const previewError = ref('')
/** Original file name of the active version, shown in the header. */
const fileName = ref(LINE_ITEM_BUDGET_TEMPLATE_FALLBACK_FILE_NAME)
/** Object URL of the downloaded bytes, never a server path. */
const previewUrl = ref('')

const closeIconRef = ref(null)

const activeVersion = computed(() => meta.value?.activeVersion || null)
/**
 * The active version exists but its stored PDF is gone. This is a retrieval error,
 * not the empty state: the proponent cannot upload a template, so the modal names
 * the missing file and points to the RPS Administrator.
 */
const activeFileMissing = computed(() => Boolean(meta.value?.activeFileMissing))
const showPreview = computed(() => Boolean(previewUrl.value) && !loading.value && !loadError.value)
const emptyInstruction = computed(
  () =>
    TEMPLATE_EMPTY_INSTRUCTION[DOCUMENT_TEMPLATE_TYPE.LIB] ||
    'The RPS Administrator must upload the official blank Line-Item Budget form.',
)
const fileLine = computed(() => {
  const version = activeVersion.value
  if (!version) return TEMPLATE_EMPTY_MESSAGE
  const updated = formatTemplateDate(version.createdAt)
  return [
    `Filename: ${version.originalFileName || fileName.value}`,
    updated ? `Last Updated: ${updated}` : '',
    activeFileMissing.value ? 'File missing on server' : '',
  ]
    .filter(Boolean)
    .join(' · ')
})

function releasePreview() {
  if (previewUrl.value) {
    URL.revokeObjectURL(previewUrl.value)
    previewUrl.value = ''
  }
}

/** Fetch the metadata first; only an active template has bytes to preview. */
async function loadTemplate() {
  releasePreview()
  loading.value = true
  loadError.value = ''
  previewError.value = ''
  try {
    meta.value = await fetchDocumentTemplate(DOCUMENT_TEMPLATE_TYPE.LIB)
  } catch (error) {
    loadError.value = templateErrorMessage(
      error,
      'The Line-Item Budget template could not be loaded. Try again.',
    )
    loading.value = false
    return
  }
  fileName.value =
    activeVersion.value?.originalFileName || LINE_ITEM_BUDGET_TEMPLATE_FALLBACK_FILE_NAME
  loading.value = false
  if (activeVersion.value) {
    await loadPreview()
  }
}

async function loadPreview() {
  releasePreview()
  previewError.value = ''
  try {
    const blob = await fetchDocumentTemplateBlob(DOCUMENT_TEMPLATE_TYPE.LIB)
    previewUrl.value = URL.createObjectURL(new Blob([blob], { type: 'application/pdf' }))
  } catch (error) {
    previewError.value = templateErrorMessage(
      error,
      'The Line-Item Budget template preview could not be loaded. Try again.',
    )
  }
}

async function downloadTemplate() {
  downloading.value = true
  actionError.value = ''
  try {
    const blob = await fetchDocumentTemplateBlob(DOCUMENT_TEMPLATE_TYPE.LIB, { download: true })
    saveTemplateBlob(blob, fileName.value)
  } catch (error) {
    actionError.value = templateErrorMessage(
      error,
      'The Line-Item Budget template could not be downloaded. Try again.',
    )
  } finally {
    downloading.value = false
  }
}

// Escape closes the modal, like the other modals in the application.
function onKeydown(e) {
  if (e.key === 'Escape') emit('close')
}

/**
 * While the modal is open the page behind it does not scroll: only the modal's own
 * area (or the PDF viewer inside the frame) scrolls, so there is never a second,
 * competing scrollbar. The previous value is restored verbatim on close.
 */
let previousBodyOverflow = ''

onMounted(async () => {
  window.addEventListener('keydown', onKeydown)
  previousBodyOverflow = document.body.style.overflow
  document.body.style.overflow = 'hidden'
  // Move the focus into the dialog so the keyboard (and Escape) reaches it.
  await nextTick()
  closeIconRef.value?.focus?.()
  await loadTemplate()
})

onBeforeUnmount(() => {
  window.removeEventListener('keydown', onKeydown)
  document.body.style.overflow = previousBodyOverflow
  releasePreview()
})
</script>

<style scoped>
/* ============================================================
   Line-Item Budget template viewer
   The chrome mirrors the other document modals of the application: fixed
   overlay, white card, and a header holding the title, the file name, the
   Download action and the close button. It is teleported to <body>, so it also
   covers the Create Proposal modal it is opened from.
   ============================================================ */
.budget-template-overlay {
  position: fixed;
  inset: 0;
  z-index: 1200; /* above the Create Proposal modal (1000) and its criteria modal (1100) */
  display: flex;
  justify-content: center;
  align-items: center;
  padding: 20px;
  background: rgba(15, 23, 42, 0.7);
  backdrop-filter: blur(4px);
}

.budget-template-modal {
  display: flex;
  flex-direction: column;
  width: 100%;
  max-width: 1000px;
  /* The modal takes about 90% of the viewport height so most of the template is
     readable at once, and it stays inside the screen: the max-height below keeps
     it within the overlay's 20px padding above and below (100vh - 40px), and the
     header, the scrolling template area and the footer share that height. */
  height: 90vh;
  height: 90dvh; /* dynamic viewport unit where supported (mobile toolbars) */
  max-height: calc(100vh - 40px);
  max-height: calc(100dvh - 40px);
  background: #fff;
  border-radius: 16px;
  box-shadow: 0 25px 50px -12px rgba(0, 0, 0, 0.25);
  overflow: hidden; /* the modal itself never scrolls - the template area does */
}

/* ===== HEADER ===== */
.budget-template-header {
  flex-shrink: 0;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  padding: 18px 24px;
  background: #fff;
  border-bottom: 1px solid #e2e8f0;
}

.budget-template-heading {
  min-width: 0;
}

.budget-template-heading h2 {
  margin: 0;
  font-size: var(--ui-font-card-title);
  font-weight: var(--ui-weight-semibold);
  color: #0f172a;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.budget-template-file {
  margin: 3px 0 0;
  font-size: var(--ui-font-caption);
  color: var(--ui-text-muted);
}

.budget-template-header-actions {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 10px;
}

/* Layout only; the action colours are global (assets/actions.css). */
.btn-download {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 8px 14px;
  border-radius: 8px;
  font-size: var(--ui-control-font-md);
  font-weight: var(--ui-weight-semibold);
  text-decoration: none;
  cursor: pointer;
  transition: all 0.15s;
}

.close-btn {
  width: 36px;
  height: 36px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: none;
  border: none;
  border-radius: 8px;
  font-size: var(--ui-icon-xl);
  color: #94a3b8;
  cursor: pointer;
  transition: all 0.15s;
}

.close-btn:hover {
  background: #f1f5f9;
  color: #475569;
}

.close-btn:focus-visible,
.btn-download:focus-visible,
.btn-close:focus-visible {
  outline: 2px solid #4f46e5;
  outline-offset: 2px;
}

/* ===== TEMPLATE AREA =====
   The template fills the modal body: the PDF is rendered by the browser's own
   viewer inside the iframe (it scrolls internally), while an image or the
   fallback message can scroll in this area on a short screen. */
/* Exactly one scroll region at a time: with a PDF the browser's viewer inside the
   frame scrolls and this area clips; while loading, empty, failed or listing the
   version history there is no frame, so this area scrolls instead. Both states
   keep the header and footer in place. */
.budget-template-body {
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
  background: #f8fafc;
}

.budget-template-body.is-preview {
  overflow: hidden;
}

.budget-template-body.is-text {
  overflow-y: auto;
  overscroll-behavior: contain;
}

.budget-template-frame {
  flex: 1 1 auto;
  width: 100%;
  min-height: 0;
  border: 0;
  background: #fff;
}

.budget-template-state {
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
  margin: 0;
  padding: 32px 24px;
  text-align: center;
  font-size: var(--ui-font-body);
  line-height: var(--ui-line-body);
  color: var(--ui-text-muted);
}

.budget-template-state p {
  margin: 0;
  max-width: 56ch;
}

.budget-template-empty-title {
  font-size: var(--ui-font-card-title);
  font-weight: var(--ui-weight-semibold);
  color: #0f172a;
}

.budget-template-preview-error {
  color: #991b1b;
}

.budget-template-state .btn-secondary {
  margin-top: 4px;
}

/* A failed Download is reported in place and never replaces the visible template. */
.budget-template-error {
  flex-shrink: 0;
  margin: 0;
  padding: 10px 24px;
  background: #fef2f2;
  border-top: 1px solid #fecaca;
  color: #991b1b;
  font-size: var(--ui-font-caption);
}

@media (prefers-color-scheme: dark) {
  .budget-template-error {
    background: #450a0a;
    border-top-color: #7f1d1d;
    color: #fecaca;
  }
}

/* ===== FOOTER ===== */
.budget-template-footer {
  flex-shrink: 0;
  display: flex;
  justify-content: flex-end;
  padding: 14px 24px;
  background: #fff;
  border-top: 1px solid #e2e8f0;
}

.btn-close {
  padding: 10px 20px;
  border-radius: 8px;
  font-size: var(--ui-icon-xl);
  font-weight: var(--ui-weight-semibold);
  font-family: inherit;
  cursor: pointer;
  transition: all 0.15s;
}

/* Small screens: the header actions wrap below the title instead of squeezing it
   away, the modal keeps its padding tight and Close spans the footer width. The
   90vh height still applies - only the cap is tightened to the overlay's 8px
   padding, so the modal can never extend beyond a short viewport. */
@media (max-width: 640px) {
  .budget-template-overlay {
    padding: 8px;
  }
  .budget-template-modal {
    max-height: calc(100vh - 16px);
    max-height: calc(100dvh - 16px);
  }
  .budget-template-header {
    flex-wrap: wrap;
    padding: 14px 16px;
  }
  .budget-template-heading {
    min-width: 160px;
  }
  .budget-template-footer {
    padding: 12px 16px;
  }
  .btn-close {
    width: 100%;
  }
}
</style>
