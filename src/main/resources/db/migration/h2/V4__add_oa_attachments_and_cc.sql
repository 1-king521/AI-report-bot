CREATE TABLE attachment_draft (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id VARCHAR(128) NOT NULL,
    filing_id BIGINT,
    file_name VARCHAR(500) NOT NULL,
    download_code VARCHAR(500),
    media_id VARCHAR(500),
    file_type VARCHAR(200),
    file_size BIGINT,
    oa_file_id VARCHAR(500),
    space_id VARCHAR(500),
    status VARCHAR(30) NOT NULL,
    error_message VARCHAR(1000),
    created_at TIMESTAMP(6) NOT NULL
);
CREATE INDEX idx_attachment_draft_user ON attachment_draft (user_id, filing_id);
CREATE INDEX idx_attachment_draft_filing ON attachment_draft (filing_id);
