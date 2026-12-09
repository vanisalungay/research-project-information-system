/**
 * budgetTemplate.js
 * ---------------------------------------------------------------------------
 * Official Line-Item Budget template of the Create Proposal form (section 25 -
 * "Line-Item Budget Requirement").
 *
 * The official template is managed dynamically by the administrator ("Proposal Form
 * Management" -> Line-Item Budget Template) and fetched from the backend
 * (`/api/document-templates/lib`), so a replacement is live immediately and no file
 * shipped with the frontend is ever the source of truth. The proponent never has to
 * download the file to read it: the Create Proposal form shows the active template
 * inside a modal (components/LineItemBudgetTemplateModal.vue) through the browser's
 * own PDF viewer, and the modal still offers the Download action.
 *
 * The labels are kept here (and not inline in the form) so the instruction text and
 * the button label can be verified without a browser - see budgetTemplate.test.js.
 *
 * Run the rules with: npm test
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
