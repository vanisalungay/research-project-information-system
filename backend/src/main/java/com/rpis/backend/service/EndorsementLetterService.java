package com.rpis.backend.service;

import com.lowagie.text.Chunk;
import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.Image;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.ColumnText;
import com.lowagie.text.pdf.PdfContentByte;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.PdfStamper;
import com.lowagie.text.pdf.PdfWriter;
import com.rpis.backend.model.EndorsementLetterSettings;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Renders the official MSU-Naawan endorsement letter as a PDF.
 *
 * <h2>Why the letterhead is an image</h2>
 * The official template (<i>MSUN Letterhead for A4</i>) carries its heading - the
 * university seal, "Republic of the Philippines", the "MINDANAO STATE UNIVERSITY AT
 * NAAWAN" wordmark and the navy-blue / yellow-gold divider - and its footer as
 * artwork. The RPIS therefore ships that official A4 letterhead image and draws the
 * <em>same two bands the official template draws</em> (its header and footer are
 * crops of the one image, taken with the exact crop rectangle the template uses):
 * the heading band is rows 34-394 of the 1768x2500 px letterhead, the footer band is
 * rows 2299-2490. Both bands are drawn full page width at the template's own
 * position and size, so the seal, the divider and the footer are the official
 * artwork, at ~213 dpi, never redrawn, stretched or substituted.
 *
 * <h2>Page geometry</h2>
 * A4 with the template's 1 inch margins, the heading band at the top, the footer band
 * at the bottom. The letter body flows between them and never overlaps either: the
 * footer is placed before the body is laid out, and the body frame ends above it.
 *
 * <h2>Typography of the current official template</h2>
 * The official body style ("Normal (Web)") is Times New Roman 12 pt, so the letter is
 * rendered with the built-in Times-Roman (the standard PDF equivalent of Times New Roman)
 * unless a font file is configured through {@code rpis.endorsement.font-path}, in which
 * case that font is used instead. The official document sets only its "College of ..."
 * line in Monotype Corsiva 14 pt; Corsiva is a licensed font that the DOCX carries
 * obfuscated and that is not a standard PDF font, so that one line is rendered in Times
 * 14 pt - the single deliberate typographic difference, reported as such.
 */
@Slf4j
@Service
public class EndorsementLetterService {

    /** Official letterhead asset, extracted from the university's own template. */
    static final String LETTERHEAD_RESOURCE = "templates/msun-letterhead-a4.png";

    private static final float PAGE_WIDTH = PageSize.A4.getWidth();
    private static final float PAGE_HEIGHT = PageSize.A4.getHeight();

    /** 1440 twips = 1 inch, the template's margin on all four sides. */
    static final float MARGIN = 72f;

    /** Tolerance, in points, that still counts as an A4 page after scanning/printing. */
    static final float A4_TOLERANCE = 6f;

    /** Body text size of the official template's "Normal (Web)" style. */
    static final float BODY_FONT_SIZE = 12f;

    /** Single line spacing of the official template, in points. */
    static final float LINE_HEIGHT = 14f;

    /**
     * Neutral addressee used only while the ORPS Director's name is not configured in the
     * endorsement letter settings. The official document addresses the letter to the
     * Director by name ("[NAME OF THE DIRECTOR]" and "Dear Director [Surname]:"); when the
     * settings row holds no name, the letter says "The Director" rather than inventing one.
     */
    private static final String ADDRESSEE_FALLBACK = "The Director";

    /** Neutral salutation used while no Director surname is configured. */
    private static final String SALUTATION_FALLBACK = "Dear Director:";

    /** The "College of ..." line of the official document is set in Corsiva 14 pt. */
    static final float COLLEGE_FONT_SIZE = 14f;

