package com.expensebot.conversation.application;

/**
 * Reads which of the listed options a reply picks ("2", "el segundo", "playadito", "la de 10 lucas"). It only reads;
 * the caller decides what to do with the pick.
 */
public interface CandidatePicker {

    /**
     * @param reply   the user's message
     * @param options the numbered list the user was shown, one option per line ("1. yerba amanda · $9.000")
     */
    Pick pick(String reply, String options);

    /** What the reply says about the options. Sealed: a {@code switch} over it is checked by the compiler. */
    sealed interface Pick {

        /** The reply names exactly one option, by its number in the list (1 is the first). */
        record Chosen(int number) implements Pick {
        }

        /** The reply is about the options but does not single one out ("yerba" when both are yerba). */
        record Unclear() implements Pick {
        }

        /** The reply is not about the options: a new expense, another correction, "dejá". */
        record Other() implements Pick {
        }
    }
}
