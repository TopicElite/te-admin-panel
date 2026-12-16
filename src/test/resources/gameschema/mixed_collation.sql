-- Qbox on MariaDB 11.5+: the recipe tables fix utf8mb4_unicode_ci, ox_inventory takes the database default
-- (uca1400_ai_ci there; utf8mb4_general_ci stands in for it on MariaDB 10.6). Comparing the two is refused.
CREATE TABLE players (
    id INT AUTO_INCREMENT PRIMARY KEY,
    citizenid VARCHAR(50) NOT NULL UNIQUE,
    cid INT,
    license VARCHAR(255) NOT NULL,
    name VARCHAR(255) NOT NULL,
    money TEXT NOT NULL,
    charinfo TEXT,
    job TEXT NOT NULL,
    inventory LONGTEXT,
    metadata LONGTEXT,
    last_updated TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
) DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;
CREATE TABLE users (userId INT AUTO_INCREMENT PRIMARY KEY, username VARCHAR(255), license VARCHAR(50)) DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;
CREATE TABLE player_vehicles (
    id INT AUTO_INCREMENT PRIMARY KEY,
    citizenid VARCHAR(50),
    vehicle VARCHAR(50),
    mods LONGTEXT,
    plate VARCHAR(15) NOT NULL,
    garage VARCHAR(50),
    fuel INT DEFAULT 100,
    engine FLOAT DEFAULT 1000,
    body FLOAT DEFAULT 1000,
    state INT DEFAULT 1,
    trunk LONGTEXT,
    glovebox LONGTEXT
) DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_general_ci;
CREATE TABLE ox_inventory (
    owner VARCHAR(60),
    name VARCHAR(100) NOT NULL,
    data LONGTEXT,
    lastupdated TIMESTAMP NULL DEFAULT NULL,
    UNIQUE KEY owner_name (owner, name)
) DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_general_ci;

INSERT INTO players (citizenid, cid, license, name, money, charinfo, job, inventory) VALUES
    ('QBX00001', 1, 'license:eeee5555', 'Erik', '{"cash":10,"bank":20}',
     '{"firstname":"Erik","lastname":"Engel","birthdate":"1990-01-01","phone":"5550001"}',
     '{"name":"unemployed","label":"Civilian","grade":{"name":"Freelancer","level":0}}', '[]');
INSERT INTO player_vehicles (citizenid, vehicle, mods, plate, garage, state) VALUES ('QBX00001', 'sultan', '{}', 'QB 900', 'pillbox', 1);
INSERT INTO ox_inventory (owner, name, data) VALUES
    ('QBX00001', 'locker_qbx', '[{"slot":1,"name":"water","count":1}]'),
    ('', 'police_qbx', '[]');
