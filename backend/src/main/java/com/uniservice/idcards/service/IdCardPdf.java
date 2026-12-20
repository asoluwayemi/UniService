package com.uniservice.idcards.service;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.uniservice.branding.dto.BrandingDtos.Branding;
import com.uniservice.idcards.entity.IdCard;
import com.uniservice.idcards.entity.IdCardStatus;
import com.uniservice.letters.service.LetterPdf;
import com.uniservice.staff.entity.StaffCategory;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.util.Matrix;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Draws an ID card at the standard bank-card size (85.6 x 54 mm): page 1 is the front with the photo and details,
 * page 2 the back with return details and a QR code that opens the public card check. Card printers and print shops
 * take a PDF at this page size directly.
 */
public final class IdCardPdf {

    static final float W = 242.65f;
    static final float H = 153.0f;
    private static final float[] INK = {0.06f, 0.09f, 0.16f};
    private static final float[] GREY = {0.39f, 0.45f, 0.55f};
    private static final float[] WHITE = {1, 1, 1};
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.UK);

    private final PDType1Font regular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    private final PDType1Font bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
    private final PDDocument doc = new PDDocument();
    private final IdCard card;
    private final Branding branding;
    private final byte[] logo;
    private final String verifyUrl;
    private final float[] brand;

    private IdCardPdf(IdCard card, Branding branding, byte[] logo, String verifyUrl) {
        this.card = card;
        this.branding = branding;
        this.logo = logo;
        this.verifyUrl = verifyUrl;
        this.brand = LetterPdf.rgb(branding.primaryColor());
    }

    /** @param logo PNG or JPEG bytes, or null for none */
    public static byte[] render(IdCard card, Branding branding, byte[] logo, String verifyUrl) {
        IdCardPdf pdf = new IdCardPdf(card, branding, logo, verifyUrl);
        try {
            return pdf.draw();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not create the ID card PDF", e);
        }
    }

    private byte[] draw() throws IOException {
        try (doc) {
            front();
            back();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        }
    }

    private void front() throws IOException {
        PDPage page = new PDPage(new PDRectangle(W, H));
        doc.addPage(page);
        try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
            // header band with logo and university name
            float band = 36;
            fill(cs, 0, H - band, W, band, brand);
            float textX = 10;
            PDImageXObject logoImage = image(logo, "logo");
            if (logoImage != null) {
                float box = 26;
                fill(cs, 8, H - band + 5, box, box, WHITE);
                float scale = Math.min((box - 4) / logoImage.getWidth(), (box - 4) / logoImage.getHeight());
                float lw = logoImage.getWidth() * scale;
                float lh = logoImage.getHeight() * scale;
                cs.drawImage(logoImage, 8 + (box - lw) / 2, H - band + 5 + (box - lh) / 2, lw, lh);
                textX = 8 + box + 7;
            }
            List<String> name = wrap(branding.name(), bold, 8.5f, W - textX - 8, 2);
            float ny = name.size() == 1 ? H - 17 : H - 13;
            for (String line : name) {
                text(cs, bold, 8.5f, textX, ny, line, WHITE);
                ny -= 9.5f;
            }
            text(cs, regular, 5.5f, textX, H - band + 4.5f, "STAFF IDENTITY CARD", WHITE);

            // photo
            float px = 10, pw = 62, ph = 82.7f, py = H - band - 8 - ph;
            PDImageXObject photo = image(card.getPhoto(), "photo");
            if (photo != null) cs.drawImage(photo, px, py, pw, ph);
            cs.setStrokingColor(0.8f, 0.83f, 0.87f);
            cs.setLineWidth(0.5f);
            cs.addRect(px, py, pw, ph);
            cs.stroke();

            // details
            float x = px + pw + 10;
            float width = W - x - 8;
            float y = H - band - 16;
            for (String line : wrap(card.getStaffName(), bold, 9.5f, width, 2)) {
                text(cs, bold, 9.5f, x, y, line, INK);
                y -= 11;
            }
            if (notBlank(card.getDesignation())) {
                for (String line : wrap(card.getDesignation(), regular, 6.5f, width, 2)) {
                    text(cs, regular, 6.5f, x, y, line, INK);
                    y -= 8;
                }
            }
            if (notBlank(card.getUnitName())) {
                for (String line : wrap(card.getUnitName(), regular, 6.5f, width, 2)) {
                    text(cs, regular, 6.5f, x, y, line, GREY);
                    y -= 8;
                }
            }
            float fy = py + 22;
            field(cs, x, fy, "STAFF NO.", card.getStaffNumber());
            String category = card.getCategory() == null ? null
                    : card.getCategory() == StaffCategory.ACADEMIC ? "Academic" : "Non-academic";
            if (category != null) field(cs, x + width / 2, fy, "CATEGORY", category);
            field(cs, x, py, "EXPIRES", DATE.format(card.getExpiresOn()));
            field(cs, x + width / 2, py, "CARD NO.", card.getCardNumber());

            fill(cs, 0, 0, W, 4, brand);
            stamp(cs);
        }
    }

    private void back() throws IOException {
        PDPage page = new PDPage(new PDRectangle(W, H));
        doc.addPage(page);
        try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
            fill(cs, 0, H - 4, W, 4, brand);
            float qr = 66;
            float qx = W - qr - 10;
            float qy = H - 14 - qr;
            cs.drawImage(LosslessFactory.createFromImage(doc, qrImage(verifyUrl)), qx, qy, qr, qr);
            String scan = "Scan to check this card";
            text(cs, regular, 5f, qx + (qr - width(regular, 5f, scan)) / 2, qy - 7, scan, GREY);

            float x = 10;
            float width = qx - x - 10;
            float y = H - 20;
            for (String line : wrap("This card is the property of " + branding.name() + ".", bold, 6.5f, width, 3)) {
                text(cs, bold, 6.5f, x, y, line, INK);
                y -= 8;
            }
            y -= 3;
            text(cs, regular, 6f, x, y, "If found, please return it to:", INK);
            y -= 8;
            List<String> address = new ArrayList<>();
            if (notBlank(branding.address())) address.add(branding.address().replaceAll("\\s*\\R\\s*", ", "));
            if (notBlank(branding.contactEmail())) address.add(branding.contactEmail());
            if (notBlank(branding.website())) address.add(branding.website());
            if (address.isEmpty()) address.add("The Registrar, " + branding.name());
            for (String part : address) {
                for (String line : wrap(part, regular, 6f, width, 3)) {
                    text(cs, regular, 6f, x, y, line, GREY);
                    y -= 7.5f;
                }
            }
            y -= 3;
            for (String line : wrap("The holder must show this card on request and return it on leaving service.",
                    regular, 5.5f, width, 2)) {
                if (y < 34) break; // keep clear of the signature line
                text(cs, regular, 5.5f, x, y, line, GREY);
                y -= 7;
            }

            // signature line
            cs.setStrokingColor(INK[0], INK[1], INK[2]);
            cs.setLineWidth(0.4f);
            cs.moveTo(x, 26);
            cs.lineTo(x + 90, 26);
            cs.stroke();
            text(cs, regular, 5f, x, 19, "Authorised signature", GREY);
            String issued = "Issued " + DATE.format(card.getIssuedOn());
            text(cs, regular, 5f, qx, 26, issued, GREY);
            text(cs, regular, 5f, qx, 19, "Code " + card.getVerificationCode(), GREY);
            stamp(cs);
        }
    }

    private void field(PDPageContentStream cs, float x, float y, String label, String value) throws IOException {
        text(cs, regular, 4.8f, x, y + 8, label, GREY);
        text(cs, bold, 7f, x, y, value == null ? "" : value, INK);
    }

    /** Prints the card's state across it when it is no longer valid, so a stray reprint cannot pass as real. */
    private void stamp(PDPageContentStream cs) throws IOException {
        if (card.getStatus() == IdCardStatus.ACTIVE) return;
        String word = switch (card.getStatus()) {
            case LOST -> "REPORTED LOST";
            case REPLACED -> "REPLACED";
            default -> "CANCELLED";
        };
        cs.saveGraphicsState();
        cs.beginText();
        cs.setFont(bold, 22);
        cs.setNonStrokingColor(0.86f, 0.15f, 0.15f);
        cs.setTextMatrix(Matrix.getRotateInstance(Math.toRadians(20), 30, 40));
        cs.showText(word);
        cs.endText();
        cs.restoreGraphicsState();
    }

    private PDImageXObject image(byte[] bytes, String name) {
        if (bytes == null || bytes.length == 0) return null;
        try {
            return PDImageXObject.createFromByteArray(doc, bytes, name);
        } catch (IOException | RuntimeException e) {
            return null; // an image PDFBox cannot read (e.g. a WebP logo) is left out
        }
    }

    static java.awt.image.BufferedImage qrImage(String content) {
        try {
            var matrix = new QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 330, 330,
                    Map.of(EncodeHintType.MARGIN, 1, EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M));
            return MatrixToImageWriter.toBufferedImage(matrix);
        } catch (WriterException e) {
            throw new IllegalStateException("Could not draw the QR code", e);
        }
    }

    private static void fill(PDPageContentStream cs, float x, float y, float w, float h, float[] color) throws IOException {
        cs.setNonStrokingColor(color[0], color[1], color[2]);
        cs.addRect(x, y, w, h);
        cs.fill();
    }

    private void text(PDPageContentStream cs, PDType1Font font, float size, float x, float y, String s, float[] color) throws IOException {
        cs.beginText();
        cs.setFont(font, size);
        cs.setNonStrokingColor(color[0], color[1], color[2]);
        cs.newLineAtOffset(x, y);
        cs.showText(LetterPdf.safe(s, font));
        cs.endText();
    }

    private float width(PDType1Font font, float size, String s) throws IOException {
        return font.getStringWidth(LetterPdf.safe(s, font)) / 1000f * size;
    }

    /** Word-wraps to at most {@code maxLines}, ending the last line with an ellipsis when text is cut. */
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
        return lines;
    }

    private static boolean notBlank(String s) { return s != null && !s.isBlank(); }
}
