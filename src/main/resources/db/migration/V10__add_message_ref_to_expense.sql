-- Groups the expenses stored from one incoming message ("nafta 5000, café 1500" stores two with the same ref), so a
-- correction without a reference can tell that the last message created several and ask which one.
-- Every new expense has one; it stays NULL for expenses stored before this migration. No index: it is only compared
-- in the application over a user's few recent expenses.
ALTER TABLE expense ADD COLUMN message_ref UUID;
