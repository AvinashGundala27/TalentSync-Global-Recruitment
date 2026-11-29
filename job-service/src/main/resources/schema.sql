CREATE TABLE IF NOT EXISTS jobs (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    title VARCHAR(255) NOT NULL,
    department VARCHAR(120) NOT NULL,
    location VARCHAR(255) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    skills VARCHAR(1000) NOT NULL,
    status VARCHAR(30) NOT NULL,
    created_at VARCHAR(40) NOT NULL,
    INDEX idx_jobs_status(status),
    INDEX idx_jobs_department(department)
);