    // ---- Letterhead source image and the template's crop rectangles -------------
    static final int LETTERHEAD_PIXELS_WIDE = 1768;
    static final int LETTERHEAD_PIXELS_TALL = 2500;
    /** Header crop: srcRect t=1.381% b=84.235%. */
    static final int HEADER_CROP_TOP = 34;
    static final int HEADER_CROP_HEIGHT = 360;
    /** Footer crop: srcRect t=91.985% b=0.391%. */
    static final int FOOTER_CROP_TOP = 2299;
    static final int FOOTER_CROP_HEIGHT = 191;

    // ---- Placement of the two bands, in points, as the template anchors them ----
    /** Header: cx 7571105 EMU x cy 1541145 EMU at -904240 / -274320 EMU. */
    static final float HEADER_LEFT = 0.8f;
    static final float HEADER_TOP = 14.4f;
    static final float HEADER_WIDTH = 596.15f;
    static final float HEADER_HEIGHT = 121.35f;
    /** Footer: same width, 816610 EMU tall, anchored at -910590 / -379095 EMU. */
    static final float FOOTER_LEFT = 0.3f;
    static final float FOOTER_BOTTOM = 15.35f;
    static final float FOOTER_WIDTH = 596.15f;
    static final float FOOTER_HEIGHT = 64.3f;

    // ---- Document Code block (small plain text, upper right) --------------------
    /**
     * Vertical anchor of the block, kept from the official template so the code stays in the
     * upper-right area of the page. The block is right-aligned to the body's right margin
     * ({@code PAGE_WIDTH - MARGIN}) and is drawn as plain text: the template's white box and
     * its grey border are not reproduced, so the code sits directly on the page.
     */
    static final float DOC_CODE_TOP = 135.35f;
    /**
     * The colour of the Document Code label and value: a neutral dark grey, not the
     * institutional red the (boxed) template uses, so the block stays visually subtle.
     */
    private static final Color DOC_CODE_COLOR = new Color(0x40, 0x40, 0x40);

    // ---- Signature block --------------------------------------------------------
    private static final float SIGNATURE_MAX_WIDTH = 160f;
    private static final float SIGNATURE_MAX_HEIGHT = 62f;
    /** Closing line + signature image + name + designation, kept together. */
    private static final float SIGNATURE_BLOCK_HEIGHT = 132f;

