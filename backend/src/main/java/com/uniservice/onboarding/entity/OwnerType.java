package com.uniservice.onboarding.entity;

/**
 * Who does an onboarding task. HR is anyone with ONBOARDING_MANAGE; UNIT is a named unit (ICT, Bursary, Works...):
 * its head and the staff posted to it; DEPARTMENT is the head of the new hire's own unit; NEW_HIRE is the new hire.
 */
public enum OwnerType {
    HR, UNIT, DEPARTMENT, NEW_HIRE
}
