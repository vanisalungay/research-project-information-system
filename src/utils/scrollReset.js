/**
 * Resets the scroll position of the element that actually scrolls in the authenticated
 * app shell. DefaultLayout.vue pins the body (.app-layout 100vh/overflow hidden) and
 * scrolls `main.app-content` instead; that region persists across route changes and
 * carries its scrollTop over, so resetting the window alone does not work. DOM access
 * is injectable for tests.
 */

/** Selector of the scrollable content region of the authenticated layout. */
export const CONTENT_SCROLL_SELECTOR = 'main.app-content'

/** Selectors of earlier shells, still checked as a fallback. */
export const LEGACY_CONTENT_SCROLL_SELECTORS = ['main.content']

function defaultDocument() {
  return typeof document === 'undefined' ? null : document
}

function defaultWindow() {
  return typeof window === 'undefined' ? null : window
}

/**
 * The scroll container of the current layout, or null when there is none.
 *
 * @param {Document|null} root document to query (injectable for tests)
 * @returns {HTMLElement|null}
 */
export function getScrollContainer(root = defaultDocument()) {
  if (!root || typeof root.querySelector !== 'function') return null

  const container = root.querySelector(CONTENT_SCROLL_SELECTOR)
  if (container) return container

  for (const selector of LEGACY_CONTENT_SCROLL_SELECTORS) {
    const legacy = root.querySelector(selector)
    if (legacy) return legacy
  }

  return null
}

/**
 * Scrolls the layout's content region (and document/window fallbacks) back to the top.
 * Instant jump, never an animation, so content is in view on first paint.
 *
 * @param {Document|null} root document to use (injectable for tests)
 * @param {Window|null} win window to use (injectable for tests)
 */
export function resetScrollPosition(root = defaultDocument(), win = defaultWindow()) {
  const container = getScrollContainer(root)
  if (container) {
    container.scrollTop = 0
    container.scrollLeft = 0
  }

  // Fallback for layouts/pages that scroll the document instead of the layout's
  // content region (e.g. the public pages without the side navigation).
  const scrolling = root?.scrollingElement || root?.documentElement
  if (scrolling) {
    scrolling.scrollTop = 0
    scrolling.scrollLeft = 0
  }

  if (win && typeof win.scrollTo === 'function') {
    // The two-argument form of scrollTo is always an instant jump.
    win.scrollTo(0, 0)
  }
}
