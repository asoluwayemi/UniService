package com.uniservice.letters.service;

import com.uniservice.branding.dto.BrandingDtos.Branding;
import com.uniservice.letters.entity.IssuedLetter;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/** Draws an issued letter on the university letterhead as an A4 PDF. */
public final class LetterPdf {

    private static final float MARGIN = 64;
    private static final float WIDTH = PDRectangle.A4.getWidth() - 2 * MARGIN;
    private static final float BOTTOM = 70;
    private static final float[] GREY = {0.39f, 0.45f, 0.55f};
    private static final float[] INK = {0.06f, 0.09f, 0.16f};

    private final PDType1Font regular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    private final PDType1Font bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
    private final PDDocument doc = new PDDocument();
    private final IssuedLetter letter;
    private final Branding branding;
    private final byte[] logo;
    private final String verifyUrl;
    private final ZoneId zone;
    private final float[] brand;
    private PDPageContentStream cs;
    private float y;

    private LetterPdf(IssuedLetter letter, Branding branding, byte[] logo, String verifyUrl, ZoneId zone) {
        this.letter = letter;
        this.branding = branding;
        this.logo = logo;
        this.verifyUrl = verifyUrl;
        this.zone = zone;
        this.brand = rgb(branding.primaryColor());
    }

    /**
     * @param logo PNG or JPEG bytes, or null for none
     * @param verifyUrl where anyone can check the letter, printed in the footer
     */
    public static byte[] render(IssuedLetter letter, Branding branding, byte[] logo, String verifyUrl, ZoneId zone) {
        LetterPdf pdf = new LetterPdf(letter, branding, logo, verifyUrl, zone);
        try {
            return pdf.draw();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not create the letter PDF", e);
        }
    }

    private byte[] draw() throws IOException {
        try (doc) {
            doc.getDocumentInformation().setTitle(letter.getHeading() + " - " + letter.getReferenceNo());
            doc.getDocumentInformation().setAuthor(branding.name());
            newPage(true);

            String date = LetterRenderer.date(letter.getIssuedAt().atZone(zone).toLocalDate());
            text(regular, 10, MARGIN, y, "Ref: " + letter.getReferenceNo(), INK);
            float dw = width(regular, 10, date);
            text(regular, 10, MARGIN + WIDTH - dw, y, date, INK);
            y -= 30;

            if (letter.getAddressee() != null && !letter.getAddressee().isBlank()) {
                for (String line : letter.getAddressee().split("\\R")) {
                    paragraph(line, regular, 10.5f, 15);
                }
                y -= 14;
            }

            for (String line : wrap(letter.getHeading().toUpperCase(), bold, 11)) {
                ensure(16);
                text(bold, 11, MARGIN, y, line, INK);
                float w = width(bold, 11, line);
                cs.setStrokingColor(INK[0], INK[1], INK[2]);
                cs.setLineWidth(0.6f);
                cs.moveTo(MARGIN, y - 2.5f);
                cs.lineTo(MARGIN + w, y - 2.5f);
                cs.stroke();
                y -= 16;
            }
            y -= 10;

            for (String para : letter.getBody().split("\\R\\s*\\R")) {
                for (String line : para.split("\\R")) paragraph(line, regular, 10.5f, 15.5f);
                y -= 9;
            }

            y -= 6;
            ensure(90);
            paragraph(letter.getClosing(), regular, 10.5f, 15);
            y -= 38;
            paragraph(letter.getSignatoryName(), bold, 10.5f, 15);
            paragraph(letter.getSignatoryTitle(), regular, 10.5f, 15);

            cs.close();
            footers();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        }
    }

    private void newPage(boolean first) throws IOException {
        if (cs != null) cs.close();
        PDPage page = new PDPage(PDRectangle.A4);
        doc.addPage(page);
        cs = new PDPageContentStream(doc, page);
        y = PDRectangle.A4.getHeight() - 56;
        if (first) letterhead();
        else y -= 10;
    }

    private void letterhead() throws IOException {
        float top = y;
        float x = MARGIN;
        if (logo != null) {
            try {
                PDImageXObject img = PDImageXObject.createFromByteArray(doc, logo, "logo");
                float h = 52;
                float w = Math.min(90, h * img.getWidth() / Math.max(1f, img.getHeight()));
                cs.drawImage(img, MARGIN, top - h + 6, w, h);
                x = MARGIN + w + 14;
            } catch (IOException | RuntimeException e) {
                // An image PDFBox cannot read (e.g. WebP) leaves the letterhead without a logo.
            }
        }
        text(bold, 15, x, top - 8, branding.name(), brand);
        float ty = top - 22;
        if (notBlank(branding.tagline())) { text(regular, 8.5f, x, ty, branding.tagline(), GREY); ty -= 11; }
        if (notBlank(branding.address())) {
            for (String line : wrap(branding.address().replaceAll("\\s*\\R\\s*", ", "), regular, 8.5f, MARGIN + WIDTH - x)) {
                text(regular, 8.5f, x, ty, line, GREY);
                ty -= 11;
            }
        }
        List<String> contact = new ArrayList<>();
        if (notBlank(branding.contactEmail())) contact.add(branding.contactEmail());
        if (notBlank(branding.website())) contact.add(branding.website());
        if (!contact.isEmpty()) { text(regular, 8.5f, x, ty, String.join("   ·   ", contact), GREY); ty -= 11; }

        y = Math.min(top - 56, ty - 4);
        cs.setStrokingColor(brand[0], brand[1], brand[2]);
        cs.setLineWidth(1.5f);
        cs.moveTo(MARGIN, y);
        cs.lineTo(MARGIN + WIDTH, y);
        cs.stroke();
        y -= 28;
    }

