-- QBCore mini schema (qb-core/qbcore.sql and qb-vehicleshop, trimmed).
CREATE TABLE players (
    id INT AUTO_INCREMENT PRIMARY KEY,
    citizenid VARCHAR(50) NOT NULL UNIQUE,
    cid INT,
    license VARCHAR(255) NOT NULL,
    name VARCHAR(255) NOT NULL,
    money TEXT NOT NULL,
    charinfo TEXT,
    job TEXT NOT NULL,
    gang TEXT,
    inventory LONGTEXT,
    metadata LONGTEXT,
    last_updated TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE player_vehicles (
    id INT AUTO_INCREMENT PRIMARY KEY,
    license VARCHAR(50),
    citizenid VARCHAR(50),
    vehicle VARCHAR(50),
    hash VARCHAR(50),
    mods LONGTEXT,
    plate VARCHAR(15) NOT NULL,
    garage VARCHAR(50),
    fuel INT DEFAULT 100,
    engine FLOAT DEFAULT 1000,
    body FLOAT DEFAULT 1000,
    state INT DEFAULT 1
);

INSERT INTO players (citizenid, cid, license, name, money, charinfo, job, inventory, metadata) VALUES
    ('ABC12345', 1, 'license:cccc3333', 'Dora',
     '{"cash":500,"bank":4200,"crypto":0}',
     '{"firstname":"Dora","lastname":"Decker","birthdate":"1995-04-04","phone":"5559876"}',
     '{"name":"police","label":"Police","grade":{"name":"Officer","level":1}}', '[]',
     '{"isdead":false,"inlaststand":true,"armor":20}');
INSERT INTO player_vehicles (license, citizenid, vehicle, mods, plate, garage, state) VALUES
    ('license:cccc3333', 'ABC12345', 'adder', '{"plate":"QB 777"}', 'QB 777', 'pillboxgarage', 1);

-- qb-inventory 2.x: stashes, trunks and gloveboxes (profile qb_inventory)
CREATE TABLE inventories (
    id INT AUTO_INCREMENT,
    identifier VARCHAR(50) NOT NULL PRIMARY KEY,
    items LONGTEXT DEFAULT ('[]'),
    KEY id (id)
);
INSERT INTO inventories (identifier, items) VALUES
    ('police_evidence', '[{"name":"bread","amount":3,"slot":1,"info":[],"type":"item"}]'),
    ('trunk-QB 777', '[{"name":"water","amount":2,"slot":1,"info":[],"type":"item"}]');

-- qbx_core (Qbox): every job and gang of a character, the active job stays in players.job
CREATE TABLE player_groups (
    citizenid VARCHAR(50) NOT NULL,
    `group` VARCHAR(50) NOT NULL,
    type VARCHAR(50) NOT NULL,
    grade TINYINT NOT NULL,
    PRIMARY KEY (citizenid, type, `group`)
);
INSERT INTO player_groups (citizenid, `group`, type, grade) VALUES
    ('ABC12345', 'police', 'job', 1),
    ('ABC12345', 'taxi', 'job', 0),
    ('ABC12345', 'ballas', 'gang', 2);