    private static final DateTimeFormatter LETTER_DATE =
            DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.ENGLISH);

    private final String configuredFontPath;
    private final byte[] letterheadBytes;

    public EndorsementLetterService(
            @Value("${rpis.endorsement.font-path:}") String configuredFontPath) {
        this.configuredFontPath = configuredFontPath;
        this.letterheadBytes = readLetterhead();
    }

    private static byte[] readLetterhead() {
        try (InputStream in = new ClassPathResource(LETTERHEAD_RESOURCE).getInputStream()) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new IllegalStateException(
                    "The official MSUN letterhead (" + LETTERHEAD_RESOURCE + ") is missing from the "
                            + "application resources, so the endorsement letter cannot be rendered.",
                    e);
        }
    }

    /** Everything the letter is populated from. */
    public record LetterContext(
            EndorsementLetterSettings settings,
            String documentCode,
            String college,
            LocalDate endorsementDate,
            /**
             * The Project Title being endorsed. The letter prints this value, never the
             * Program Title: the letter endorses the project itself.
             */
            String projectTitle,
            String proponentName,
            String department,
            String deanName,
            String deanDesignation,
            byte[] signatureImage,
            /**
             * The Dean's active blank/base endorsement template, or {@code null} to use
             * the built-in RPIS layout. The dynamic fields and the signature are drawn
             * over this template; the template itself supplies only the letterhead and
             * the page.
             */
            byte[] customTemplate) {

        /**
         * Kept for the existing call sites and tests, which render with the built-in
         * RPIS layout: the letter is fully generated from code exactly as before.
         */
        public LetterContext(EndorsementLetterSettings settings, String documentCode,
                String college, LocalDate endorsementDate, String projectTitle,
                String proponentName, String department, String deanName,
                String deanDesignation, byte[] signatureImage) {
            this(settings, documentCode, college, endorsementDate, projectTitle,
                    proponentName, department, deanName, deanDesignation, signatureImage, null);
        }
    }

    /**
     * Renders the letter. The returned bytes are the complete, printable PDF that is
     * stored and then served to the Proponent, so the previewed document and the
     * downloaded one are the same file.
     *
     * <p>When the context carries the Dean's active custom template, the same body and
     * signature are laid over that template; otherwise the letterhead is drawn by the
     * built-in layout, exactly as before. Either way the endorsement is generated, not
     * uploaded: the Dean replaces the blank base template only.</p>
     */
    public GeneratedLetter generate(LetterContext context) {
        byte[] customTemplate = context.customTemplate();
        if (customTemplate != null && customTemplate.length > 0) {
            return new GeneratedLetter(generateOnTemplate(context, customTemplate),
                    context.documentCode());
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        // The whole page is laid out explicitly, so the document carries no margins of
        // its own: the template's margins are applied to the body frame.
        Document document = new Document(PageSize.A4, 0f, 0f, 0f, 0f);
        try {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            document.addTitle("Endorsement of Internally Funded Project Proposal");
            document.addSubject("Official endorsement letter issued through the RPIS");
            document.addKeywords("MSU-Naawan, endorsement letter, " + context.documentCode()
                    + ", electronic signature image (not a cryptographic digital signature)");
            document.addCreator("Research Project Information System - MSU Naawan");
            document.open();

            Font body = bodyFont(Font.NORMAL);
            Font bold = bodyFont(Font.BOLD);
            Font college = collegeFont();
            PdfContentByte canvas = writer.getDirectContent();

            drawLetterhead(canvas);
            drawDocumentCode(canvas, context.documentCode());

            float firstTop = bodyTop();
            float bottom = bodyBottom();

            ColumnText column = new ColumnText(canvas);
            for (Paragraph paragraph : bodyParagraphs(context, body, bold, college)) {
                column.addElement(paragraph);
            }
            float yAfterBody = flowBody(document, writer, column, firstTop, bottom);
            drawSignatureBlock(document, writer, context, yAfterBody, bottom, body, bold);

            document.close();
        } catch (Exception e) {
            throw new IllegalStateException(
                    "The official endorsement letter could not be generated: " + e.getMessage(), e);
        }
        return new GeneratedLetter(out.toByteArray(), context.documentCode());
    }

    /**
     * The blank base endorsement template: the official A4 page with the letterhead
     * bands only. It is seeded as the system default so a Dean always has a real active
     * template to view and download before replacing it with the college's own blank
     * form. The letter itself is never taken from this file - it is always generated
     * from the saved records.
     */
    public byte[] generateBlankTemplate() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4, 0f, 0f, 0f, 0f);
        try {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            document.addTitle("Dean Endorsement Letter Template");
            document.addSubject("Blank base template of the official endorsement letter");
            document.addCreator("Research Project Information System - MSU Naawan");
            document.open();
            drawLetterhead(writer.getDirectContent());
            document.close();
        } catch (Exception e) {
            throw new IllegalStateException(
                    "The blank endorsement letter template could not be rendered: "
                            + e.getMessage(), e);
        }
        return out.toByteArray();
    }

    /**
     * The reason a candidate endorsement template cannot carry the generated letter, or
     * {@code null} when it can. A replacement is refused with this text instead of being
     * accepted and breaking, misaligning or rotating every future endorsement.
     *
     * <p>The letter is laid out on the official A4 geometry and is one page, so the base
     * template must be a single upright A4 page. The Dean replaces the blank form only;
     * the dynamic fields and the signature are still added by the RPIS.</p>
     */
    public static String templateProblem(PdfReader reader) throws IOException {
        int pages = reader.getNumberOfPages();
        if (pages != 1) {
            return "The endorsement letter template must be a single-page PDF; this file has "
                    + pages + " pages.";
        }
        int rotation = reader.getPageRotation(1);
        if ((rotation % 360) != 0) {
            return "The first page is rotated by " + (rotation % 360) + " degrees. Upload an "
                    + "upright A4 page so the generated letter is not placed sideways.";
        }
        Rectangle page = reader.getPageSize(1);
        if (page == null
                || Math.abs(page.getLeft()) > A4_TOLERANCE
                || Math.abs(page.getBottom()) > A4_TOLERANCE
                || Math.abs(page.getWidth() - PAGE_WIDTH) > A4_TOLERANCE
                || Math.abs(page.getHeight() - PAGE_HEIGHT) > A4_TOLERANCE) {
            return "The first page must be an upright A4 page (210 x 297 mm). The endorsement "
                    + "letter is laid out on A4, so a template of another size would misplace "
                    + "the generated text and the signature.";
        }
        return null;
    }

    /**
     * Renders the letter over the Dean's active blank template.
     *
     * <p>The template supplies the page and the letterhead only; the RPIS still writes
     * every dynamic field and the signature onto it. The writing area of the template is
     * cleared first, so placeholder text in a blank form can never show through or
     * collide with the generated letter, and the closing/signature block keeps its
     * reserved space at the bottom of that area. A body that still overflows very long
     * input continues on a plain appended page, exactly as the built-in layout appends a
     * letterhead page, so no text is ever clipped.</p>
     */
    private byte[] generateOnTemplate(LetterContext context, byte[] template) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PdfReader reader = null;
        PdfStamper stamper = null;
        try {
            reader = new PdfReader(template);
            if (reader.isEncrypted()) {
                throw new IllegalArgumentException(
                        "The active endorsement template is encrypted and cannot be written to.");
            }
            String problem = templateProblem(reader);
            if (problem != null) {
                throw new IllegalArgumentException(problem);
            }

            stamper = new PdfStamper(reader, out);

            Font body = bodyFont(Font.NORMAL);
            Font bold = bodyFont(Font.BOLD);
            Font college = collegeFont();

            // Same layering as the built-in layout: clear the page, then the document
            // code, then the body and the signature.
            PdfContentByte canvas = stamper.getOverContent(1);
            clearWritingArea(canvas);
            drawDocumentCode(canvas, context.documentCode());

            float bottom = bodyBottom();
            ColumnText column = new ColumnText(canvas);
            for (Paragraph paragraph : bodyParagraphs(context, body, bold, college)) {
                column.addElement(paragraph);
            }

            int pageNumber = 1;
            // The first page reserves the signature block's height, so the closing and the
            // signature always follow the body on the letter's own page.
            float top = bodyTop() - SIGNATURE_BLOCK_HEIGHT;
            Rectangle templatePage = reader.getPageSize(1);
            while (true) {
                column.setSimpleColumn(MARGIN, bottom, PAGE_WIDTH - MARGIN, top);
                if (!ColumnText.hasMoreText(column.go())) {
                    break;
                }
                pageNumber++;
                stamper.insertPage(pageNumber, new Rectangle(templatePage));
                canvas = stamper.getOverContent(pageNumber);
                column.setCanvas(canvas);
                top = bodyTop() - SIGNATURE_BLOCK_HEIGHT;
            }

            float yAfterBody = column.getYLine();
            if (yAfterBody - SIGNATURE_BLOCK_HEIGHT < bottom) {
                // Only reachable if an appended continuation page was itself exhausted.
                pageNumber++;
                stamper.insertPage(pageNumber, new Rectangle(templatePage));
                canvas = stamper.getOverContent(pageNumber);
                yAfterBody = bodyTop();
            }
            drawSignatureBlock(canvas, context, yAfterBody, body, bold);

            stamper.close();
            stamper = null;
            reader.close();
            reader = null;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(
                    "The official endorsement letter could not be generated from the active "
                            + "template: " + e.getMessage(), e);
        } finally {
            if (stamper != null) {
                try {
                    stamper.close();
                } catch (Exception ignored) {
                    // Already failing; the original error is the meaningful one.
                }
            }
            if (reader != null) {
                reader.close();
            }
        }
        return out.toByteArray();
    }

    /**
     * Clears the writing area of the template page. Only the body column between the
     * letterhead bands is cleared, so a form's placeholder text never collides with the
     * generated letter while the template's own header, footer and margins stay visible.
     */
    private static void clearWritingArea(PdfContentByte canvas) {
        final float inset = 6f;
        canvas.saveState();
        canvas.setColorFill(Color.WHITE);
        canvas.rectangle(MARGIN - inset, bodyBottom() - inset,
                PAGE_WIDTH - 2 * MARGIN + 2 * inset,
                bodyTop() - bodyBottom() + 2 * inset);
        canvas.fill();
        canvas.restoreState();
    }

    /** Top of the body frame: just below the heading band. */
    private static float bodyTop() {
        return PAGE_HEIGHT - (HEADER_TOP + HEADER_HEIGHT) - 12f;
    }

    /** Bottom of the body frame: just above the footer band. */
    private static float bodyBottom() {
        return FOOTER_BOTTOM + FOOTER_HEIGHT + 12f;
    }

    /**
     * Flows the letter body between the two bands, repeating the letterhead on a
     * continuation page if a very long title or college name ever needs one (the
     * text wraps instead of being clipped). Returns the y position where the body
     * ended, so the closing and the signature are placed directly under it.
     */
    private float flowBody(Document document, PdfWriter writer, ColumnText column,
            float firstTop, float bottom) throws Exception {
        float top = firstTop;
        int status = ColumnText.START_COLUMN;
        while (true) {
            column.setSimpleColumn(MARGIN, bottom, PAGE_WIDTH - MARGIN, top);
            status = column.go();
            if (!ColumnText.hasMoreText(status)) {
                break;
            }
            document.newPage();
            drawLetterhead(writer.getDirectContent());
            top = bodyTop();
        }
        return column.getYLine();
    }

    /** The rendered PDF. */
    public record GeneratedLetter(byte[] content, String documentCode) {
    }

    /**
     * Draws the two official letterhead bands: the heading at the top of the page and
     * the footer at the bottom, both full page width at the template's own position
     * and size. The seal and the divider are never stretched or substituted - the
     * bands keep the letterhead's own aspect ratio, because their crop rectangles
     * have exactly the aspect ratio of the boxes they are drawn into.
     */
    private void drawLetterhead(PdfContentByte canvas) throws Exception {
        Image header = toPdfImage(crop(letterhead(), HEADER_CROP_TOP, HEADER_CROP_HEIGHT));
        header.scaleAbsolute(HEADER_WIDTH, HEADER_HEIGHT);
        header.setAbsolutePosition(HEADER_LEFT, PAGE_HEIGHT - HEADER_TOP - HEADER_HEIGHT);
        canvas.addImage(header);

        Image footer = toPdfImage(crop(letterhead(), FOOTER_CROP_TOP, FOOTER_CROP_HEIGHT));
        footer.scaleAbsolute(FOOTER_WIDTH, FOOTER_HEIGHT);
        footer.setAbsolutePosition(FOOTER_LEFT, FOOTER_BOTTOM);
        canvas.addImage(footer);
    }

    /** The official letterhead, decoded once. */
    private BufferedImage letterhead() throws IOException {
        return ImageIO.read(new ByteArrayInputStream(letterheadBytes));
    }

    /** One horizontal band of the letterhead, full width. */
    private static BufferedImage crop(BufferedImage source, int top, int height) {
        int safeTop = Math.max(0, Math.min(top, source.getHeight() - 1));
        int safeHeight = Math.max(1, Math.min(height, source.getHeight() - safeTop));
        return source.getSubimage(0, safeTop, source.getWidth(), safeHeight);
    }

    /**
     * Turns a band into a PDF image. The bands are composited on white, which is what
     * the letterhead itself is, so a transparent pixel can never become a black one.
     */
    private static Image toPdfImage(BufferedImage band) throws Exception {
        return Image.getInstance(band, Color.WHITE);
    }

    /**
     * The "Document Code" block: the label and the generated document code as small plain
     * text in the upper-right corner of the letter, right-aligned to the body's right margin.
     *
     * <p>The official template printed them inside a white box; that box (its background and
     * its grey border) is deliberately not drawn, so the code sits directly on the page and
     * stays visually subtle - it never competes with the letterhead, the title or the body.
     * The generated document code is printed under the label so the issued letter carries its
     * own reference. Drawn before the body text, in the header area.</p>
     */
    private void drawDocumentCode(PdfContentByte canvas, String documentCode) {
        float right = PAGE_WIDTH - MARGIN;
        float top = PAGE_HEIGHT - DOC_CODE_TOP;

        // Plain text in a neutral dark grey - the institution asked for black/grey, not the
        // template's red - with no box: the label with the code printed directly under it.
        Font label = FontFactory.getFont(FontFactory.HELVETICA, 6f, Font.BOLDITALIC, DOC_CODE_COLOR);
        canvas.saveState();
        ColumnText.showTextAligned(canvas, Element.ALIGN_RIGHT,
                new Paragraph("Document Code", label), right, top - 50f, 0);
        if (documentCode != null && !documentCode.isBlank()) {
            ColumnText.showTextAligned(canvas, Element.ALIGN_RIGHT,
                    new Paragraph(documentCode, label), right, top - 60f, 0);
        }
        canvas.restoreState();
    }

    /**
     * The letter body, in the order and with the wording of the official template.
     * Only the placeholders are populated, and they are populated from the saved
     * records: the proposal title and the faculty name from the endorsement request,
     * the college/department from the request, the date from the endorsement date, and
     * the office and the university from the administrative settings (which carry the
     * official wording as their defaults). The addressee and the salutation are fixed:
     * the letter is addressed to the office, not to a named person.
     */
    private List<Paragraph> bodyParagraphs(LetterContext context, Font body, Font bold, Font college) {
        EndorsementLetterSettings settings = context.settings();
        List<Paragraph> paragraphs = new ArrayList<>();

        // "College of ..." - set in Corsiva 14 pt by the official document, rendered in
        // Times 14 pt because Corsiva cannot be reproduced (see the class comment).
        paragraphs.add(line(collegeLine(context.college()), college));
        paragraphs.add(spacer());
        paragraphs.add(line("Date: " + formatDate(context.endorsementDate()), body));
        paragraphs.add(spacer());

        // The addressee block of the official document: the Director's name, the
        // designation, the office and the university. The name comes from the endorsement
        // letter settings; when it is not configured the neutral "The Director" is used
        // instead of inventing a person.
        paragraphs.add(line(directorName(settings), bold));
        paragraphs.add(line(designation(settings), body));
        paragraphs.add(line(settings.getOfficeName(), body));
        paragraphs.add(line(settings.getUniversityName(), body));
        paragraphs.add(spacer());

        // The subject line of the official document, kept verbatim (see the class comment).
        paragraphs.add(line("Subject: Endorsement of Internally Funded Project Proposal Proposal", bold));
        paragraphs.add(spacer());
        paragraphs.add(line(salutation(settings), body));
        paragraphs.add(spacer());

        paragraphs.add(submissionParagraph(context, body));
        paragraphs.add(line("The proposal has been reviewed and is hereby endorsed for consideration "
                + "in accordance with the university\u2019s research policies, guidelines, and "
                + "procedures.", body));
        paragraphs.add(line("Thank you for your consideration and support of the College\u2019s "
                + "research initiatives.", body));
        return paragraphs;
    }

    /**
     * The Director's name for the addressee line: the configured given name and surname, or
     * the neutral fallback when none is configured. No name is ever invented.
     */
    private static String directorName(EndorsementLetterSettings settings) {
        String name = (blankToEmpty(settings.getDirectorName()) + " "
                + blankToEmpty(settings.getDirectorSurname())).trim();
        return name.isEmpty() ? ADDRESSEE_FALLBACK : name;
    }

    /** The Director's designation, defaulting to the official "Director". */
    private static String designation(EndorsementLetterSettings settings) {
        String value = blankToEmpty(settings.getDirectorDesignation());
        return value.isEmpty() ? EndorsementLetterSettings.DEFAULT_DIRECTOR_DESIGNATION : value;
    }

    /**
     * The salutation of the official document, "Dear Director [Surname]:". When the surname
     * is not configured the letter says "Dear Director:" rather than inventing one.
     */
    private static String salutation(EndorsementLetterSettings settings) {
        String surname = blankToEmpty(settings.getDirectorSurname());
        return surname.isEmpty() ? SALUTATION_FALLBACK : "Dear Director " + surname + ":";
    }

    /**
     * The opening paragraph, with the project title and the faculty name inline, exactly as
     * the official document prints them (the official template leaves them unbolded).
     */
    private Paragraph submissionParagraph(LetterContext context, Font body) {
        Paragraph paragraph = new Paragraph(14f);
        paragraph.add(new Chunk("Respectfully endorsed for your review and appropriate action is the "
                + "Internally Funded Project Proposal (IFP) entitled \u201c", body));
        paragraph.add(new Chunk(blankToEmpty(context.projectTitle()), body));
        paragraph.add(new Chunk("\u201d, submitted by ", body));
        paragraph.add(new Chunk(blankToEmpty(context.proponentName()), body));
        paragraph.add(new Chunk(" of the " + unitOf(context) + ".", body));
        paragraph.setSpacingAfter(10f);
        return paragraph;
    }

    /** The unit the proposal belongs to: its department when given, else its college. */
    private static String unitOf(LetterContext context) {
        String department = context.department();
        if (department != null && !department.isBlank()) {
            return department.trim();
        }
        return blankToEmpty(context.college());
    }

    /**
     * The "College of ..." line of the official template.
     *
     * <p>The template prints "College of [College Name]", but the RPIS college values
     * already name the unit in full ("College of Fisheries and Marine Sciences (CFMS)",
     * "Integrated Development School (IDS)"). Prefixing unconditionally would print
     * "College of College of Fisheries...", so the prefix is only added when the value
     * does not already name a unit.
     */
    private static String collegeLine(String college) {
        String value = blankToEmpty(college);
        if (value.isEmpty()) {
            return "College of ";
        }
        String lower = value.toLowerCase(Locale.ROOT);
        for (String unit : UNIT_WORDS) {
            if (lower.startsWith(unit)) {
                return value;
            }
        }
        return "College of " + value;
    }

    /** Words that already name an organizational unit in the RPIS college values. */
    private static final List<String> UNIT_WORDS = List.of(
            "college", "school", "institute", "department", "integrated", "faculty", "campus");

    /**
     * Draws the closing and the signature block. The closing line, the Dean's
     * authorized signature image, the Dean's name and the designation are kept
     * together: when the body ends too close to the footer band the whole block moves
     * to a continuation page instead of being split or pushed under the footer.
     */
    private void drawSignatureBlock(Document document, PdfWriter writer, LetterContext context,
            float yAfterBody, float bottom, Font body, Font bold) throws Exception {
        float y = yAfterBody;
        if (y - SIGNATURE_BLOCK_HEIGHT < bottom) {
            document.newPage();
            drawLetterhead(writer.getDirectContent());
            y = bodyTop();
        }
        drawSignatureBlock(writer.getDirectContent(), context, y, body, bold);
    }

    /**
     * Draws the closing and the signature block on any canvas at the same A4
     * coordinates the built-in layout uses, so a letter rendered over a Dean's template
     * keeps the identical signature placement.
     */
    private void drawSignatureBlock(PdfContentByte canvas, LetterContext context, float y,
            Font body, Font bold) throws Exception {
        float closingY = y - 18f;
        ColumnText.showTextAligned(canvas, Element.ALIGN_LEFT,
                new Paragraph("Respectfully yours,", body), MARGIN, closingY, 0);

        float imageTop = closingY - 12f;
        float imageHeight = 0f;
        byte[] signature = context.signatureImage();
        if (signature != null && signature.length > 0) {
            Image image = Image.getInstance(signature);
            image.scaleToFit(SIGNATURE_MAX_WIDTH, SIGNATURE_MAX_HEIGHT);
            imageHeight = image.getScaledHeight();
            image.setAbsolutePosition(MARGIN, imageTop - imageHeight);
            canvas.addImage(image);
        }

        float nameY = imageTop - imageHeight - 14f;
        ColumnText.showTextAligned(canvas, Element.ALIGN_LEFT,
                new Paragraph(blankToEmpty(context.deanName()), bold), MARGIN, nameY, 0);
        ColumnText.showTextAligned(canvas, Element.ALIGN_LEFT,
                new Paragraph("Dean, " + blankToEmpty(context.college()), body), MARGIN, nameY - 14f, 0);
    }

    /**
     * The letter body font: the configured font file when one is available, otherwise
     * the built-in Helvetica (see the class comment).
     */
    private Font bodyFont(int style) {
        if (configuredFontPath != null && !configuredFontPath.isBlank()) {
            try {
                BaseFont base = BaseFont.createFont(configuredFontPath, BaseFont.WINANSI,
                        BaseFont.EMBEDDED);
                return new Font(base, BODY_FONT_SIZE, style);
            } catch (Exception e) {
                log.warn("The configured endorsement letter font '{}' could not be loaded ({}); "
                        + "falling back to the built-in Times-Roman.", configuredFontPath,
                        e.getMessage());
            }
        }
        return FontFactory.getFont(
                style == Font.BOLD ? FontFactory.TIMES_BOLD : FontFactory.TIMES_ROMAN,
                BODY_FONT_SIZE);
    }

    /**
     * The font of the "College of ..." line. The official document sets it in Monotype
     * Corsiva 14 pt; Corsiva is not a standard PDF font and cannot be reproduced (see the
     * class comment), so Times 14 pt is used at the same size.
     */
    private Font collegeFont() {
        if (configuredFontPath != null && !configuredFontPath.isBlank()) {
            try {
                BaseFont base = BaseFont.createFont(configuredFontPath, BaseFont.WINANSI,
                        BaseFont.EMBEDDED);
                return new Font(base, COLLEGE_FONT_SIZE, Font.NORMAL);
            } catch (Exception e) {
                // bodyFont already reported the problem; fall through to Times.
            }
        }
        return FontFactory.getFont(FontFactory.TIMES_ROMAN, COLLEGE_FONT_SIZE);
    }

    /** One line of the letter, at the template's single line spacing. */
    private static Paragraph line(String text, Font font) {
        Paragraph paragraph = new Paragraph(text, font);
        paragraph.setLeading(LINE_HEIGHT);
        return paragraph;
    }

    /** The blank line the official template leaves between its blocks. */
    private static Paragraph spacer() {
        Paragraph paragraph = new Paragraph(" ",
                FontFactory.getFont(FontFactory.TIMES_ROMAN, BODY_FONT_SIZE));
        paragraph.setLeading(10f);
        return paragraph;
    }

    private static String formatDate(LocalDate date) {
        return LETTER_DATE.format(date == null ? LocalDate.now() : date);
    }

    private static String blankToEmpty(String value) {
        return value == null ? "" : value.trim();
    }
}
