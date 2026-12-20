package com.uniservice.branding.service;

import com.uniservice.auth.entity.User;
import com.uniservice.branding.dto.BrandingDtos.Branding;
import com.uniservice.branding.dto.BrandingDtos.BrandingRequest;
import com.uniservice.branding.dto.BrandingDtos.Logo;
import com.uniservice.branding.entity.InstitutionSettings;
import com.uniservice.branding.repository.InstitutionSettingsRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.NoSuchElementException;

/**
 * The university's name, logo and colour. Read on every page load and in every email, so the public
 * view is kept in memory and refreshed whenever an administrator saves a change.
 */
@Service
@RequiredArgsConstructor
public class BrandingService {

    public static final String DEFAULT_NAME = "UniService";
    static final int MAX_LOGO_BYTES = 512 * 1024;

    private final InstitutionSettingsRepository repository;
    private final Clock clock;

    private volatile Branding cached;

    @Transactional(readOnly = true)
    public Branding branding() {
        Branding b = cached;
        if (b == null) {
            b = toView(load());
            cached = b;
        }
        return b;
    }

    /** The name to use in email subjects and bodies: the short name when set, otherwise the full name. */
    public String displayName() {
        try {
            Branding b = branding();
            if (b.shortName() != null && !b.shortName().isBlank()) return b.shortName();
            return b.name() == null || b.name().isBlank() ? DEFAULT_NAME : b.name();
        } catch (RuntimeException e) {
            // Branding must never stop an email or a sign-in from going out.
            return DEFAULT_NAME;
        }
    }

    @Transactional
    public Branding update(BrandingRequest req, User by) {
        InstitutionSettings s = load();
        s.setName(req.name().trim());
        s.setShortName(req.shortName().trim());
        s.setTagline(blankToNull(req.tagline()));
        s.setPrimaryColor(req.primaryColor().toLowerCase());
        s.setAddress(blankToNull(req.address()));
        s.setContactEmail(blankToNull(req.contactEmail()));
        s.setWebsite(blankToNull(req.website()));
        touch(s, by);
        return refresh(repository.save(s));
    }

    @Transactional
    public Branding uploadLogo(MultipartFile file, User by) {
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("Choose an image to upload.");
        if (file.getSize() > MAX_LOGO_BYTES) throw new IllegalArgumentException("The logo must be 512 KB or smaller.");
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new IllegalArgumentException("The image could not be read.");
        }
        String type = detectImageType(bytes);
        if (type == null) throw new IllegalArgumentException("The logo must be a PNG, JPEG or WebP image.");
        InstitutionSettings s = load();
        s.setLogo(bytes);
        s.setLogoContentType(type);
        s.setLogoUpdatedAt(Instant.now(clock));
        touch(s, by);
        return refresh(repository.save(s));
    }

    @Transactional
    public Branding removeLogo(User by) {
        InstitutionSettings s = load();
        s.setLogo(null);
        s.setLogoContentType(null);
        s.setLogoUpdatedAt(null);
        touch(s, by);
        return refresh(repository.save(s));
    }

    @Transactional(readOnly = true)
    public Logo logo() {
        InstitutionSettings s = load();
        if (s.getLogo() == null || s.getLogo().length == 0) throw new NoSuchElementException("No logo has been uploaded.");
        long version = s.getLogoUpdatedAt() == null ? 0 : s.getLogoUpdatedAt().toEpochMilli();
        return new Logo(s.getLogo(), s.getLogoContentType(), version);
    }

    /** Recognises PNG, JPEG and WebP by their first bytes. SVG is refused: it can carry script. */
    static String detectImageType(byte[] b) {
        if (b == null) return null;
        if (b.length >= 8 && (b[0] & 0xff) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return "image/png";
        if (b.length >= 3 && (b[0] & 0xff) == 0xff && (b[1] & 0xff) == 0xd8 && (b[2] & 0xff) == 0xff) return "image/jpeg";
        if (b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return "image/webp";
        return null;
    }

    private InstitutionSettings load() {
        return repository.findById(InstitutionSettings.SINGLETON_ID).orElseGet(() -> {
            InstitutionSettings s = new InstitutionSettings();
            s.setName(DEFAULT_NAME);
            s.setShortName(DEFAULT_NAME);
            s.setTagline("University Staff Management");
            s.setPrimaryColor("#1d4ed8");
            return s;
        });
    }

    private Branding refresh(InstitutionSettings s) {
        Branding b = toView(s);
        cached = b;
        return b;
    }

    private void touch(InstitutionSettings s, User by) {
        s.setUpdatedAt(Instant.now(clock));
        s.setUpdatedBy(by == null ? null : by.getUsername());
    }

    private static Branding toView(InstitutionSettings s) {
        String logoUrl = null;
        if (s.getLogoContentType() != null) {
            long v = s.getLogoUpdatedAt() == null ? 0 : s.getLogoUpdatedAt().toEpochMilli();
            logoUrl = "/api/branding/logo?v=" + v;
        }
        return new Branding(s.getName(), s.getShortName(), s.getTagline(), s.getPrimaryColor(),
                s.getAddress(), s.getContactEmail(), s.getWebsite(), logoUrl);
    }

    private static String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }
}
