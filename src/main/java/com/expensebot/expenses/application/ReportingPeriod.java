package com.expensebot.expenses.application;

import com.expensebot.expenses.InvalidPeriodException;

import java.time.LocalDate;

/**
 * The days a spending report covers, both included. Shared by every report so they all read the same period from the
 * same request.
 */
record ReportingPeriod(LocalDate start, LocalDate end) {

    /**
     * Without {@code from} and {@code to}, the current month until today; with only {@code to}, from the first day of
     * its month; with only {@code from}, until today. An end after today is cut to today.
     *
     * @throws InvalidPeriodException when the period starts after today, {@code from} is after {@code to}, or a date
     *                                is before year 1
     */
    static ReportingPeriod resolve(LocalDate from, LocalDate to, LocalDate today) {
        LocalDate end = to != null ? to : today;
        LocalDate start = from != null ? from : end.withDayOfMonth(1);

        // PostgreSQL stores years before 1 (as BC), but no expense can be dated there.
        if (start.getYear() < 1) {
            throw new InvalidPeriodException("Dates must be from year 1 on");
        }
        // Checked before 'from' against 'to': without 'to', the end is today, and the user never sent a 'to'.
        if (start.isAfter(today)) {
            throw new InvalidPeriodException("The period starts after today");
        }
        if (start.isAfter(end)) {
            throw new InvalidPeriodException("'from' must not be after 'to'");
        }
        LocalDate cutEnd = end.isAfter(today) ? today : end;
        return new ReportingPeriod(start, cutEnd);
    }
}
