package com.uniservice.payroll.service;

import com.uniservice.payroll.dto.PayrollDtos.PayslipLineResponse;
import com.uniservice.payroll.dto.PayrollDtos.PayslipResponse;
import com.uniservice.payroll.entity.ComponentType;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/** Draws one payslip as a plain A4 PDF the staff member can save or print, e.g. from their phone. */
public final class PayslipPdf {

    private static final float MARGIN = 56;
    private static final float WIDTH = PDRectangle.A4.getWidth() - 2 * MARGIN;
    private static final float[] INK = {0.06f, 0.09f, 0.16f};
    private static final float[] GREY = {0.39f, 0.45f, 0.55f};

    private final PDType1Font regular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    private final PDType1Font bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
    private final PayslipResponse slip;
    private final String institution;
    private PDPageContentStream cs;
    private float y;

    private PayslipPdf(PayslipResponse slip, String institution) {
        this.slip = slip;
        this.institution = institution == null || institution.isBlank() ? "UniService" : institution;
    }

    public static byte[] render(PayslipResponse slip, String institution) {
        try {
            return new PayslipPdf(slip, institution).draw();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not create the payslip PDF", e);
        }
    }

    /** The download's file name, e.g. payslip-2027-01-S-001.pdf. */
    public static String fileName(PayslipResponse slip) {
        String number = slip.staffNumber() == null ? "" : "-" + slip.staffNumber().replaceAll("[^A-Za-z0-9-]", "");
        return "payslip-" + slip.period() + number + ".pdf";
    }

    private byte[] draw() throws IOException {
        try (PDDocument doc = new PDDocument()) {
            doc.getDocumentInformation().setTitle("Payslip " + slip.period());
            doc.getDocumentInformation().setAuthor(safe(institution));
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            y = PDRectangle.A4.getHeight() - MARGIN;
            try (PDPageContentStream stream = new PDPageContentStream(doc, page)) {
                cs = stream;
                text(bold, 16, MARGIN, institution, INK);
                y -= 22;
                text(regular, 11, MARGIN, "Payslip for " + slip.period(), GREY);
                y -= 30;
                text(bold, 11, MARGIN, slip.staffName(), INK);
                y -= 15;
                text(regular, 10, MARGIN, "Staff number " + slip.staffNumber(), GREY);
                y -= 28;

                row("Basic salary", slip.basic(), false);
                for (PayslipLineResponse l : slip.lines()) {
                    if (l.componentType() == ComponentType.ALLOWANCE) row(l.name(), l.amount(), false);
                }
                rule();
                row("Gross pay", slip.gross(), true);
                for (PayslipLineResponse l : slip.lines()) {
                    if (l.componentType() == ComponentType.DEDUCTION) row(l.name(), l.amount().negate(), false);
                }
                rule();
                row("Net pay", slip.net(), true);

                boolean pension = positive(slip.pensionEmployer());
                boolean benefits = positive(slip.benefitsEmployer());
                if (pension || benefits) {
                    y -= 14;
                    String extra = "Paid by the university on top of your pay:"
                            + (pension ? " pension " + money(slip.pensionEmployer()) : "")
                            + (pension && benefits ? " ·" : "")
                            + (benefits ? " benefits " + money(slip.benefitsEmployer()) : "");
                    text(regular, 9, MARGIN, extra, GREY);
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        }
    }

    private void row(String label, BigDecimal amount, boolean strong) throws IOException {
        PDType1Font font = strong ? bold : regular;
        text(font, 10.5f, MARGIN, label, INK);
        String value = money(amount);
        text(font, 10.5f, MARGIN + WIDTH - font.getStringWidth(safe(value)) / 1000 * 10.5f, value, INK);
        y -= 17;
    }

    private void rule() throws IOException {
        cs.setStrokingColor(0.85f, 0.87f, 0.9f);
        cs.setLineWidth(0.7f);
        cs.moveTo(MARGIN, y + 11);
        cs.lineTo(MARGIN + WIDTH, y + 11);
        cs.stroke();
        y -= 4;
    }

    private void text(PDType1Font font, float size, float x, String value, float[] rgb) throws IOException {
        cs.beginText();
        cs.setNonStrokingColor(rgb[0], rgb[1], rgb[2]);
        cs.setFont(font, size);
        cs.newLineAtOffset(x, y);
        cs.showText(safe(value));
        cs.endText();
    }

    private static boolean positive(BigDecimal v) {
        return v != null && v.signum() > 0;
    }

    static String money(BigDecimal value) {
        DecimalFormat format = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.UK));
        return format.format(value == null ? BigDecimal.ZERO : value);
    }

    /** The built-in PDF fonts only cover Latin-1 and a few symbols: anything else becomes '?'. */
    static String safe(String value) {
        if (value == null) return "";
        StringBuilder sb = new StringBuilder(value.length());
        for (char c : value.toCharArray()) {
            if (c == '\t' || c == '\n' || c == '\r') sb.append(' ');
            else if ((c >= 0x20 && c <= 0x7e) || (c >= 0xa0 && c <= 0xff) || c == '·' || c == '–' || c == '’') sb.append(c);
            else sb.append('?');
        }
        return sb.toString();
    }
}
