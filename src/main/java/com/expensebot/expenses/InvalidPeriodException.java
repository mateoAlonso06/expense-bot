package com.expensebot.expenses;

/** A period that cannot have expenses or makes no sense, such as one that starts after it ends. */
public class InvalidPeriodException extends RuntimeException {
    public InvalidPeriodException(String message) {
        super(message);
    }
}
