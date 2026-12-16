-- ESX characters plus two multijob tables: the example profile multijob_table and one with text grades and other names.
CREATE TABLE users (
    identifier VARCHAR(60) NOT NULL PRIMARY KEY,
    accounts LONGTEXT,
    inventory LONGTEXT,
    metadata LONGTEXT,
    job VARCHAR(20) DEFAULT 'unemployed',
    job_grade INT DEFAULT 0,
    firstname VARCHAR(16) DEFAULT '',
    lastname VARCHAR(16) DEFAULT '',
    dateofbirth VARCHAR(10) DEFAULT '',
    last_seen TIMESTAMP NULL DEFAULT NULL
);
CREATE TABLE jobs (name VARCHAR(50) NOT NULL PRIMARY KEY, label VARCHAR(50));
CREATE TABLE job_grades (id INT AUTO_INCREMENT PRIMARY KEY, job_name VARCHAR(50), grade INT NOT NULL, name VARCHAR(50) NOT NULL, label VARCHAR(50) NOT NULL);
CREATE TABLE multijob_employments (
    id INT AUTO_INCREMENT PRIMARY KEY,
    identifier VARCHAR(60) NOT NULL,
    job VARCHAR(50) NOT NULL,
    grade INT NOT NULL DEFAULT 0,
    suspended TINYINT NOT NULL DEFAULT 0,
    duty_seconds BIGINT NOT NULL DEFAULT 0,
    duty_count INT NOT NULL DEFAULT 0,
    hired_at TIMESTAMP NULL DEFAULT NULL,
    last_seen TIMESTAMP NULL DEFAULT NULL,
    UNIQUE KEY identifier_job (identifier, job)
);
CREATE TABLE other_multijob (identifier VARCHAR(60) NOT NULL, jobName VARCHAR(50) NOT NULL, jobGrade VARCHAR(64) NOT NULL, blocked VARCHAR(8));

INSERT INTO users (identifier, accounts, inventory, job, job_grade, firstname, lastname, last_seen) VALUES
    ('char1:aaaa1111', '{}', '[]', 'police', 2, 'Anna', 'Adler', '2026-11-30 20:15:00'),
    ('char2:aaaa1111', '{}', '[]', 'mechanic', 0, 'Bert', 'Adler', NULL),
    ('char1:bbbb2222', '{}', '[]', 'police', 1, 'Clara', 'Zander', NULL);
INSERT INTO jobs VALUES ('police', 'Polizei'), ('mechanic', 'Werkstatt');
INSERT INTO job_grades (job_name, grade, name, label) VALUES ('police', 1, 'officer', 'Officer'), ('police', 2, 'sergeant', 'Sergeant'), ('police', 3, 'lieutenant', 'Lieutenant');
INSERT INTO multijob_employments (identifier, job, grade, suspended, duty_seconds, duty_count, hired_at, last_seen) VALUES
    ('char1:aaaa1111', 'police', 2, 0, 7200, 3, '2026-10-01 12:00:00', '2026-11-30 20:00:00'),
    ('char1:aaaa1111', 'mechanic', 1, 1, 0, 0, NULL, NULL),
    ('char2:aaaa1111', 'police', 3, 0, 0, 0, NULL, NULL),
    ('char9:deleted0', 'police', 1, 0, 0, 0, NULL, NULL);
INSERT INTO other_multijob VALUES ('char2:aaaa1111', 'police', '3', 'blocked'), ('char1:bbbb2222', 'mechanic', 'x', 'free');
