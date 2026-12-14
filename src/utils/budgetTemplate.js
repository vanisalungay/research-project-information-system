/**
 * Labels for the Line-Item Budget section of the Create Proposal form (section 25).
 * The official template is managed by the administrator and fetched from
 * `/api/document-templates/lib`; no frontend file is the source of truth.
 */

/** Exact instruction shown above the "View Line-Item Budget Template" button. */
export const LINE_ITEM_BUDGET_INSTRUCTION =
  'Please use and follow the official Line-Item Budget Template provided above when preparing your proposed budget. Once completed, upload your filled-out budget file below.'

/** Label of the button that opens the template viewer modal. */
export const LINE_ITEM_BUDGET_TEMPLATE_BUTTON_LABEL = 'View Line-Item Budget Template'

/** Title of the template viewer modal. */
export const LINE_ITEM_BUDGET_TEMPLATE_TITLE = 'Line-Item Budget Template'

/**
 * Name used only if the active version's metadata cannot be read. The real name is
 * the original file name of the active template version returned by the backend.
 */
export const LINE_ITEM_BUDGET_TEMPLATE_FALLBACK_FILE_NAME = 'Line-Item Budget Template.pdf'
