ALTER TABLE conversation_session ADD COLUMN risk_q1 BOOLEAN;
ALTER TABLE conversation_session ADD COLUMN risk_q2 BOOLEAN;
ALTER TABLE conversation_session ADD COLUMN risk_q3 BOOLEAN;
ALTER TABLE conversation_session ADD COLUMN risk_q4 BOOLEAN;
ALTER TABLE conversation_session ADD COLUMN risk_q5 BOOLEAN;

ALTER TABLE filing_record ADD COLUMN risk_q1 BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE filing_record ADD COLUMN risk_q2 BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE filing_record ADD COLUMN risk_q3 BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE filing_record ADD COLUMN risk_q4 BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE filing_record ADD COLUMN risk_q5 BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE filing_record ADD COLUMN risk_signal_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE filing_record ADD COLUMN risk_level VARCHAR(20) NOT NULL DEFAULT 'GENERAL';
ALTER TABLE filing_record ADD COLUMN risk_rule_version VARCHAR(20) NOT NULL DEFAULT 'V1';
ALTER TABLE filing_record ADD COLUMN oa_status VARCHAR(30) NOT NULL DEFAULT 'NOT_REQUIRED';
ALTER TABLE filing_record ADD COLUMN oa_process_instance_id VARCHAR(128);
ALTER TABLE filing_record ADD COLUMN oa_error_message VARCHAR(1000);

CREATE INDEX idx_filing_risk_level ON filing_record (risk_level);
CREATE INDEX idx_filing_oa_status ON filing_record (oa_status);
