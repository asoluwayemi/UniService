package com.uniservice.roster.entity;

/** The colleague answers first, then the supervisor (head of the roster's unit) decides. */
public enum SwapStatus { PENDING_COLLEAGUE, PENDING_SUPERVISOR, APPROVED, DECLINED, REJECTED, CANCELLED }
