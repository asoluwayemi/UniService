package com.uniservice.retirement.entity;

import com.uniservice.documents.entity.DocumentType;

/** The documents a staff member gathers before retiring, in the order they are shown. */
public enum ChecklistItem {
    BIRTH_CERTIFICATE("Birth certificate or sworn declaration of age",
            "Proves your date of birth, which sets your retirement date.", DocumentType.IDENTIFICATION),
    FIRST_APPOINTMENT_LETTER("Letter of first appointment",
            "Proves when your pensionable service started.", DocumentType.APPOINTMENT_LETTER),
    PROMOTION_LETTERS("Promotion and confirmation letters",
            "All letters of promotion, confirmation of appointment and upgrading.", DocumentType.APPOINTMENT_LETTER),
    RSA_STATEMENT("Latest RSA statement",
            "From your Pension Fund Administrator, showing your RSA PIN and balance.", DocumentType.OTHER),
    PASSPORT_PHOTOGRAPHS("Recent passport photographs",
            "Usually several copies, for the PFA and the pension benefit application.", DocumentType.IDENTIFICATION),
    CLEARANCE("Exit clearance",
            "Clearance from your department, the library, finance and others. HR starts this with your retirement case.",
            DocumentType.OTHER);

    private final String label;
    private final String hint;
    private final DocumentType documentType;

    ChecklistItem(String label, String hint, DocumentType documentType) {
        this.label = label;
        this.hint = hint;
        this.documentType = documentType;
    }

    public String label() { return label; }
    public String hint() { return hint; }
    public DocumentType documentType() { return documentType; }
}
