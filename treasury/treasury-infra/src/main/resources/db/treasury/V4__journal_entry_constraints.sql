-- 分录金额必须为正（借贷方向由 dc 表达；零金额行不入账），且同一成交的行号唯一。
ALTER TABLE journal_entry ADD CONSTRAINT ck_journal_entry_amount_positive CHECK (amount > 0);
ALTER TABLE journal_entry ADD CONSTRAINT uq_journal_entry_deal_line UNIQUE (deal_no, line_no);
