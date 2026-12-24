package com.uniservice.staffimport.entity;

public enum StaffImportMode {
    /** Import only when every row is valid. */
    ALL_OR_NOTHING,
    /** Import the valid rows and leave out the rows with problems. */
    SKIP_ERRORS
}
