package com.uniservice.branding.service;

import com.uniservice.auth.entity.User;
import com.uniservice.branding.dto.BrandingDtos.Branding;
import com.uniservice.branding.dto.BrandingDtos.BrandingRequest;
import com.uniservice.branding.entity.InstitutionSettings;
import com.uniservice.branding.repository.InstitutionSettingsRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BrandingServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-19T09:00:00Z");
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0d, 0x0a, 0x1a, 0x0a, 0, 0};

    @Mock private InstitutionSettingsRepository repository;
    private BrandingService service;
    private InstitutionSettings row;
    private User admin;

    @BeforeEach
    void setUp() {
        service = new BrandingService(repository, Clock.fixed(NOW, ZoneOffset.UTC));
        row = new InstitutionSettings();
        row.setName("UniService");
        row.setShortName("UniService");
        row.setPrimaryColor("#1d4ed8");
        lenient().when(repository.findById(1L)).thenReturn(Optional.of(row));
        lenient().when(repository.save(any())).thenAnswer(i -> i.getArgument(0));
        admin = new User();
        admin.setUsername("admin");
    }

    @Test
    void savesTrimmedValuesAndRefreshesTheCachedView() {
        assertThat(service.branding().name()).isEqualTo("UniService");

        Branding b = service.update(new BrandingRequest("  University of Ibadan ", "UI", "  ", "#0F766E",
                "Oyo Road, Ibadan", "hr@ui.edu.ng", ""), admin);

        assertThat(b.name()).isEqualTo("University of Ibadan");
        assertThat(b.primaryColor()).isEqualTo("#0f766e");
        assertThat(b.tagline()).isNull();
        assertThat(b.website()).isNull();
        assertThat(service.branding()).isEqualTo(b);
        assertThat(service.displayName()).isEqualTo("UI");
        assertThat(row.getUpdatedBy()).isEqualTo("admin");
        verify(repository, times(2)).findById(1L); // the second read comes from memory
    }

    @Test
    void acceptsAPngLogoAndGivesItAVersionedUrl() {
        Branding b = service.uploadLogo(new MockMultipartFile("file", "logo.png", "image/png", PNG), admin);

        assertThat(b.logoUrl()).isEqualTo("/api/branding/logo?v=" + NOW.toEpochMilli());
        assertThat(service.logo().contentType()).isEqualTo("image/png");
    }

    @Test
    void refusesAnythingThatIsNotARasterImage() {
        byte[] svg = "<svg xmlns='http://www.w3.org/2000/svg'><script>alert(1)</script></svg>".getBytes();
        assertThatThrownBy(() -> service.uploadLogo(new MockMultipartFile("file", "logo.png", "image/png", svg), admin))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("PNG, JPEG or WebP");
        verify(repository, never()).save(any());
    }

    @Test
    void refusesALogoOver512Kb() {
        byte[] big = new byte[BrandingService.MAX_LOGO_BYTES + 1];
        System.arraycopy(PNG, 0, big, 0, PNG.length);
        assertThatThrownBy(() -> service.uploadLogo(new MockMultipartFile("file", "logo.png", "image/png", big), admin))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("512 KB");
    }

    @Test
    void removingTheLogoClearsItsUrl() {
        service.uploadLogo(new MockMultipartFile("file", "logo.png", "image/png", PNG), admin);
        Branding b = service.removeLogo(admin);

        assertThat(b.logoUrl()).isNull();
        assertThatThrownBy(service::logo).isInstanceOf(NoSuchElementException.class);
    }

    @Test
    void recognisesJpegAndWebp() {
        assertThat(BrandingService.detectImageType(new byte[]{(byte) 0xff, (byte) 0xd8, (byte) 0xff, 0})).isEqualTo("image/jpeg");
        assertThat(BrandingService.detectImageType("RIFF0000WEBPVP8 ".getBytes())).isEqualTo("image/webp");
        assertThat(BrandingService.detectImageType("GIF89a".getBytes())).isNull();
    }

    @Test
    void displayNameFallsBackWhenTheDatabaseIsUnavailable() {
        when(repository.findById(1L)).thenThrow(new RuntimeException("down"));
        assertThat(service.displayName()).isEqualTo("UniService");
    }
}
