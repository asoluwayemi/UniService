package com.uniservice.dashboard.dto;

import java.time.LocalDate;

/**
 * One thing waiting for the signed-in user. {@code count} is set for HR queues ("4 training requests to review") and
 * is 1 for personal items. {@code dueDate} is set when there is a deadline; {@code overdue} when it has passed.
 */
public record PendingAction(String category, String title, String detail, String link, LocalDate dueDate,
                            boolean overdue, int count) {

    public static PendingAction item(String category, String title, String detail, String link, LocalDate dueDate,
                                     LocalDate today) {
        return new PendingAction(category, title, detail, link, dueDate, dueDate != null && dueDate.isBefore(today), 1);
    }

    public static PendingAction queue(String category, String title, String link, long count) {
        return new PendingAction(category, title, null, link, null, false, (int) count);
    }
}
