package com.uniservice.reports.pack;

import com.uniservice.branding.dto.BrandingDtos.Branding;
import com.uniservice.letters.service.LetterPdf;
import com.uniservice.reports.pack.ReportDocument.Row;
import com.uniservice.reports.pack.ReportDocument.RowStyle;
import com.uniservice.reports.pack.ReportDocument.Section;
import org.apache.pdfbox.io.IOUtils;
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
import java.util.List;

/**
 * Draws a report as a landscape A4 PDF: a cover page with the university's name and logo, the report title,
 * the "as at" date and who generated it, then each table with its header repeated on every page, and
 * "Page x of y" on every page. Page content is cached in temporary files rather than memory.
 */
public final class ReportPdf {

    private static final PDRectangle PAGE = new PDRectangle(PDRectangle.A4.getHeight(), PDRectangle.A4.getWidth());
    private static final float MARGIN = 36;
    private static final float WIDTH = PAGE.getWidth() - 2 * MARGIN;
    private static final float TOP = PAGE.getHeight() - 40;
    private static final float BOTTOM = 48;
    private static final float[] INK = {0.06f, 0.09f, 0.16f};
    private static final float[] GREY = {0.39f, 0.45f, 0.55f};
    private static final float[] BAND = {0.95f, 0.96f, 0.98f};
    private static final float[] WHITE = {1, 1, 1};

    private final PDType1Font regular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    private final PDType1Font bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
    private final PDDocument doc = new PDDocument(IOUtils.createTempFileOnlyStreamCache());
    private final ReportDocument report;
    private final Branding branding;
    private final byte[] logo;
    private final ZoneId zone;
    private final float[] brand;
    private PDPageContentStream cs;
    private float y;

    private ReportPdf(ReportDocument report, Branding branding, byte[] logo, ZoneId zone) {
        this.report = report;
        this.branding = branding;
        this.logo = logo;
        this.zone = zone;
        this.brand = LetterPdf.rgb(branding.primaryColor());
    }

    /** @param logo PNG or JPEG bytes, or null for none */
    public static byte[] render(ReportDocument report, Branding branding, byte[] logo, ZoneId zone) {
        ReportPdf pdf = new ReportPdf(report, branding, logo, zone);
        try {
            return pdf.draw();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not create the report PDF", e);
        }
    }

    private byte[] draw() throws IOException {
        try (doc) {
            doc.getDocumentInformation().setTitle(report.kind().title() + " as at " + report.asAt());
            doc.getDocumentInformation().setAuthor(report.institution());
            cover();
            boolean first = true;
            for (Section s : report.sections()) {
                table(s, first);
                first = false;
            }
            cs.close();
            footers();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        }
    }

    // ---- cover ----

    private void cover() throws IOException {
        newPage();
        float cx = PAGE.getWidth() / 2;
        float yy = PAGE.getHeight() - 90;
        if (logo != null) {
            try {
                PDImageXObject img = PDImageXObject.createFromByteArray(doc, logo, "logo");
                float h = 72;
                float w = Math.min(140, h * img.getWidth() / Math.max(1f, img.getHeight()));
                cs.drawImage(img, cx - w / 2, yy - h + 20, w, h);
                yy -= h + 4;
            } catch (IOException | RuntimeException e) {
                // An image PDFBox cannot read leaves the cover without a logo.
            }
        }
        centred(bold, 20, yy, report.institution(), brand);
        yy -= 18;
        if (notBlank(branding.address())) {
            centred(regular, 9.5f, yy, branding.address().replaceAll("\\s*\\R\\s*", ", "), GREY);
            yy -= 13;
        }
        yy -= 14;
        cs.setStrokingColor(brand[0], brand[1], brand[2]);
        cs.setLineWidth(1.5f);
        cs.moveTo(cx - 180, yy);
        cs.lineTo(cx + 180, yy);
        cs.stroke();
        yy -= 46;
        centred(bold, 26, yy, report.kind().title(), INK);
        yy -= 34;
        centred(regular, 14, yy, "As at " + StaffFacts.longDate(report.asAt()), INK);
        yy -= 22;
        centred(regular, 11, yy, "Session " + report.period().session() + "  (" + StaffFacts.longDate(report.period().from())
                + " to " + StaffFacts.longDate(report.period().to()) + ")", GREY);
        yy -= 40;
        centred(regular, 10, yy, "Generated by " + (report.generatedBy() == null ? "the system" : report.generatedBy())
                + " on " + ReportCsv.STAMP.format(report.generatedAt().atZone(zone)), GREY);
        yy -= 40;
        if (!report.notes().isEmpty()) {
            float x = MARGIN + 90;
            float w = WIDTH - 180;
            text(bold, 9.5f, x, yy, "About this report", INK);
            yy -= 14;
            for (String n : report.notes()) {
                for (String line : wrap(n, regular, 9, w - 10)) {
                    if (yy < BOTTOM + 10) break;
                    text(regular, 9, x, yy, line, GREY);
                    yy -= 12;
                }
                yy -= 3;
            }
        }
    }

