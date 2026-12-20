package com.uniservice.documents.service;

import com.uniservice.auth.entity.User;
import com.uniservice.documents.dto.StaffDocumentResponse;
import com.uniservice.documents.entity.DocumentType;
import com.uniservice.documents.entity.StaffDocument;
import com.uniservice.documents.repository.StaffDocumentRepository;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.storage.entity.StoredDocument;
import com.uniservice.storage.service.FileStorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Service
@RequiredArgsConstructor
public class StaffDocumentService {

    private final StaffDocumentRepository documents;
    private final StaffProfileRepository staffProfiles;
    private final FileStorageService storage;
    private final Clock clock;

    @Transactional
    public StaffDocumentResponse upload(Long staffProfileId, MultipartFile file, DocumentType type, String title,
                                        LocalDate expiryDate, User actor) {
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("A title is required");
        }
        StaffProfile profile = staffProfiles.findById(staffProfileId)
                .orElseThrow(() -> new IllegalArgumentException("Staff profile not found"));
        StoredDocument stored = storage.store(file, actor);
        StaffDocument doc = StaffDocument.builder().staffProfile(profile).storedDocument(stored).docType(type)
                .title(title.trim()).expiryDate(expiryDate).build();
        doc.setCreatedBy(actor.getUsername());
        doc.setUpdatedBy(actor.getUsername());
        return toResponse(documents.save(doc));
    }

    @Transactional(readOnly = true)
    public List<StaffDocumentResponse> forStaff(Long staffProfileId) {
        StaffProfile profile = staffProfiles.findById(staffProfileId)
                .orElseThrow(() -> new IllegalArgumentException("Staff profile not found"));
        return documents.findByStaffProfileOrderByCreatedAtDesc(profile).stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<StaffDocumentResponse> mine(User user) {
        return staffProfiles.findByUser(user)
                .map(p -> documents.findByStaffProfileOrderByCreatedAtDesc(p).stream().map(this::toResponse).toList())
                .orElse(List.of());
    }

    /** Documents already expired or expiring within the given number of days, soonest first. */
    @Transactional(readOnly = true)
    public List<StaffDocumentResponse> expiring(int days) {
        LocalDate cutoff = LocalDate.now(clock).plusDays(Math.min(Math.max(days, 0), 730));
        return documents.findByExpiryDateLessThanEqualOrderByExpiryDateAsc(cutoff).stream().map(this::toResponse).toList();
    }

    @Transactional
    public void delete(Long id) {
        StaffDocument doc = find(id);
        documents.delete(doc);
    }

    /** Access check for downloads: the owner, or a document manager. */
    @Transactional(readOnly = true)
    public StoredDocument fileFor(Long id, User user, boolean isManager) {
        StaffDocument doc = find(id);
        if (!isManager && !doc.getStaffProfile().getUser().getId().equals(user.getId())) {
            throw new AccessDeniedException("Not your document");
        }
        return doc.getStoredDocument();
    }

    private StaffDocument find(Long id) {
        return documents.findById(id).orElseThrow(() -> new IllegalArgumentException("Document not found"));
    }

    private StaffDocumentResponse toResponse(StaffDocument d) {
        User u = d.getStaffProfile().getUser();
        Long days = d.getExpiryDate() == null ? null : ChronoUnit.DAYS.between(LocalDate.now(clock), d.getExpiryDate());
        return new StaffDocumentResponse(d.getId(), d.getStaffProfile().getId(), u.getFirstName() + " " + u.getLastName(),
                d.getStaffProfile().getStaffNumber(), d.getDocType(), d.getTitle(), d.getExpiryDate(), days,
                d.getStoredDocument().getOriginalFilename(), d.getStoredDocument().getSizeBytes(), d.getCreatedAt());
    }
}
