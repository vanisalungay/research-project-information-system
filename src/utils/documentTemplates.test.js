/**
 * documentTemplates.test.js
 * ---------------------------------------------------------------------------
 * Covers the helpers behind the dynamically managed templates (Dean endorsement
 * letter, Line-Item Budget, Special Order): the shared copy, the client-side file
 * guard and the message extraction. The actual authorization and the PDF
 * signature check live on the backend and are tested there.
 *
 * Run with: npm test
 */
import test from 'node:test'
import assert from 'node:assert/strict'

import {
  DOCUMENT_TEMPLATE_TYPE,
  TEMPLATE_EMPTY_INSTRUCTION,
  TEMPLATE_EMPTY_MESSAGE,
  TEMPLATE_MAX_BYTES,
  TEMPLATE_MAX_LABEL,
  TEMPLATE_REPLACE_NOTICE,
  TEMPLATE_REPLACE_SUCCESS,
  TEMPLATE_TITLES,
  TEMPLATE_UPLOAD_NOTICE,
  TEMPLATE_UPLOAD_SUCCESS,
  formatFileSize,
  formatTemplateDate,
  templateErrorMessage,
  templateTitleOf,
  validateTemplateFile,
} from './documentTemplates.js'

const pdf = (overrides = {}) => ({
  name: 'template.pdf',
  type: 'application/pdf',
  size: 1024,
  ...overrides,
})

test('the three template types have a title, a replace notice and a success message', () => {
  const types = [
    DOCUMENT_TEMPLATE_TYPE.DEAN_ENDORSEMENT,
    DOCUMENT_TEMPLATE_TYPE.LIB,
    DOCUMENT_TEMPLATE_TYPE.SPECIAL_ORDER,
  ]
  assert.deepEqual(types, ['dean-endorsement', 'lib', 'special-order'])
  for (const type of types) {
    assert.ok(TEMPLATE_TITLES[type], `missing title for ${type}`)
    assert.ok(TEMPLATE_REPLACE_NOTICE[type], `missing replace notice for ${type}`)
    assert.ok(TEMPLATE_REPLACE_SUCCESS[type], `missing success message for ${type}`)
  }
  // The confirmation always says that already issued/submitted documents are untouched.
  assert.match(TEMPLATE_REPLACE_NOTICE['dean-endorsement'], /remain unchanged/)
  assert.match(TEMPLATE_REPLACE_NOTICE.lib, /remain unchanged/)
  assert.match(TEMPLATE_REPLACE_NOTICE['special-order'], /remain unchanged/)
})

