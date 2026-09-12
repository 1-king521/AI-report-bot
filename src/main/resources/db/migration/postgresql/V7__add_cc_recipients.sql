ALTER TABLE conversation_session ADD COLUMN cc_user_ids VARCHAR(2000);
ALTER TABLE conversation_session ADD COLUMN cc_user_names VARCHAR(2000);

ALTER TABLE filing_record ADD COLUMN cc_user_ids VARCHAR(2000);
ALTER TABLE filing_record ADD COLUMN cc_user_names VARCHAR(2000);
