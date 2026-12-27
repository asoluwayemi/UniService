package com.uniservice.visitors.service;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.uniservice.branding.dto.BrandingDtos.Branding;
import com.uniservice.letters.service.LetterPdf;
import com.uniservice.visitors.entity.Visit;
import com.uniservice.visitors.entity.VisitEntry;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A visitor badge at the common 4 x 3 inch badge-holder size: university name, a large VISITOR band, the visitor's
 * name, host, date, building and badge number, and a QR code of the visit code for the desk to scan on the way out.
 * Drawn the same way as the staff ID card ({@code IdCardPdf}).
 */
public final class VisitorBadgePdf {

    static final float W = 288f;
    static final float H = 216f;
    private static final float[] INK = {0.06f, 0.09f, 0.16f};
    private static final float[] GREY = {0.39f, 0.45f, 0.55f};
    private static final float[] WHITE = {1, 1, 1};
    private static final float[] VISITOR_RED = {0.80f, 0.13f, 0.13f};
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.UK);

    private final PDType1Font regular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    private final PDType1Font bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
    private final PDDocument doc = new PDDocument();

    private VisitorBadgePdf() {}

    public static byte[] render(Visit visit, VisitEntry entry, LocalDate day, Branding branding, byte[] logo) {
        try {
            return new VisitorBadgePdf().draw(visit, entry, day, branding, logo);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not create the visitor badge", e);
        }
    }

    /** The visit code as a PNG QR code. */
    public static byte[] qrPng(String content) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(qrImage(content), "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not draw the QR code", e);
        }
    }

    static BufferedImage qrImage(String content) {
        try {
            var matrix = new QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 300, 300,
                    Map.of(EncodeHintType.MARGIN, 1, EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M));
            return MatrixToImageWriter.toBufferedImage(matrix);
        } catch (WriterException e) {
            throw new IllegalStateException("Could not draw the QR code", e);
        }
    }

    private byte[] draw(Visit v, VisitEntry e, LocalDate day, Branding branding, byte[] logo) throws IOException {
        try (doc) {
            float[] brand = LetterPdf.rgb(branding.primaryColor());
            PDPage page = new PDPage(new PDRectangle(W, H));
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                // header with logo and university name
                float band = 34;
                fill(cs, 0, H - band, W, band, brand);
                float textX = 12;
                PDImageXObject logoImage = image(logo);
                if (logoImage != null) {
                    float box = 24;
                    fill(cs, 10, H - band + 5, box, box, WHITE);
                    float scale = Math.min((box - 4) / logoImage.getWidth(), (box - 4) / logoImage.getHeight());
                    float lw = logoImage.getWidth() * scale;
                    float lh = logoImage.getHeight() * scale;
                    cs.drawImage(logoImage, 10 + (box - lw) / 2, H - band + 5 + (box - lh) / 2, lw, lh);
                    textX = 10 + box + 8;
                }
                List<String> name = wrap(branding.name(), bold, 9.5f, W - textX - 10, 2);
                float ny = name.size() == 1 ? H - 21 : H - 15;
                for (String line : name) {
                    text(cs, bold, 9.5f, textX, ny, line, WHITE);
                    ny -= 11;
                }

                // VISITOR band
                float vb = 26;
                fill(cs, 0, H - band - vb, W, vb, VISITOR_RED);
                String word = "VISITOR";
                text(cs, bold, 17, (W - width(bold, 17, word)) / 2, H - band - vb + 7, word, WHITE);

                // QR at the right
                float qr = 78;
                float qx = W - qr - 12;
                float qy = 40;
                cs.drawImage(LosslessFactory.createFromImage(doc, qrImage(v.getVisitCode())), qx, qy, qr, qr);
                String code = v.getVisitCode();
                text(cs, bold, 8, qx + (qr - width(bold, 8, code)) / 2, qy - 10, code, INK);

                // details at the left
                float x = 14;
                float w = qx - x - 10;
                float y = H - band - vb - 22;
                for (String line : wrap(v.getVisitorName(), bold, 14, w, 2)) {
                    text(cs, bold, 14, x, y, line, INK);
                    y -= 15;
                }
                if (v.getOrganisation() != null) {
                    for (String line : wrap(v.getOrganisation(), regular, 8, w, 1)) {
                        text(cs, regular, 8, x, y, line, GREY);
                        y -= 10;
                    }
                }
                y -= 4;
                y = field(cs, x, y, w, "HOST", v.getHostName());
                String where = v.getBuilding() + (v.getOffice() == null ? "" : ", " + v.getOffice());
                y = field(cs, x, y, w, "VISITING", where);
                field(cs, x, y, w, "DATE", DATE.format(day));

                // footer
                fill(cs, 0, 0, W, 22, new float[]{0.95f, 0.96f, 0.97f});
                text(cs, regular, 6.5f, 14, 13, "BADGE NO.", GREY);
                text(cs, bold, 9, 14 + width(regular, 6.5f, "BADGE NO.") + 5, 13, e.getBadgeNumber(), INK);
                String note = "Valid on this date only. Wear it visibly; return it when you leave.";
                text(cs, regular, 6, 14, 5, note, GREY);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        }
    }

    private float field(PDPageContentStream cs, float x, float y, float w, String label, String value) throws IOException {
        text(cs, regular, 6, x, y, label, GREY);
        y -= 10;
        for (String line : wrap(value, bold, 9, w, 1)) {
            text(cs, bold, 9, x, y, line, INK);
            y -= 10;
        }
        return y - 4;
    }

    private PDImageXObject image(byte[] bytes) {
        if (bytes == null || bytes.length == 0) return null;
        try {
            return PDImageXObject.createFromByteArray(doc, bytes, "logo");
        } catch (IOException | RuntimeException ex) {
            return null;
        }
    }

    private static void fill(PDPageContentStream cs, float x, float y, float w, float h, float[] c) throws IOException {
        cs.setNonStrokingColor(c[0], c[1], c[2]);
        cs.addRect(x, y, w, h);
        cs.fill();
    }

    private void text(PDPageContentStream cs, PDType1Font font, float size, float x, float y, String s, float[] c) throws IOException {
        cs.beginText();
        cs.setFont(font, size);
        cs.setNonStrokingColor(c[0], c[1], c[2]);
        cs.newLineAtOffset(x, y);
        cs.showText(LetterPdf.safe(s == null ? "" : s, font));
        cs.endText();
    }

    private float width(PDType1Font font, float size, String s) throws IOException {
        return font.getStringWidth(LetterPdf.safe(s, font)) / 1000f * size;
    }

    private List<String> wrap(String s, PDType1Font font, float size, float max, int maxLines) throws IOException {
        List<String> lines = new ArrayList<>();
        if (s == null || s.isBlank()) return lines;
        StringBuilder line = new StringBuilder();
        for (String word : s.trim().split("\\s+")) {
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
        if (lines.size() > maxLines) {
            List<String> cut = new ArrayList<>(lines.subList(0, maxLines));
            String last = cut.get(maxLines - 1);
            while (!last.isEmpty() && width(font, size, last + "...") > max) last = last.substring(0, last.length() - 1);
            cut.set(maxLines - 1, last.trim() + "...");
            return cut;
        }
        // a single word wider than the line is cut too
        for (int i = 0; i < lines.size(); i++) {
            String l = lines.get(i);
            if (width(font, size, l) > max) {
                while (!l.isEmpty() && width(font, size, l + "...") > max) l = l.substring(0, l.length() - 1);
                lines.set(i, l + "...");
            }
        }
        return lines;
    }
}
