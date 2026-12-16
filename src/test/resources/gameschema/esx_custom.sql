-- ESX with a multicharacter script that writes "Char<slot>-<license>" and keeps slots in zsx_multicharacter_slots.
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
INSERT INTO jobs VALUES ('unemployed', 'Arbeitslos');
INSERT INTO job_grades (job_name, grade, name, label) VALUES ('unemployed', 0, 'none', 'Keiner');
CREATE TABLE zsx_multicharacter_slots (identifier VARCHAR(60) NOT NULL PRIMARY KEY, amount INT NOT NULL);
INSERT INTO users (identifier, accounts, inventory, firstname, lastname, dateofbirth) VALUES
    ('Char1-eeee5555eeee5555eeee5555eeee5555eeee5555', '{"bank":1,"money":2,"black_money":0}', '[]', 'Frida', 'Fuchs', '01/01/1990'),
    ('Char2-eeee5555eeee5555eeee5555eeee5555eeee5555', '{"bank":1,"money":2,"black_money":0}', '[]', 'Gero', 'Fuchs', '02/02/1992');
