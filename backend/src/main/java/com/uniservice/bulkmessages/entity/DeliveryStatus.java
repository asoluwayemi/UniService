package com.uniservice.bulkmessages.entity;

/** PENDING is still to be sent; SKIPPED was never tried (no address, or notifications turned off). */
public enum DeliveryStatus { PENDING, SENT, FAILED, SKIPPED }
