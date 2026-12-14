import { ref, reactive } from 'vue'

/* Programmatic alert/confirm dialogs. In <script setup>:
 *   const { dialogState, showAlert, showConfirm } = useDialog()
 * Render <ConfirmDialog v-bind="dialogState" ... /> with the state handlers. */
export function useDialog() {
  const dialogState = reactive({
    show: false,
    type: 'info',        // 'info' | 'success' | 'warning' | 'error' | 'danger'
    variant: 'alert',    // 'alert' | 'confirm'
    title: '',
    message: '',
    confirmText: 'OK',
    cancelText: 'Cancel',
    loadingText: 'Processing...',
    loading: false,
    closeOnOverlay: false,
    onConfirm: () => {},
    onCancel: () => {}
  })

  /** Shows an alert (OK only); resolves when dismissed. */
  function showAlert(message, options = {}) {
    return new Promise((resolve) => {
      dialogState.type = options.type || 'info'
      dialogState.variant = 'alert'
      dialogState.title = options.title || getDefaultTitle(options.type || 'info')
      dialogState.message = message
      dialogState.confirmText = options.confirmText || 'OK'
      dialogState.loading = false
      dialogState.closeOnOverlay = false
      dialogState.onConfirm = () => {
        dialogState.show = false
        resolve()
      }
      dialogState.onCancel = () => {
        dialogState.show = false
        resolve()
      }
      dialogState.show = true
    })
  }

  /** Shows a confirm dialog (Cancel/Confirm); resolves to true or false. */
  function showConfirm(message, options = {}) {
    return new Promise((resolve) => {
      dialogState.type = options.type || 'warning'
      dialogState.variant = 'confirm'
      dialogState.title = options.title || 'Confirm Action'
      dialogState.message = message
      dialogState.confirmText = options.confirmText || 'Confirm'
      dialogState.cancelText = options.cancelText || 'Cancel'
      dialogState.loading = false
      dialogState.closeOnOverlay = false
      dialogState.onConfirm = () => {
        dialogState.show = false
        resolve(true)
      }
      dialogState.onCancel = () => {
        dialogState.show = false
        resolve(false)
      }
      dialogState.show = true
    })
  }

  function getDefaultTitle(type) {
    switch (type) {
      case 'success': return 'Success'
      case 'warning': return 'Warning'
      case 'error':
      case 'danger': return 'Error'
      default: return 'Notice'
    }
  }

  return {
    dialogState,
    showAlert,
    showConfirm
  }
}