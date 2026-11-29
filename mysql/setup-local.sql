CREATE DATABASE IF NOT EXISTS talentsync
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

CREATE USER IF NOT EXISTS 'talentsync'@'localhost'
    IDENTIFIED BY 'TalentSyncDb123!';

GRANT ALL PRIVILEGES ON talentsync.* TO 'talentsync'@'localhost';
FLUSH PRIVILEGES;
