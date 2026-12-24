package com.uniservice.separation.service;

import com.uniservice.separation.entity.SeparationType;

/** Published, inside the approving transaction, when an exit is approved (by review or because HR recorded it). */
public record SeparationApprovedEvent(Long separationRequestId, SeparationType separationType) {}
