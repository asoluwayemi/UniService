package com.uniservice.idcards;

import com.uniservice.branding.dto.BrandingDtos.Branding;
import com.uniservice.idcards.entity.IdCard;
import com.uniservice.idcards.entity.IdCardStatus;
import com.uniservice.idcards.service.IdCardPdf;
import com.uniservice.idcards.service.PassportPhoto;
import com.uniservice.staff.entity.StaffCategory;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class IdCardPdfAndPhotoTest {

    @Test
    void photoIsCroppedToPassportShapeAsJpeg() throws IOException {
        byte[] out = PassportPhoto.normalise(png(800, 600));

        BufferedImage img = ImageIO.read(new ByteArrayInputStream(out));
        assertThat(img.getWidth()).isEqualTo(360);
        assertThat(img.getHeight()).isEqualTo(480);
        assertThat(out[0]).isEqualTo((byte) 0xFF); // JPEG marker
        assertThat(out[1]).isEqualTo((byte) 0xD8);
    }

    @Test
    void rejectsFilesThatAreNotPhotosOrAreTooSmall() throws IOException {
        assertThatThrownBy(() -> PassportPhoto.normalise("not an image".getBytes()))
                .hasMessageContaining("JPEG or PNG");
        byte[] tiny = png(80, 80);
        assertThatThrownBy(() -> PassportPhoto.normalise(tiny)).hasMessageContaining("too small");
    }

    @Test
    void cardHasAFrontAndBackAtBankCardSize() throws IOException {
        IdCard card = card(IdCardStatus.ACTIVE);
        byte[] pdf = IdCardPdf.render(card, branding(), null, "https://theuniservice.com/card/ABCDEFGHJKMN");

        try (PDDocument doc = Loader.loadPDF(pdf)) {
            assertThat(doc.getNumberOfPages()).isEqualTo(2);
            assertThat(doc.getPage(0).getMediaBox().getWidth()).isBetween(242f, 243f);
            String text = new PDFTextStripper().getText(doc);
            assertThat(text).contains("University of Ibadan", "STAFF IDENTITY CARD", "Ada Obi", "UI/1234",
                    "UI/ID/2026/00001", "This card is the property of University of", "ABCDEFGHJKMN");
            assertThat(text).doesNotContain("CANCELLED");
        }
    }

    @Test
    void stoppedCardIsStampedSoAReprintCannotPassAsValid() throws IOException {
        byte[] pdf = IdCardPdf.render(card(IdCardStatus.LOST), branding(), null, "https://x/card/ABC");
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            assertThat(new PDFTextStripper().getText(doc)).contains("REPORTED LOST");
        }
    }

    private static IdCard card(IdCardStatus status) throws IOException {
        return IdCard.builder().cardNumber("UI/ID/2026/00001").verificationCode("ABCDEFGHJKMN").staffName("Ada Obi")
                .staffNumber("UI/1234").designation("Senior Lecturer").unitName("Department of Physics")
                .category(StaffCategory.ACADEMIC).photo(PassportPhoto.normalise(png(400, 500)))
                .issuedOn(LocalDate.of(2026, 12, 20)).expiresOn(LocalDate.of(2031, 12, 20)).status(status)
                .issuedBy("Hauwa Bello").build();
    }

    private static Branding branding() {
        return new Branding("University of Ibadan", "UI", "Recte Sapere Fons", "#0f766e", "Oyo Road\nIbadan",
                "registrar@ui.edu.ng", "https://ui.edu.ng", null);
    }

    static byte[] png(int w, int h) throws IOException {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.ORANGE);
        g.fillRect(0, 0, w, h);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }
}