test('the initial upload has its own confirmation, success and empty-state copy', () => {
  const types = [
    DOCUMENT_TEMPLATE_TYPE.DEAN_ENDORSEMENT,
    DOCUMENT_TEMPLATE_TYPE.LIB,
    DOCUMENT_TEMPLATE_TYPE.SPECIAL_ORDER,
  ]
  for (const type of types) {
    assert.ok(TEMPLATE_UPLOAD_NOTICE[type], `missing upload notice for ${type}`)
    assert.ok(TEMPLATE_UPLOAD_SUCCESS[type], `missing upload success for ${type}`)
    assert.ok(TEMPLATE_EMPTY_INSTRUCTION[type], `missing empty instruction for ${type}`)
    // The first upload becomes the active template...
    assert.match(TEMPLATE_UPLOAD_NOTICE[type], /become the active/)
    // ...and the success message says so too.
    assert.match(TEMPLATE_UPLOAD_SUCCESS[type], /now active/)
  }
  assert.equal(TEMPLATE_EMPTY_MESSAGE, 'No active template available.')
  // Each empty state names the authorized role that must upload the first file.
  assert.match(TEMPLATE_EMPTY_INSTRUCTION['dean-endorsement'], /Dean must upload/)
  assert.match(TEMPLATE_EMPTY_INSTRUCTION.lib, /RPS Administrator must upload/)
  assert.match(TEMPLATE_EMPTY_INSTRUCTION['special-order'], /Chancellor's Office must upload/)
  // A template upload never issues a Special Order nor approves a proposal.
  assert.match(TEMPLATE_UPLOAD_NOTICE['special-order'], /no proposal is approved/)
})

test('templateTitleOf falls back for an unknown type', () => {
  assert.equal(templateTitleOf('lib'), 'Line-Item Budget Template')
  assert.equal(templateTitleOf('unknown', 'Fallback.pdf'), 'Fallback.pdf')
  assert.equal(templateTitleOf('unknown'), 'Document Template')
})

test('validateTemplateFile accepts a PDF within the size limit', () => {
  assert.equal(validateTemplateFile(pdf()), '')
  // A browser that leaves the type empty is judged by the extension.
  assert.equal(validateTemplateFile(pdf({ type: '' })), '')
})

test('validateTemplateFile rejects a missing, non-PDF, empty or oversized file', () => {
  assert.equal(validateTemplateFile(null), 'Choose a PDF file to upload as the template.')
  assert.match(validateTemplateFile(pdf({ name: 'template.docx', type: '' })), /must be a PDF/)
  assert.match(validateTemplateFile(pdf({ type: 'application/msword' })), /must be a PDF/)
  assert.match(validateTemplateFile(pdf({ size: 0 })), /empty/)
  const oversized = validateTemplateFile(pdf({ size: TEMPLATE_MAX_BYTES + 1 }))
  assert.match(oversized, /10 MB or smaller/)
  // Exactly 10 MB is allowed; the backend repeats the same ceiling.
  assert.equal(validateTemplateFile(pdf({ size: TEMPLATE_MAX_BYTES })), '')
  assert.equal(TEMPLATE_MAX_LABEL, '10 MB')
})

test('formatFileSize picks a readable unit', () => {
  assert.equal(formatFileSize(0), '0 KB')
  assert.equal(formatFileSize(512), '512 B')
  assert.equal(formatFileSize(2048), '2.0 KB')
  assert.equal(formatFileSize(5 * 1024 * 1024), '5.0 MB')
})

test('formatTemplateDate formats a valid timestamp and hides an invalid one', () => {
  assert.equal(formatTemplateDate(''), '')
  assert.equal(formatTemplateDate('not-a-date'), '')
  assert.match(formatTemplateDate('2026-01-05T10:00:00Z'), /2026/)
})

test('templateErrorMessage prefers the server reason, then the fallback', () => {
  assert.equal(
    templateErrorMessage({ response: { data: { error: 'Only the Dean may replace this.' } } }),
    'Only the Dean may replace this.',
  )
  assert.equal(templateErrorMessage({ response: { data: 'Plain reason' } }), 'Plain reason')
  assert.equal(
    templateErrorMessage({ response: { data: { error: '  ' } } }, 'Fallback'),
    'Fallback',
  )
  assert.equal(
    templateErrorMessage(new Error('network')),
    'The template could not be updated. Try again.',
  )
  assert.equal(templateErrorMessage(new Error('network'), 'Custom'), 'Custom')
})

test('templateErrorMessage never shows a stock reason phrase in place of an actionable one', () => {
  // A stock Spring 404 body must not surface as "Not Found": an empty scope is an
  // empty state (HTTP 200, no active version), never inferred from this error.
  const notFound = templateErrorMessage({
    response: { status: 404, data: { error: 'Not Found', status: 404 } },
  })
  assert.notEqual(notFound, 'Not Found')
  assert.match(notFound, /could not be found/)
  assert.match(notFound, /Retry/)

  assert.match(
    templateErrorMessage({ response: { status: 401, data: { error: 'Unauthorized' } } }),
    /session has expired/,
  )
  assert.match(
    templateErrorMessage({ response: { status: 403, data: { error: 'Forbidden' } } }),
    /not allowed/,
  )
  assert.equal(
    templateErrorMessage({ response: { status: 413, data: { error: 'Payload Too Large' } } }),
    `The template must be ${TEMPLATE_MAX_LABEL} or smaller.`,
  )
  assert.match(
    templateErrorMessage({ response: { status: 500, data: { error: 'Internal Server Error' } } }),
    /unavailable/,
  )
  // A plain string stock body is filtered the same way.
  assert.match(templateErrorMessage({ response: { status: 404, data: 'Not Found' } }), /Retry/)
  // A genuine backend reason is still shown verbatim.
  assert.equal(
    templateErrorMessage({
      response: { status: 400, data: { error: 'The template must be a PDF file.' } },
    }),
    'The template must be a PDF file.',
  )
})
