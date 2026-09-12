CREATE TABLE processed_message (
    id BIGSERIAL PRIMARY KEY,
    message_id VARCHAR(255) NOT NULL,
    user_id VARCHAR(128) NOT NULL,
    received_at TIMESTAMP(6) NOT NULL,
    CONSTRAINT uk_processed_message_id UNIQUE (message_id)
);

CREATE INDEX idx_processed_message_received_at ON processed_message (received_at);
