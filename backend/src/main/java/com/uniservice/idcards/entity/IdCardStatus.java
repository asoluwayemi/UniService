package com.uniservice.idcards.entity;

/** ACTIVE cards are valid until their expiry date; the others were stopped early. */
public enum IdCardStatus { ACTIVE, LOST, CANCELLED, REPLACED }
