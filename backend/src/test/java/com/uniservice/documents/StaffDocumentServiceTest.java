package com.uniservice.documents;

import com.uniservice.auth.entity.User;
import com.uniservice.documents.dto.StaffDocumentResponse;
import com.uniservice.documents.entity.DocumentType;
import com.uniservice.documents.entity.StaffDocument;
import com.uniservice.documents.repository.StaffDocumentRepository;
import com.uniservice.documents.service.StaffDocumentService;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.storage.entity.StoredDocument;
import com.uniservice.storage.service.FileStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StaffDocumentServiceTest {

    @Mock private StaffDocumentRepository documents;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private FileStorageService storage;

    private StaffDocumentService service;
    private final LocalDate today = LocalDate.of(2027, 6, 15);
    private User owner;
    private User hr;
    private StaffProfile profile;
    private StoredDocument stored;

    @BeforeEach
    void setUp() {
        service = new StaffDocumentService(documents, staffProfiles, storage,
                Clock.fixed(today.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC));
        owner = new User();
        owner.setId(1L);
        owner.setFirstName("Ada");
        owner.setLastName("Obi");
        hr = new User();
        hr.setId(2L);
        hr.setUsername("hr");
        profile = StaffProfile.builder().user(owner).staffNumber("S-1").build();
        profile.setId(10L);
        stored = StoredDocument.builder().storageKey("k").originalFilename("contract.pdf").sizeBytes(100).build();
        lenient().when(documents.save(any(StaffDocument.class))).thenAnswer(i -> i.getArgument(0));
    }

    @Test
    void uploadStoresFileAndLinksToProfile() {
        MockMultipartFile file = new MockMultipartFile("file", "contract.pdf", "application/pdf", new byte[]{1});
        when(staffProfiles.findById(10L)).thenReturn(Optional.of(profile));
        when(storage.store(file, hr)).thenReturn(stored);

        StaffDocumentResponse r = service.upload(10L, file, DocumentType.CONTRACT, " Contract ", today.plusDays(30), hr);

        assertThat(r.title()).isEqualTo("Contract");
        assertThat(r.daysToExpiry()).isEqualTo(30);
        assertThat(r.filename()).isEqualTo("contract.pdf");
    }

    @Test
    void uploadRequiresTitleAndExistingProfile() {
        MockMultipartFile file = new MockMultipartFile("file", "a.pdf", "application/pdf", new byte[]{1});
        assertThatThrownBy(() -> service.upload(10L, file, DocumentType.OTHER, " ", null, hr))
                .isInstanceOf(IllegalArgumentException.class);
        when(staffProfiles.findById(99L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.upload(99L, file, DocumentType.OTHER, "x", null, hr))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(storage);
    }

    @Test
    void expiredDocumentHasNegativeDays() {
        StaffDocument d = StaffDocument.builder().staffProfile(profile).storedDocument(stored).docType(DocumentType.MEDICAL)
                .title("Medical").expiryDate(today.minusDays(3)).build();
        when(documents.findByExpiryDateLessThanEqualOrderByExpiryDateAsc(today.plusDays(60))).thenReturn(List.of(d));

        assertThat(service.expiring(60).get(0).daysToExpiry()).isEqualTo(-3);
    }

    @Test
    void downloadAllowedForOwnerAndManagerOnly() {
        StaffDocument d = StaffDocument.builder().staffProfile(profile).storedDocument(stored).docType(DocumentType.CONTRACT).title("c").build();
        when(documents.findById(5L)).thenReturn(Optional.of(d));

        assertThat(service.fileFor(5L, owner, false)).isSameAs(stored);
        assertThat(service.fileFor(5L, hr, true)).isSameAs(stored);
        assertThatThrownBy(() -> service.fileFor(5L, hr, false)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void deleteUnknownDocumentFails() {
        when(documents.findById(1L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.delete(1L)).isInstanceOf(IllegalArgumentException.class);
    }
}
