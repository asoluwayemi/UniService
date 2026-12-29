package com.uniservice.speakup.entity;

/** received → under review → investigating → resolved or dismissed. */
public enum SpeakUpStatus {
    RECEIVED, UNDER_REVIEW, INVESTIGATING, RESOLVED, DISMISSED;

    public boolean isClosed() { return this == RESOLVED || this == DISMISSED; }
}