    private void footers() throws IOException {
        int pages = doc.getNumberOfPages();
        for (int i = 0; i < pages; i++) {
            try (PDPageContentStream f = new PDPageContentStream(doc, doc.getPage(i), PDPageContentStream.AppendMode.APPEND, true, true)) {
                f.setStrokingColor(0.89f, 0.91f, 0.94f);
                f.setLineWidth(0.6f);
                f.moveTo(MARGIN, 52);
                f.lineTo(MARGIN + WIDTH, 52);
                f.stroke();
                String left = "Verify this letter at " + verifyUrl + "  (code " + letter.getVerificationCode() + ")";
                draw(f, regular, 7.5f, MARGIN, 40, left, GREY);
                if (pages > 1) {
                    String right = "Page " + (i + 1) + " of " + pages;
                    draw(f, regular, 7.5f, MARGIN + WIDTH - width(regular, 7.5f, right), 40, right, GREY);
                }
                if (letter.isRevoked()) {
                    String stamp = "REVOKED";
                    draw(f, bold, 26, MARGIN + WIDTH - width(bold, 26, stamp), PDRectangle.A4.getHeight() - 40, stamp,
                            new float[]{0.86f, 0.15f, 0.15f});
                }
            }
        }
    }

    private void paragraph(String line, PDType1Font font, float size, float leading) throws IOException {
        if (line.isBlank()) { y -= leading; return; }
        for (String l : wrap(line, font, size)) {
            ensure(leading);
            text(font, size, MARGIN, y, l, INK);
            y -= leading;
        }
    }

    private void ensure(float needed) throws IOException {
        if (y - needed < BOTTOM) newPage(false);
    }

    private List<String> wrap(String text, PDType1Font font, float size) throws IOException {
        return wrap(text, font, size, WIDTH);
    }

    private List<String> wrap(String text, PDType1Font font, float size, float max) throws IOException {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : safe(text, font).trim().split("\\s+")) {
            String candidate = line.isEmpty() ? word : line + " " + word;
            if (width(font, size, candidate) <= max || line.isEmpty()) {
                line.setLength(0);
                line.append(candidate);
            } else {
                lines.add(line.toString());
                line.setLength(0);
                line.append(word);
            }
        }
        if (!line.isEmpty()) lines.add(line.toString());
        return lines;
    }

    private void text(PDType1Font font, float size, float x, float yy, String s, float[] color) throws IOException {
        draw(cs, font, size, x, yy, s, color);
    }

    private void draw(PDPageContentStream s, PDType1Font font, float size, float x, float yy, String text, float[] color) throws IOException {
        s.beginText();
        s.setFont(font, size);
        s.setNonStrokingColor(color[0], color[1], color[2]);
        s.newLineAtOffset(x, yy);
        s.showText(safe(text, font));
        s.endText();
    }

    private float width(PDType1Font font, float size, String s) throws IOException {
        return font.getStringWidth(safe(s, font)) / 1000f * size;
    }

    /** The standard PDF fonts cover Western European text; anything else is swapped for a close character. */
    public static String safe(String s, PDType1Font font) {
        if (s == null) return "";
        StringBuilder out = new StringBuilder(s.length());
        s.codePoints().forEach(cp -> {
            String ch = new String(Character.toChars(cp));
            if (cp == '\t') { out.append("    "); return; }
            if (Character.isISOControl(cp)) return;
            if (cp == 0x20A6) { out.append("N"); return; } // naira sign
            try {
                font.encode(ch);
                out.append(ch);
            } catch (IOException | IllegalArgumentException e) {
                out.append('?');
            }
        });
        return out.toString();
    }

    private static boolean notBlank(String s) { return s != null && !s.isBlank(); }

    public static float[] rgb(String hex) {
        try {
            int v = Integer.parseInt(hex.substring(1), 16);
            return new float[]{((v >> 16) & 0xff) / 255f, ((v >> 8) & 0xff) / 255f, (v & 0xff) / 255f};
        } catch (RuntimeException e) {
            return new float[]{0.11f, 0.31f, 0.85f};
        }
    }
}
