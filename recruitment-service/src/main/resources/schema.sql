CREATE TABLE IF NOT EXISTS recruitment_pipelines (
    application_id BIGINT PRIMARY KEY,
    job_id BIGINT NOT NULL,
    candidate_email VARCHAR(320) NOT NULL,
    status VARCHAR(30) NOT NULL,
    created_at VARCHAR(40) NOT NULL,
    updated_at VARCHAR(40) NOT NULL,
    INDEX idx_recruitment_candidate_email(candidate_email)
);

CREATE TABLE IF NOT EXISTS recruitment_stage_events (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    application_id BIGINT NOT NULL,
    status VARCHAR(30) NOT NULL,
    note VARCHAR(2000) NOT NULL,
    changed_at VARCHAR(40) NOT NULL,
    CONSTRAINT fk_stage_event_pipeline FOREIGN KEY (application_id)
        REFERENCES recruitment_pipelines(application_id) ON DELETE CASCADE
);
