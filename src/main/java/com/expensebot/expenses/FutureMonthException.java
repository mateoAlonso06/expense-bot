package com.expensebot.expenses;

import java.time.YearMonth;

/** A summary was asked for a month that has not started yet, so it cannot have expenses. */
public class FutureMonthException extends RuntimeException {
    public FutureMonthException(YearMonth month) {
        super("Month " + month + " has not started yet");
    }
}
