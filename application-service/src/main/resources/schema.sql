CREATE TABLE IF NOT EXISTS applications (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    job_id BIGINT NOT NULL,
    candidate_email VARCHAR(320) NOT NULL,
    resume_url VARCHAR(2048) NOT NULL,
    status VARCHAR(30) NOT NULL,
    applied_at VARCHAR(40) NOT NULL,
    note VARCHAR(2000),
    INDEX idx_applications_candidate_email(candidate_email)
);
