package com.uniservice.transport.entity;

/** IN_USE is set while a trip is on the road; UNDER_REPAIR and OUT_OF_SERVICE vehicles cannot be assigned. */
public enum VehicleStatus { AVAILABLE, IN_USE, UNDER_REPAIR, OUT_OF_SERVICE }
