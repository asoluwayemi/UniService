package com.uniservice.documents.dto;

import com.uniservice.documents.entity.DocumentType;

import java.time.Instant;
import java.time.LocalDate;

public record StaffDocumentResponse(
        Long id, Long staffProfileId, String staffName, String staffNumber, DocumentType docType, String title,
        LocalDate expiryDate, Long daysToExpiry, String filename, long sizeBytes, Instant uploadedAt) {
}
