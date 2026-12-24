package com.uniservice.housing.entity;

/** ALLOCATED is only set by allocating the unit to someone; the others are set by the housing officer. */
public enum UnitStatus { VACANT, ALLOCATED, UNDER_REPAIR, CONDEMNED }
