package com.uniservice.awards.service;

import com.uniservice.awards.entity.AwardType;
import com.uniservice.awards.entity.LongServiceAward;
import com.uniservice.branding.dto.BrandingDtos.Branding;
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
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static com.uniservice.letters.service.LetterPdf.rgb;
import static com.uniservice.letters.service.LetterPdf.safe;

/** Draws a long-service certificate on the university letterhead as an A4 landscape PDF. */
public final class CertificatePdf {

    static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);
    private static final PDRectangle PAGE = new PDRectangle(PDRectangle.A4.getHeight(), PDRectangle.A4.getWidth());
    private static final float W = PAGE.getWidth();
    private static final float H = PAGE.getHeight();
    private static final float[] GREY = {0.39f, 0.45f, 0.55f};
    private static final float[] INK = {0.06f, 0.09f, 0.16f};

    private final PDType1Font regular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    private final PDType1Font bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
    private final PDType1Font italic = new PDType1Font(Standard14Fonts.FontName.TIMES_ITALIC);
    private final PDType1Font serifBold = new PDType1Font(Standard14Fonts.FontName.TIMES_BOLD);
    private final PDDocument doc = new PDDocument();
    private final LongServiceAward award;
    private final String staffName;
    private final String designation;
    private final String unitName;
    private final Branding branding;
    private final byte[] logo;
    private final float[] brand;
    private PDPageContentStream cs;

    private CertificatePdf(LongServiceAward award, String staffName, String designation, String unitName,
                           Branding branding, byte[] logo) {
        this.award = award;
        this.staffName = staffName;
        this.designation = designation;
        this.unitName = unitName;
        this.branding = branding;
        this.logo = logo;
        this.brand = rgb(branding.primaryColor());
    }

    /** @param logo PNG or JPEG bytes, or null for none */
    public static byte[] render(LongServiceAward award, String staffName, String designation, String unitName,
                                Branding branding, byte[] logo) {
        try {
            return new CertificatePdf(award, staffName, designation, unitName, branding, logo).draw();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not create the certificate PDF", e);
        }
    }

    private byte[] draw() throws IOException {
        try (doc) {
            doc.getDocumentInformation().setTitle("Long service certificate - " + staffName);
            doc.getDocumentInformation().setAuthor(branding.name());
            PDPage page = new PDPage(PAGE);
            doc.addPage(page);
            cs = new PDPageContentStream(doc, page);

            border();
            float y = H - 70;
            if (logo != null) {
                try {
                    PDImageXObject img = PDImageXObject.createFromByteArray(doc, logo, "logo");
                    float h = 60;
                    float w = Math.min(120, h * img.getWidth() / Math.max(1f, img.getHeight()));
                    cs.drawImage(img, (W - w) / 2, y - h + 10, w, h);
                    y -= h + 6;
                } catch (IOException | RuntimeException e) {
                    // An image PDFBox cannot read (e.g. WebP) leaves the certificate without a logo.
                }
            }
            centre(bold, 20, y, branding.name(), brand);
            y -= 16;
            if (notBlank(branding.tagline())) { centre(italic, 11, y, branding.tagline(), GREY); y -= 14; }
            if (notBlank(branding.address())) {
                centre(regular, 8.5f, y, branding.address().replaceAll("\\s*\\R\\s*", ", "), GREY);
                y -= 12;
            }

            y -= 24;
            centre(serifBold, 30, y, "CERTIFICATE OF LONG SERVICE", brand);
            y -= 34;
            centre(italic, 14, y, "This is to certify that", INK);
            y -= 38;
            centre(serifBold, 28, y, staffName, INK);
            float nw = width(serifBold, 28, staffName);
            line(Math.max(160, nw + 40), y - 8);
            y -= 26;
            String role = join(designation, unitName);
            if (!role.isEmpty()) { centre(regular, 11, y, role, GREY); y -= 24; } else y -= 8;

            String years = award.getMilestoneYears() + (award.getMilestoneYears() == 1 ? " year" : " years");
            for (String l : wrap("has completed " + years + " of dedicated and meritorious service to " + branding.name(),
                    regular, 13, W - 260)) {
                centre(regular, 13, y, l, INK);
                y -= 18;
            }
            centre(regular, 13, y, "counted from " + DATE.format(award.getServiceStartDate())
                    + ", and is hereby honoured with the " + award.getMilestoneYears() + "-year long-service award.", INK);
            y -= 18;
            String gift = giftLine();
            if (gift != null) { y -= 4; centre(italic, 12, y, gift, INK); y -= 16; }
            if (notBlank(award.getCeremonyName())) { centre(italic, 12, y, "Presented at " + award.getCeremonyName(), INK); }

            // Date on the left, signature on the right.
            float base = 92;
            float colW = 200;
            float leftX = 110;
            float rightX = W - 110 - colW;
            String date = DATE.format(award.getDatePresented());
            text(bold, 12, leftX + (colW - width(bold, 12, date)) / 2, base + 8, date, INK);
            rule(leftX, base, colW);
            text(regular, 9.5f, leftX + (colW - width(regular, 9.5f, "Date")) / 2, base - 14, "Date", GREY);

            rule(rightX, base, colW);
            String sig = award.getSignatoryName();
            text(bold, 11, rightX + (colW - width(bold, 11, sig)) / 2, base - 14, sig, INK);
            String title = award.getSignatoryTitle();
            text(regular, 9.5f, rightX + (colW - width(regular, 9.5f, title)) / 2, base - 27, title, GREY);

            String seal = award.getMilestoneYears() + " YEARS";
            float cx = W / 2;
            cs.setStrokingColor(brand[0], brand[1], brand[2]);
            cs.setLineWidth(2);
            circle(cx, base + 2, 38);
            text(bold, 14, cx - width(bold, 14, seal) / 2, base - 3, seal, brand);

            cs.close();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        }
    }

    private String giftLine() {
        AwardType t = award.getAwardType();
        String desc = notBlank(award.getDescription()) ? award.getDescription().trim() : null;
        if (t == AwardType.CASH_GIFT && award.getCashAmount() != null) {
            NumberFormat nf = NumberFormat.getNumberInstance(Locale.ENGLISH);
            nf.setMinimumFractionDigits(award.getCashAmount().stripTrailingZeros().scale() > 0 ? 2 : 0);
            nf.setMaximumFractionDigits(2);
            return "With a cash gift of N" + nf.format(award.getCashAmount()) + (desc == null ? "" : " - " + desc);
        }
        return desc;
    }

    private void border() throws IOException {
        cs.setStrokingColor(brand[0], brand[1], brand[2]);
        cs.setLineWidth(4);
        cs.addRect(24, 24, W - 48, H - 48);
        cs.stroke();
        cs.setLineWidth(1);
        cs.addRect(34, 34, W - 68, H - 68);
        cs.stroke();
    }

    private void line(float w, float y) throws IOException {
        cs.setStrokingColor(brand[0], brand[1], brand[2]);
        cs.setLineWidth(0.8f);
        cs.moveTo((W - w) / 2, y);
        cs.lineTo((W + w) / 2, y);
        cs.stroke();
    }

    private void rule(float x, float y, float w) throws IOException {
        cs.setStrokingColor(INK[0], INK[1], INK[2]);
        cs.setLineWidth(0.6f);
        cs.moveTo(x, y);
        cs.lineTo(x + w, y);
        cs.stroke();
    }

    private void circle(float cx, float cy, float r) throws IOException {
        float k = 0.552284749831f * r;
        cs.moveTo(cx + r, cy);
        cs.curveTo(cx + r, cy + k, cx + k, cy + r, cx, cy + r);
        cs.curveTo(cx - k, cy + r, cx - r, cy + k, cx - r, cy);
        cs.curveTo(cx - r, cy - k, cx - k, cy - r, cx, cy - r);
        cs.curveTo(cx + k, cy - r, cx + r, cy - k, cx + r, cy);
        cs.stroke();
    }

    private void centre(PDType1Font font, float size, float y, String s, float[] color) throws IOException {
        float max = W - 120;
        while (size > 7 && width(font, size, s) > max) size -= 0.5f;
        text(font, size, (W - width(font, size, s)) / 2, y, s, color);
    }

    private void text(PDType1Font font, float size, float x, float y, String s, float[] color) throws IOException {
        cs.beginText();
        cs.setFont(font, size);
        cs.setNonStrokingColor(color[0], color[1], color[2]);
        cs.newLineAtOffset(x, y);
        cs.showText(safe(s, font));
        cs.endText();
    }

    private float width(PDType1Font font, float size, String s) throws IOException {
        return font.getStringWidth(safe(s, font)) / 1000f * size;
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

    private static String join(String a, String b) {
        if (notBlank(a) && notBlank(b)) return a.trim() + ", " + b.trim();
        return notBlank(a) ? a.trim() : notBlank(b) ? b.trim() : "";
    }

    private static boolean notBlank(String s) { return s != null && !s.isBlank(); }

    static String date(LocalDate d) { return DATE.format(d); }
}
