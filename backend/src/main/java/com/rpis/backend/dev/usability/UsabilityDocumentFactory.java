package com.rpis.backend.dev.usability;

import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.Paragraph;
import com.lowagie.text.pdf.PdfWriter;
import com.rpis.backend.storage.UploadStorage;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Generates the small PDF and PNG documents the usability seed attaches to its rows.
 *
 * <p>The files are real, openable PDFs written through the same {@link UploadStorage}
 * the application uses, into the profile's own {@code uploads-usability} root. Nothing
 * here is a placeholder path to a file that does not exist, so every document link in
 * the seeded UI opens something.</p>
 *
 * <p>They are deliberately short - a headed title, the fake reference and a couple of
 * paragraphs - because the point is the workflow, not the prose.</p>
 */
@Component
@Profile("usability")
class UsabilityDocumentFactory {

    private static final DateTimeFormatter LONG_DATE =
            DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);

    private static final Font TITLE = new Font(Font.HELVETICA, 14, Font.BOLD);
    private static final Font SUBTITLE = new Font(Font.HELVETICA, 11, Font.BOLD);
    private static final Font BODY = new Font(Font.HELVETICA, 10);

    private final UploadStorage uploadStorage;

    UsabilityDocumentFactory(UploadStorage uploadStorage) {
        this.uploadStorage = uploadStorage;
    }

    /** An endorsement letter PDF, stored under {@code endorsements/}. */
    String endorsementLetter(String referenceNumber, String deanName, String deanDesignation,
            String college, String proponentName, String projectTitle, LocalDate date) {
        byte[] pdf = build("ENDORSEMENT LETTER", referenceNumber, new String[] {
                "Date: " + LONG_DATE.format(date),
                "",
                "To: The Office of Research and Publication Services",
                "Subject: Endorsement of Research Proposal",
                "",
                "This is to endorse the research proposal entitled \"" + projectTitle
                        + "\" submitted by " + proponentName + " of " + college + ".",
                "",
                "The proposal has been reviewed at the college level and is endorsed for"
                        + " institutional evaluation. Its objectives, methodology and budget"
                        + " are consistent with the priority agenda of the university.",
                "",
                "Respectfully submitted by:",
                "",
                deanName,
                deanDesignation,
        });
        return uploadStorage.store(pdf, "endorsements", "endorsement-letter.pdf");
    }

    /** A Special Order PDF, stored under {@code special-orders/}. */
    String specialOrder(String soNumber, String projectTitle, String projectLeader,
            String college, LocalDate issued) {
        byte[] pdf = build("SPECIAL ORDER", soNumber, new String[] {
                "Date issued: " + LONG_DATE.format(issued),
                "",
                "A Special Order is hereby issued for the implementation of the research"
                        + " project described below.",
                "",
                "Project title: " + projectTitle,
                "Project leader: " + projectLeader,
                "Implementing college: " + college,
                "",
                "This order authorizes the release of funds for the project and directs the"
                        + " project leader to submit quarterly progress reports and a terminal"
                        + " report through the Research Project Information System.",
        });
        return uploadStorage.store(pdf, "special-orders", "special-order.pdf");
    }

    /** A filing of the workplan or progress content for a reporting stage. */
    String reportAttachment(String heading, String reference, String projectTitle,
            String period, LocalDate date, String narrative) {
        byte[] pdf = build(heading, reference, new String[] {
                "Reporting period: " + period,
                "Date of filing: " + LONG_DATE.format(date),
                "",
                "Project title: " + projectTitle,
                "",
                narrative,
                "",
                "Prepared by the project leader for submission through the Research Project"
                        + " Information System.",
        });
        return uploadStorage.store(pdf, "reports", heading.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z]+", "-") + ".pdf");
    }

    /**
     * A small synthetic signature image for a Dean. Stored under
     * {@code submitted-by-signatures/}, the folder the application already uses for
     * signature files, so the file endpoint serves it the same way.
     */
    String signature(String displayName) {
        byte[] png = drawSignature(displayName);
        return uploadStorage.store(png, "submitted-by-signatures", "signature.png");
    }

    private byte[] build(String heading, String reference, String[] lines) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document();
        try {
            PdfWriter.getInstance(document, out);
            document.open();
            document.add(centered("MINDANAO STATE UNIVERSITY AT NAAWAN", TITLE));
            document.add(centered("Research Project Information System", SUBTITLE));
            document.add(centered(heading, SUBTITLE));
            document.add(centered(reference, BODY));
            document.add(new Paragraph(" "));
            for (String line : lines) {
                Paragraph paragraph = new Paragraph(line == null ? "" : line, BODY);
                paragraph.setLeading(14f);
                document.add(paragraph);
            }
            document.add(new Paragraph(" "));
            Paragraph note = new Paragraph(
                    "Synthetic document generated for local usability testing. Not a real"
                            + " university record.", BODY);
            note.setAlignment(Element.ALIGN_CENTER);
            document.add(note);
        } catch (DocumentException exception) {
            throw new IllegalStateException(
                    "Could not generate the synthetic " + heading + " document", exception);
        } finally {
            document.close();
        }
        return out.toByteArray();
    }

    private Paragraph centered(String text, Font font) {
        Paragraph paragraph = new Paragraph(text, font);
        paragraph.setAlignment(Element.ALIGN_CENTER);
        return paragraph;
    }

    private byte[] drawSignature(String displayName) {
        int width = 420;
        int height = 140;
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setColor(new Color(0, 0, 0, 0));
            graphics.fillRect(0, 0, width, height);
            graphics.setColor(Color.BLACK);
            graphics.setStroke(new BasicStroke(2.4f,
                    BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));

            // A deterministic zig-zag "signature": every stroke is derived from the name
            // so no two synthetic deans share an identical image.
            int seed = Math.abs(displayName.hashCode());
            int[] heights = {78, 96, 62, 88, 70, 104, 66, 92};
            int step = (width - 80) / heights.length;
            graphics.drawLine(40, 100, 60, 96);
            int x = 60;
            for (int i = 0; i < heights.length; i++) {
                int nextX = x + step;
                int y = heights[(seed + i) % heights.length];
                graphics.drawLine(x, 100, (x + nextX) / 2, y);
                graphics.drawLine((x + nextX) / 2, y, nextX, 100);
                x = nextX;
            }
            graphics.drawLine(x, 100, width - 40, 96);
            graphics.setStroke(new BasicStroke(1.2f));
            graphics.drawLine(40, 112, width - 40, 112);
        } finally {
            graphics.dispose();
        }
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (IOException exception) {
            throw new IllegalStateException("Could not generate a synthetic signature", exception);
        }
    }
}
