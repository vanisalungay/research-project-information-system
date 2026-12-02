/**
 * deanPages.test.js
 * ---------------------------------------------------------------------------
 * Guards the two Dean screens: the Dean dashboard (views/Dashboard/DeanDashboard.vue) and
 * the Dean's endorsement requests (views/Dean/DeanEndorsementRequests.vue).
 *
 * They are Vue components, so nothing type-checks the things that made them look wrong: the
 * width cap that left a large empty area on the right of both pages, a table that could be
 * clipped instead of scrolled on a narrow screen, and a table header whose label colour was
 * unreadable on the blue band the application paints behind it. The files are read as text
 * here - the technique proponentDashboard.test.js and navigation.test.js already use - and
 * each check states the mistake it prevents.
 *
 * Run with: npm test
 */
import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'

const read = (path) => readFileSync(fileURLToPath(new URL(path, import.meta.url)), 'utf8')

/** The two pages this test covers, and the stylesheet section that polishes them. */
const DEAN_PAGES = [
  { name: 'the Dean dashboard', file: '../views/Dashboard/DeanDashboard.vue' },
  { name: "the Dean's endorsement requests", file: '../views/Dean/DeanEndorsementRequests.vue' },
]

const STYLES = read('../assets/endorsement.css')

test('both Dean pages fill the width the shell gives them', () => {
  // .end-page alone caps a page at 1040px, which is what left the large empty area on the
  // right of these two pages on any wide screen. The fluid modifier is what prevents that;
  // the Dean modifier is what keeps the polish below scoped to these pages only.
  for (const page of DEAN_PAGES) {
    assert.match(
      read(page.file),
      /class="end-page end-page--fluid end-page--dean"/,
      `${page.name} must keep the full-width modifier`,
    )
  }

  // No page-level width cap may be reintroduced for the Dean pages.
  assert.ok(
    !/\.end-page--dean\s*\{[^}]*max-width/.test(STYLES),
    'the Dean pages must not cap their own width',
  )
})

test('every Dean table scrolls inside its own card', () => {
  // .end-page--fluid gives the tables a 720px minimum width. Without a scroll container the
  // overflow would be clipped by the shell (overflow: hidden) instead of scrolled.
  for (const page of DEAN_PAGES) {
    const source = read(page.file)
    assert.ok(source.includes('end-table-scroll'), `${page.name} must wrap its tables`)
    assert.ok(
      !/<table[^>]*class="[^"]*end-card/.test(source),
      `${page.name} must keep the card on the wrapper, not on the table itself`,
    )
  }
})

test('the endorsement request table pages its rows with the shared pager', () => {
  // The list endpoint returns every request in the Dean's scope, so an unbounded table
  // grew with the term. The page uses the shared pager, which starts at ten rows.
  const source = read('../views/Dean/DeanEndorsementRequests.vue')

  assert.match(source, /const pageSize = ref\(10\)/, 'the table must start at ten rows per page')
  assert.match(source, /v-for="request in pagedRequests"/, 'the table must render only a page')
  assert.match(
    source,
    /filteredRequests\.value\.slice\(start, start \+ pageSize\.value\)/,
    'the visible rows must be a slice of the filtered result set',
  )
  assert.match(source, /<PaginationBar/, 'the shared pager must be rendered')
  assert.match(source, /:page-size="pageSize"/, 'the pager must show the selected size')
  assert.match(source, /@update:page="goToPage"/, 'the pager drives page navigation')
  assert.match(source, /@update:page-size="setPageSize"/, 'the rows-per-page control is wired')
  // A new filter result starts on page 1, or a short result could open on an empty page.
  assert.match(
    source,
    /async function load\(\)[\s\S]*?page\.value = 1/,
    'loading a new result set must reset the page',
  )
})

test('the search filters the whole result set before it is paged', () => {
  // The endpoint returns every request in the Dean's scope, so searching the already-paged
  // slice would miss matches on later pages. The search must run on `requests` first and
  // only the matches are sliced for the table and counted by the pager.
  const source = read('../views/Dean/DeanEndorsementRequests.vue')

  assert.match(
    source,
    /const filteredRequests = computed\(\(\) =>\s*filterEndorsementRequests\(requests\.value, searchQuery\.value\)/,
    'the search must filter the complete result set',
  )
  assert.match(
    source,
    /v-model="searchQuery"/,
    'the toolbar must bind the search box',
  )
  assert.match(
    source,
    /:total="filteredRequests\.length"/,
    'the pager must count the matching requests, not the whole list',
  )
  assert.match(
    source,
    /filteredRequests\.length === 0/,
    'an unmatched query must show its own empty state',
  )
  assert.match(
    source,
    /watch\(searchQuery[^)]*\)[\s\S]*?page\.value = 1/,
    'a changed query must return to the first page of the new matches',
  )
})

test("the Dean request list offers the way back to the Dean dashboard", () => {
  // The list is reachable from the dashboard, from the sidebar and from a notification, so
  // the control names the dashboard route explicitly instead of relying on browser history.
  const source = read('../views/Dean/DeanEndorsementRequests.vue')

  assert.match(source, /import BackButton from '@\/components\/BackButton\.vue'/, 'the shared Back control must be used')
  assert.match(
    source,
    /<BackButton label="Back to Dashboard" to="\/dean-dashboard" \/>/,
    'the button must return to the Dean dashboard route',
  )
  // The control belongs at the top left of the content area: it comes before the page
  // heading and the header stacks it left-aligned, never right-aligned.
  assert.ok(
    source.indexOf('<BackButton') < source.indexOf('<h2>'),
    'the Back control must sit above the page heading',
  )
  assert.match(
    source,
    /\.dean-page-header\s*\{[^}]*flex-direction:\s*column;[^}]*align-items:\s*flex-start;/,
    'the header must place the Back control on the left',
  )
})

test('the table header is readable on the blue band behind it', () => {
  // The shared .end-table th rule defaults to a dark label on a light band. The Dean
  // pages paint their own navy band and set the pair explicitly, so the label stays
  // white whatever the default does.
  const header = /\.end-page--dean \.end-table thead th\s*\{([^}]*)\}/.exec(STYLES)
  assert.ok(header, 'the Dean table header rule must exist')
  assert.match(header[1], /background:\s*#3c3b6e/, 'the header must keep the blue band')
  assert.match(header[1], /color:\s*#ffffff/, 'the header label must be white on that blue')
})

test('the corrected text colours are the darker, readable ones', () => {
  assert.match(
    STYLES,
    /\.end-page--dean \.end-subtitle\s*\{[^}]*color:\s*#475569/,
    'the description must clear the WCAG AA floor on the content background',
  )
  assert.match(
    STYLES,
    /\.end-page--dean \.end-muted\s*\{[^}]*color:\s*var\(--ui-text-muted\)/,
    'the muted metadata must use the readable muted token',
  )
})

test('the shared endorsement styles stay untouched', () => {
  // Every rule the Dean section adds is scoped to .end-page--dean, and the shared page cap
  // must remain what the other endorsement screens are laid out with.
  assert.match(
    STYLES,
    /\.end-page \{[^}]*max-width:\s*1040px;?[^}]*\}/,
    'the shared .end-page cap must be unchanged',
  )
  assert.match(
    STYLES,
    /\.end-page--fluid \{\s*max-width: none;?\s*\}/,
    'the full-width modifier must stay as it is',
  )
})
