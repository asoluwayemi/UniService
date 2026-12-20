package com.uniservice.surveys.entity;

public enum QuestionType {
    SINGLE_CHOICE, MULTIPLE_CHOICE, RATING, YES_NO, TEXT;

    public boolean hasOptions() { return this == SINGLE_CHOICE || this == MULTIPLE_CHOICE; }
}
