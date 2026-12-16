-- ESX Legacy mini schema (es_extended legacy.sql, trimmed) plus ox_inventory, lb-phone and te_garage columns.
CREATE TABLE users (
    identifier VARCHAR(60) NOT NULL PRIMARY KEY,
    accounts LONGTEXT,
    `group` VARCHAR(50) DEFAULT 'user',
    inventory LONGTEXT,
    metadata LONGTEXT,
    job VARCHAR(20) DEFAULT 'unemployed',
    job_grade INT DEFAULT 0,
    firstname VARCHAR(16) DEFAULT '',
    lastname VARCHAR(16) DEFAULT '',
    dateofbirth VARCHAR(10) DEFAULT '',
    phone_number VARCHAR(20),
    last_seen TIMESTAMP NULL DEFAULT NULL,
    immigrated TINYINT NOT NULL DEFAULT 0
);
CREATE TABLE jobs (name VARCHAR(50) NOT NULL PRIMARY KEY, label VARCHAR(50));
CREATE TABLE job_grades (
    id INT AUTO_INCREMENT PRIMARY KEY,
    job_name VARCHAR(50),
    grade INT NOT NULL,
    name VARCHAR(50) NOT NULL,
    label VARCHAR(50) NOT NULL
);
CREATE TABLE owned_vehicles (
    owner VARCHAR(46),
    plate VARCHAR(12) NOT NULL PRIMARY KEY,
    vehicle LONGTEXT,
    type VARCHAR(20) NOT NULL DEFAULT 'car',
    stored TINYINT NOT NULL DEFAULT 0,
    parking VARCHAR(60),
    model_name VARCHAR(60),
    vehiclename VARCHAR(60),
    garage_id VARCHAR(60),
    glovebox LONGTEXT,
    trunk LONGTEXT
);
-- esx_vehicleshop: spawn names of the vehicles on sale; names the model hashes of owned_vehicles.vehicle
CREATE TABLE vehicles (name VARCHAR(60) NOT NULL, model VARCHAR(60) NOT NULL PRIMARY KEY, price INT NOT NULL, category VARCHAR(60));
CREATE TABLE impound_records (plate VARCHAR(8) NOT NULL, reason VARCHAR(255), release_at DATETIME NULL, permanent TINYINT DEFAULT 0, fee INT);
CREATE TABLE vehicle_parking (id INT AUTO_INCREMENT PRIMARY KEY, plate VARCHAR(12), tuning LONGTEXT);
CREATE TABLE ox_inventory (owner VARCHAR(60), name VARCHAR(100) NOT NULL, data LONGTEXT, lastupdated TIMESTAMP NULL DEFAULT NULL, UNIQUE KEY owner_name (owner, name));
-- esx_multicharacter: slots per license hash (without "license:")
CREATE TABLE multicharacter_slots (identifier VARCHAR(60) NOT NULL PRIMARY KEY, slots INT NOT NULL);
INSERT INTO multicharacter_slots VALUES ('aaaa1111', 3);
CREATE TABLE phone_phones (id VARCHAR(100) NOT NULL PRIMARY KEY, owner_id VARCHAR(100) NOT NULL, phone_number VARCHAR(15) NOT NULL UNIQUE);

INSERT INTO users (identifier, accounts, inventory, job, job_grade, firstname, lastname, dateofbirth, last_seen, immigrated) VALUES
    ('char1:aaaa1111', '{"bank":5000,"money":250,"black_money":0}', '[]', 'police', 2, 'Anna', 'Adler', '01/02/1990', '2026-11-30 20:15:00', 1),
    ('char2:aaaa1111', '{"bank":10,"money":0,"black_money":7}', '[]', 'unemployed', 0, 'Bert', 'Adler', '15.07.1985', NULL, 0),
    ('char1:bbbb2222', '{"bank":0,"money":0,"black_money":0}', '[]', 'mechanic', 0, 'Clara', 'Zander', '03/03/2000', '2026-12-01 08:00:00', 0);
INSERT INTO jobs VALUES ('police', 'Polizei'), ('unemployed', 'Arbeitslos'), ('mechanic', 'Werkstatt');
INSERT INTO job_grades (job_name, grade, name, label) VALUES ('police', 2, 'sergeant', 'Sergeant'), ('unemployed', 0, 'none', 'Keiner'), ('mechanic', 0, 'trainee', 'Azubi');
INSERT INTO owned_vehicles (owner, plate, vehicle, type, stored, model_name, vehiclename, garage_id) VALUES
    ('char1:aaaa1111', 'AB 123', '{"plate":"AB 123","model":970598228}', 'car', 1, 'sultan', NULL, 'legion'),
    ('char1:aaaa1111', 'OLD 1', '{"plate":"OLD 1","model":-344943009}', 'car', 2, '', 'blista', 'pound'),
    ('job:police', 'POL 1', '{"plate":"POL 1","model":2046537925}', 'car', 0, 'police', NULL, NULL);
INSERT INTO vehicles VALUES ('Blista', 'blista', 8000, 'compacts'), ('Sultan', 'SULTAN', 15000, 'sports');
INSERT INTO impound_records VALUES ('OLD 1', 'Falschparken', '2026-12-05 12:00:00', 0, 500);
INSERT INTO phone_phones VALUES ('p1', 'char1:aaaa1111', '5551234');
INSERT INTO ox_inventory (owner, name, data, lastupdated) VALUES
    ('char1:aaaa1111', 'locker_1', '[{"slot":1,"name":"bread","count":2},{"slot":2,"name":"water","count":1}]', '2026-11-30 21:00:00'),
    ('', 'police_stash', '[{"slot":3,"name":"bread","count":5}]', NULL),
    (NULL, 'job_stash', '[]', NULL),
    ('true', 'police_stash', '[]', NULL);

-- es_extended item definitions (entity item)
CREATE TABLE items (name VARCHAR(50) NOT NULL PRIMARY KEY, label VARCHAR(50) NOT NULL, weight INT NOT NULL DEFAULT 1);
INSERT INTO items (name, label) VALUES ('bread', 'Brot'), ('water', 'Wasser');
