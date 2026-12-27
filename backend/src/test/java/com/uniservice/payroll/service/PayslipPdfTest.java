package com.uniservice.payroll.service;

import com.uniservice.payroll.dto.PayrollDtos.PayslipLineResponse;
import com.uniservice.payroll.dto.PayrollDtos.PayslipResponse;
import com.uniservice.payroll.entity.ComponentType;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PayslipPdfTest {

    private static PayslipResponse slip(String name) {
        return new PayslipResponse(7L, "2027-01", 3L, name, "S/001",
                new BigDecimal("100000.00"), new BigDecimal("120000.00"), new BigDecimal("8000.00"), new BigDecimal("112000.00"),
                List.of(new PayslipLineResponse("Housing", ComponentType.ALLOWANCE, new BigDecimal("20000.00")),
                        new PayslipLineResponse("Pension", ComponentType.DEDUCTION, new BigDecimal("8000.00"))),
                new BigDecimal("8000.00"), new BigDecimal("10000.00"), BigDecimal.ZERO);
    }

    @Test
    void render_writesTheFiguresIntoAPdf() throws Exception {
        byte[] bytes = PayslipPdf.render(slip("Ada Obi"), "Test University");

        assertThat(new String(bytes, 0, 5)).isEqualTo("%PDF-");
        try (PDDocument doc = Loader.loadPDF(bytes)) {
            String text = new PDFTextStripper().getText(doc);
            assertThat(text).contains("Test University", "Payslip for 2027-01", "Ada Obi", "S/001",
                    "Housing", "20,000.00", "-8,000.00", "Net pay", "112,000.00");
        }
    }

    @Test
    void render_copesWithCharactersTheBuiltInFontLacks() {
        byte[] bytes = PayslipPdf.render(slip("Ọlá Ẹ̀kọ́ 李"), null);
        assertThat(bytes.length).isGreaterThan(500);
    }

    @Test
    void fileName_isSafe() {
        assertThat(PayslipPdf.fileName(slip("x"))).isEqualTo("payslip-2027-01-S001.pdf");
    }
}
