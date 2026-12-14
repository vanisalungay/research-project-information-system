/**
 * Print / PDF export of a completed Terminal Report via documentExport.js
 * (`printDocument`). Reuses the rendered document and inlines the same stylesheets so
 * print and screen never diverge.
 */
import printCss from '@/assets/print.css?raw'
import terminalCss from '@/assets/terminalReportDocument.css?raw'
import { printDocument } from '@/utils/documentExport'
import { buildTerminalReportPrintHtml } from '@/utils/terminalReportDocument'

/** Global print guard + the Terminal Report document styling. */
const TERMINAL_REPORT_CSS = [printCss, terminalCss].join('\n')

/**
 * US Letter pages with zero print margins: the sheet carries the page padding, so footer
 * page numbers land where the document shows them. Declared after the application print
 * guard so it takes precedence.
 */
const TERMINAL_REPORT_PAGE_CSS = `
@page {
  size: letter;
  margin: 0;
}
`

/**
 * Prints the rendered Terminal Report (`.doc-scroll`) or saves it as PDF through the
 * browser's print dialog. An absent element resolves to false instead of opening an
 * empty dialog.
 */
export function printTerminalReport({ title, element }) {
  if (!element) return Promise.resolve(false)
  const html = buildTerminalReportPrintHtml({
    title,
    bodyHtml: element.innerHTML,
    css: `${TERMINAL_REPORT_CSS}\n${TERMINAL_REPORT_PAGE_CSS}`,
  })
  return printDocument({ title, html })
}
