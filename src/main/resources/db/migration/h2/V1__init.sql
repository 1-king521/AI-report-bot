CREATE TABLE conversation_session (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id VARCHAR(128) NOT NULL,
    conversation_id VARCHAR(255),
    state VARCHAR(40) NOT NULL,
    ai_tool VARCHAR(255),
    purpose VARCHAR(2000),
    draft_id VARCHAR(64) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    updated_at TIMESTAMP(6) NOT NULL,
    CONSTRAINT uk_conversation_session_user UNIQUE (user_id),
    CONSTRAINT uk_conversation_session_draft UNIQUE (draft_id)
);

CREATE TABLE filing_record (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    filing_no VARCHAR(64) NOT NULL,
    reporter_id VARCHAR(128) NOT NULL,
    reporter_name VARCHAR(255) NOT NULL,
    dept_id BIGINT,
    dept_name VARCHAR(255),
    ai_tool VARCHAR(255) NOT NULL,
    purpose VARCHAR(2000) NOT NULL,
    filing_time TIMESTAMP(6) NOT NULL,
    notify_status VARCHAR(40) NOT NULL,
    CONSTRAINT uk_filing_record_no UNIQUE (filing_no)
);

CREATE INDEX idx_filing_time ON filing_record (filing_time);
CREATE INDEX idx_filing_reporter ON filing_record (reporter_name);
CREATE INDEX idx_filing_dept ON filing_record (dept_name);
CREATE INDEX idx_filing_notify_status ON filing_record (notify_status);

CREATE TABLE notification_record (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    filing_id BIGINT NOT NULL,
    receiver_id VARCHAR(128) NOT NULL,
    receiver_name VARCHAR(255) NOT NULL,
    status VARCHAR(40) NOT NULL,
    error_message VARCHAR(1000),
    retry_count INT NOT NULL DEFAULT 0,
    sent_time TIMESTAMP(6),
    created_at TIMESTAMP(6) NOT NULL,
    CONSTRAINT fk_notification_filing FOREIGN KEY (filing_id) REFERENCES filing_record (id)
);

CREATE INDEX idx_notification_filing ON notification_record (filing_id);
CREATE INDEX idx_notification_status ON notification_record (status);

