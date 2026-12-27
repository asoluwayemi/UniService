package com.uniservice.visitors.entity;

/** Where a registration stands. A walk-in waits for its host ({@code AWAITING_HOST}) before it can be checked in. */
public enum VisitStatus { SCHEDULED, AWAITING_HOST, HOST_DECLINED, CANCELLED }
