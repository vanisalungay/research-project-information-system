import { computed, ref, watch } from 'vue'

export const DEFAULT_PAGE_SIZE = 10

export const PAGE_SIZE_OPTIONS = [10, 25, 50, 100]

/** Number of pages for `total` items at `pageSize`; at least one. */
export function pageCount(total, pageSize) {
  const size = Math.max(1, Number(pageSize) || 1)
  return Math.max(1, Math.ceil(Math.max(0, Number(total) || 0) / size))
}

/** 1-based index of the first item on the page (0 for an empty list). */
export function pageStart(page, pageSize, total) {
  if (!total) return 0
  return (clampPage(page, pageCount(total, pageSize)) - 1) * pageSize + 1
}

/** 1-based index of the last item on the page (0 for an empty list). */
export function pageEnd(page, pageSize, total) {
  if (!total) return 0
  return Math.min(clampPage(page, pageCount(total, pageSize)) * pageSize, total)
}

export function clampPage(page, pages) {
  const value = Math.trunc(Number(page)) || 1
  return Math.min(Math.max(1, value), Math.max(1, pages))
}

/** Page tokens: first, last, current and one neighbour each side; gaps are '…'. */
export function buildPageTokens(page, pages) {
  const last = Math.max(1, pages)
  const current = clampPage(page, last)
  const wanted = new Set([1, last, current - 1, current, current + 1])
  const numbers = [...wanted].filter((n) => n >= 1 && n <= last).sort((a, b) => a - b)
  const tokens = []
  numbers.forEach((number, index) => {
    if (index > 0 && number - numbers[index - 1] > 1) tokens.push('…')
    tokens.push(number)
  })
  return tokens
}

export function paginate(items, page, pageSize) {
  const list = Array.isArray(items) ? items : []
  const size = Math.max(1, Number(pageSize) || 1)
  const current = clampPage(page, pageCount(list.length, size))
  const start = (current - 1) * size
  return list.slice(start, start + size)
}

/* Client-side pagination for a computed list. The caller owns filtering: `items` is
   the already filtered/sorted list, so the total is the real filtered total. When the
   list shrinks the current page is clamped rather than showing an empty page. Call
   `reset()` when the search/filter criteria change. */
export function usePagination(items, { initialPageSize = DEFAULT_PAGE_SIZE } = {}) {
  const page = ref(1)
  const pageSize = ref(initialPageSize)
  const total = computed(() => (Array.isArray(items.value) ? items.value.length : 0))
  const pages = computed(() => pageCount(total.value, pageSize.value))
  const pageItems = computed(() => paginate(items.value, page.value, pageSize.value))
  const rangeStart = computed(() => pageStart(page.value, pageSize.value, total.value))
  const rangeEnd = computed(() => pageEnd(page.value, pageSize.value, total.value))

  watch(total, () => {
    page.value = clampPage(page.value, pages.value)
  })

  const setPage = (value) => {
    page.value = clampPage(value, pages.value)
  }
  const setPageSize = (value) => {
    pageSize.value = Math.max(1, Number(value) || DEFAULT_PAGE_SIZE)
    page.value = 1
  }
  const reset = () => {
    page.value = 1
  }

  return {
    page,
    pageSize,
    total,
    pages,
    pageItems,
    rangeStart,
    rangeEnd,
    setPage,
    setPageSize,
    reset,
  }
}
