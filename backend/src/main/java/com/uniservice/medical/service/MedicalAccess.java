package com.uniservice.medical.service;

import java.util.Collection;

/** How much of someone else's medical record a viewer may see. */
public enum MedicalAccess {
    /** Medical staff (MEDICAL_MANAGE): everything, including clinical notes and sick-note reasons. */
    CLINICAL,
    /** HR (HR_ADMIN): fitness outcomes and restrictions, sick-note dates and insurance; never notes or reasons. */
    HR,
    NONE;

    public static final String PERMISSION = "MEDICAL_MANAGE";
    public static final String HR_ROLE = "ROLE_HR_ADMIN";

    public static MedicalAccess of(Collection<String> authorities) {
        if (authorities.contains(PERMISSION)) return CLINICAL;
        if (authorities.contains(HR_ROLE)) return HR;
        return NONE;
    }
}
