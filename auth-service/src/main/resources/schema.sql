CREATE TABLE IF NOT EXISTS accounts (
    email VARCHAR(320) PRIMARY KEY,
    password_hash VARCHAR(100) NOT NULL,
    role VARCHAR(30) NOT NULL,
    created_at VARCHAR(40) NOT NULL
);
