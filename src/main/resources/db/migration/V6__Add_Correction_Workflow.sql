ALTER TABLE historical_events ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE population_records ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

CREATE TABLE village_corrections (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    village_id BIGINT NOT NULL,
    target_id BIGINT NOT NULL,
    target_version BIGINT NOT NULL,
    target_label VARCHAR(255) NOT NULL,
    field VARCHAR(32) NOT NULL,
    previous_value INT,
    proposed_value INT NOT NULL,
    evidence_url VARCHAR(500) NOT NULL,
    submitted_by VARCHAR(100) NOT NULL,
    submitted_at DATETIME(6) NOT NULL,
    status VARCHAR(16) NOT NULL,
    reviewed_by VARCHAR(100),
    reviewed_at DATETIME(6),
    review_note VARCHAR(500),
    version BIGINT NOT NULL DEFAULT 0
);

CREATE INDEX idx_corrections_user_id ON village_corrections(submitted_by, id);
CREATE INDEX idx_corrections_status_id ON village_corrections(status, id);
