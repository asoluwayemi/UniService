package com.uniservice.helpdesk.entity;

public enum TicketStatus {
    OPEN, IN_PROGRESS, WAITING_ON_STAFF, RESOLVED, CLOSED;

    /** Still being worked on (not resolved or closed). */
    public boolean active() { return this != RESOLVED && this != CLOSED; }
}