    // ---- tables ----

    private float[] widths;
    private boolean[] numeric;
    private float fontSize;

    private void table(Section s, boolean first) throws IOException {
        if (first || y < BOTTOM + 140) newPage();
        else y -= 26;
        int cols = s.columns().size();
        fontSize = cols > 12 ? 6.8f : cols > 8 ? 7.6f : 8.5f;
        float total = 0;
        for (float w : s.weights()) total += w;
        widths = new float[cols];
        for (int i = 0; i < cols; i++) widths[i] = WIDTH * s.weights()[i] / total;
        numeric = new boolean[cols];
        for (int i = 0; i < cols; i++) {
            final int c = i;
            List<String> values = s.dataRows().stream().map(r -> c < r.cells().size() ? r.cells().get(c) : "").filter(v -> !v.isEmpty()).toList();
            numeric[i] = !values.isEmpty() && values.stream().allMatch(v -> v.matches("-?\\d+(\\.\\d+)?"));
        }

        text(bold, 13, MARGIN, y, s.heading(), brand);
        y -= 20;
        header(s);
        boolean empty = s.rows().stream().noneMatch(r -> r.style() == RowStyle.DATA);
        if (empty) {
            text(regular, fontSize + 0.5f, MARGIN + 4, y - fontSize - 2, "No records.", GREY);
            y -= rowHeight() + 4;
        }
        boolean shade = false;
        for (Row r : s.rows()) {
            if (y - rowHeight() < BOTTOM) {
                newPage();
                text(bold, 9, MARGIN, y, s.heading() + " (continued)", GREY);
                y -= 16;
                header(s);
            }
            if (r.style() == RowStyle.TOTAL && empty) continue;
            shade = r.style() == RowStyle.DATA && !shade;
            row(r, shade);
        }
        for (String n : s.notes()) {
            y -= 6;
            for (String line : wrap(n, regular, 8, WIDTH)) {
                if (y < BOTTOM) newPage();
                text(regular, 8, MARGIN, y - 8, line, GREY);
                y -= 11;
            }
        }
    }

    private float rowHeight() { return fontSize + 6.5f; }

    private void header(Section s) throws IOException {
        List<List<String>> lines = new java.util.ArrayList<>();
        int maxLines = 1;
        for (int i = 0; i < s.columns().size(); i++) {
            List<String> w = wrap(s.columns().get(i), bold, fontSize, widths[i] - 6);
            if (w.size() > 2) w = w.subList(0, 2);
            lines.add(w);
            maxLines = Math.max(maxLines, w.size());
        }
        float h = maxLines * (fontSize + 2) + 6;
        fill(MARGIN, y - h, WIDTH, h, brand);
        float x = MARGIN;
        for (int i = 0; i < lines.size(); i++) {
            float ly = y - fontSize - 2.5f;
            for (String l : lines.get(i)) {
                float hx = numeric[i] ? x + widths[i] - 3 - width(bold, fontSize, l) : x + 3;
                text(bold, fontSize, hx, ly, l, WHITE);
                ly -= fontSize + 2;
            }
            x += widths[i];
        }
        y -= h;
    }

