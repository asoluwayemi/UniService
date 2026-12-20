package com.uniservice.letters;

import com.uniservice.branding.dto.BrandingDtos.Branding;
import com.uniservice.letters.entity.IssuedLetter;
import com.uniservice.letters.service.LetterPdf;
import com.uniservice.staff.entity.StaffProfile;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;

class LetterPdfTest {

    private static final Branding BRANDING = new Branding("University of Ibadan", "UI", "Recte Sapere Fons", "#0f766e",
            "Oyo Road\nIbadan", "registry@ui.edu.ng", "https://ui.edu.ng", null);

    @Test
    void drawsTheLetterheadReferenceBodySignatureAndVerificationLink() throws Exception {
        byte[] pdf = LetterPdf.render(letter("This is to introduce Ada Obi.\n\nShe earns ₦250,000 — “monthly”. 中文"),
                BRANDING, png(), "https://theuniservice.com/verify/ABCDEFGHJKMN", ZoneId.of("Africa/Lagos"));

        try (PDDocument doc = Loader.loadPDF(pdf)) {
            String text = new PDFTextStripper().getText(doc);
            assertThat(doc.getNumberOfPages()).isEqualTo(1);
            assertThat(text).contains("University of Ibadan", "Recte Sapere Fons", "Oyo Road, Ibadan",
                    "Ref: UI/HR/2026/00007", "18 December 2026", "LETTER OF INTRODUCTION", "This is to introduce Ada Obi.",
                    "N250,000", "Hauwa Bello", "Deputy Registrar", "https://theuniservice.com/verify/ABCDEFGHJKMN");
            assertThat(text).doesNotContain("REVOKED");
        }
    }

    @Test
    void longLettersRunOntoMorePagesAndRevokedLettersAreStamped() throws Exception {
        IssuedLetter l = letter(("A long paragraph about the staff member's service to the university. ".repeat(12) + "\n\n").repeat(8));
        l.setRevokedAt(Instant.parse("2026-12-19T09:00:00Z"));

        byte[] pdf = LetterPdf.render(l, BRANDING, null, "https://x/verify/C", ZoneId.of("Africa/Lagos"));

        try (PDDocument doc = Loader.loadPDF(pdf)) {
            assertThat(doc.getNumberOfPages()).isGreaterThan(1);
            String text = new PDFTextStripper().getText(doc);
            assertThat(text).contains("REVOKED", "Page 1 of", "Hauwa Bello");
        }
    }

    @Test
    void anUnreadableLogoIsLeftOut() throws Exception {
        byte[] pdf = LetterPdf.render(letter("Body"), BRANDING, new byte[]{1, 2, 3}, "https://x/verify/C", ZoneId.of("UTC"));
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            assertThat(new PDFTextStripper().getText(doc)).contains("University of Ibadan", "Body");
        }
    }

    private static IssuedLetter letter(String body) {
        StaffProfile staff = StaffProfile.builder().staffNumber("UI/1").build();
        return IssuedLetter.builder().referenceNo("UI/HR/2026/00007").verificationCode("ABCDEFGHJKMN").staffProfile(staff)
                .heading("Letter of introduction").addressee("To whom it may concern").body(body).closing("Yours faithfully,")
                .signatoryName("Hauwa Bello").signatoryTitle("Deputy Registrar (Establishments)").issuedBy("hr")
                .issuedAt(Instant.parse("2026-12-18T09:00:00Z")).build();
    }

    private static byte[] png() throws Exception {
        BufferedImage img = new BufferedImage(40, 40, BufferedImage.TYPE_INT_ARGB);
        img.setRGB(10, 10, 0xff0f766e);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }
}
