package com.uniservice.bulkmessages.entity;

/** SCHEDULED waits for its time; QUEUED waits for the sender; SENDING is going out; SENT has nothing left to send. */
public enum BulkMessageStatus { SCHEDULED, QUEUED, SENDING, SENT, CANCELLED }
