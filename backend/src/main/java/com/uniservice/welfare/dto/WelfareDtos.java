package com.uniservice.welfare.dto;

import com.uniservice.welfare.entity.WelfareStatus;
import com.uniservice.welfare.entity.WelfareType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class WelfareDtos {

    private WelfareDtos() {}

    /** {@code staffProfileId} is only read when HR raises a request for someone. */
    public record RequestInput(@NotNull WelfareType type, @NotBlank @Size(max = 1000) String note, Long staffProfileId) {}

    public record ApproveInput(@DecimalMin("0.01") @Digits(integer = 12, fraction = 2) BigDecimal amount, @Size(max = 500) String note) {}

    public record DeclineInput(@NotBlank @Size(max = 500) String note) {}

    public record PaymentInput(@NotNull LocalDate paidOn, @NotBlank @Size(max = 100) String reference) {}

    public record AmountInput(@NotNull WelfareType type, @NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal amount) {}

    public record AmountsInput(@NotNull @Valid List<AmountInput> amounts) {}

    /** {@code amount} is null when HR has not set one; OTHER is always decided case by case. */
    public record AmountResponse(WelfareType type, String label, BigDecimal amount) {}

    public record WelfareResponse(Long id, Long staffProfileId, String staffName, String staffNumber, WelfareType type,
                                  String typeLabel, String note, boolean hasDocument, String documentName,
                                  String raisedBy, boolean raisedByHr, WelfareStatus status, BigDecimal amount,
                                  BigDecimal standardAmount, String decidedBy, Instant decidedAt, String decisionNote,
                                  LocalDate paidOn, String paymentReference, Instant createdAt) {}

    public record MyWelfare(List<WelfareResponse> requests, List<AmountResponse> amounts) {}

    public record StaffOption(Long id, String staffName, String staffNumber) {}
}