    private void row(Row r, boolean shade) throws IOException {
        float h = rowHeight();
        PDType1Font font = r.style() == RowStyle.DATA ? regular : bold;
        if (r.style() == RowStyle.GROUP) fill(MARGIN, y - h, WIDTH, h, BAND);
        else if (shade) fill(MARGIN, y - h, WIDTH, h, new float[]{0.985f, 0.988f, 0.992f});
        if (r.style() == RowStyle.TOTAL || r.style() == RowStyle.SUBTOTAL) {
            cs.setStrokingColor(GREY[0], GREY[1], GREY[2]);
            cs.setLineWidth(r.style() == RowStyle.TOTAL ? 0.9f : 0.4f);
            cs.moveTo(MARGIN, y);
            cs.lineTo(MARGIN + WIDTH, y);
            cs.stroke();
        }
        float base = y - h + 4.2f;
        if (r.style() == RowStyle.GROUP) {
            text(bold, fontSize, MARGIN + 3, base, fit(r.cells().get(0), bold, fontSize, WIDTH - 6), INK);
        } else {
            float x = MARGIN;
            List<String> cells = r.cells();
            for (int i = 0; i < widths.length; i++) {
                String c = i < cells.size() ? cells.get(i) : "";
                if (!c.isEmpty()) {
                    float avail = widths[i] - 6;
                    // Labels in total rows may run on into the empty cells after them.
                    if (r.style() != RowStyle.DATA) {
                        for (int j = i + 1; j < widths.length && (j >= cells.size() || cells.get(j).isEmpty()); j++) avail += widths[j];
                    }
                    String shown = fit(c, font, fontSize, avail);
                    boolean numeric = c.matches("-?\\d+(\\.\\d+)?");
                    float tx = numeric ? x + widths[i] - 3 - width(font, fontSize, shown) : x + 3;
                    text(font, fontSize, tx, base, shown, INK);
                }
                x += widths[i];
            }
        }
        cs.setStrokingColor(0.89f, 0.91f, 0.94f);
        cs.setLineWidth(0.3f);
        cs.moveTo(MARGIN, y - h);
        cs.lineTo(MARGIN + WIDTH, y - h);
        cs.stroke();
        y -= h;
    }

    // ---- pages ----

    private void newPage() throws IOException {
        if (cs != null) cs.close();
        PDPage page = new PDPage(PAGE);
        doc.addPage(page);
        cs = new PDPageContentStream(doc, page);
        y = TOP;
    }

    private void footers() throws IOException {
        int pages = doc.getNumberOfPages();
        String left = report.institution() + "  |  " + report.kind().title() + "  |  As at " + StaffFacts.longDate(report.asAt());
        for (int i = 0; i < pages; i++) {
            try (PDPageContentStream f = new PDPageContentStream(doc, doc.getPage(i), PDPageContentStream.AppendMode.APPEND, true, true)) {
                f.setStrokingColor(0.89f, 0.91f, 0.94f);
                f.setLineWidth(0.6f);
                f.moveTo(MARGIN, 34);
                f.lineTo(MARGIN + WIDTH, 34);
                f.stroke();
                draw(f, regular, 7.5f, MARGIN, 22, fit(left, regular, 7.5f, WIDTH - 90), GREY);
                String right = "Page " + (i + 1) + " of " + pages;
                draw(f, regular, 7.5f, MARGIN + WIDTH - width(regular, 7.5f, right), 22, right, GREY);
            }
        }
    }

    // ---- drawing helpers ----

    private void fill(float x, float yy, float w, float h, float[] color) throws IOException {
        cs.setNonStrokingColor(color[0], color[1], color[2]);
        cs.addRect(x, yy, w, h);
        cs.fill();
    }

    private void centred(PDType1Font font, float size, float yy, String s, float[] color) throws IOException {
        String shown = fit(s, font, size, WIDTH);
        text(font, size, (PAGE.getWidth() - width(font, size, shown)) / 2, yy, shown, color);
    }

    private void text(PDType1Font font, float size, float x, float yy, String s, float[] color) throws IOException {
        draw(cs, font, size, x, yy, s, color);
    }

    private void draw(PDPageContentStream s, PDType1Font font, float size, float x, float yy, String text, float[] color) throws IOException {
        s.beginText();
        s.setFont(font, size);
        s.setNonStrokingColor(color[0], color[1], color[2]);
        s.newLineAtOffset(x, yy);
        s.showText(LetterPdf.safe(text, font));
        s.endText();
    }

    private float width(PDType1Font font, float size, String s) throws IOException {
        return font.getStringWidth(LetterPdf.safe(s, font)) / 1000f * size;
    }

    /** Shortens text with "..." until it fits. */
    private String fit(String s, PDType1Font font, float size, float max) throws IOException {
        String t = LetterPdf.safe(s, font);
        if (width(font, size, t) <= max) return t;
        int lo = 0;
        int hi = t.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            if (width(font, size, t.substring(0, mid) + "...") <= max) lo = mid;
            else hi = mid - 1;
        }
        return t.substring(0, lo).stripTrailing() + "...";
    }

    private List<String> wrap(String text, PDType1Font font, float size, float max) throws IOException {
        List<String> lines = new java.util.ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : LetterPdf.safe(text, font).trim().split("\\s+")) {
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

    private static boolean notBlank(String s) { return s != null && !s.isBlank(); }
}
