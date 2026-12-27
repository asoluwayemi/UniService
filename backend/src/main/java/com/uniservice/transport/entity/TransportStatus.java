package com.uniservice.transport.entity;

/**
 * PENDING_HEAD: with the head of unit; PENDING_OFFICER: with the transport officer to assign a vehicle and driver;
 * ASSIGNED: booked; IN_PROGRESS: the driver has logged the odometer out; COMPLETED: back, odometer in logged.
 */
public enum TransportStatus { PENDING_HEAD, PENDING_OFFICER, ASSIGNED, IN_PROGRESS, COMPLETED, REJECTED, WITHDRAWN, CANCELLED }
