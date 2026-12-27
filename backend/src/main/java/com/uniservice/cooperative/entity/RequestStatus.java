package com.uniservice.cooperative.entity;

/** A withdrawal goes PENDING, APPROVED, then PAID once the payment is recorded; a change of amount stops at APPROVED. */
public enum RequestStatus { PENDING, APPROVED, PAID, DECLINED, CANCELLED }
