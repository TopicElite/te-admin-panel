-- PlateScannerDbTest: plates in different spellings (case, spaces at the edges), embedded in JSON, in a column
-- without `plate` in its name (only found as a reference) and in a snapshot copy the scan leaves alone.
CREATE TABLE owned_vehicles (plate VARCHAR(12) NOT NULL PRIMARY KEY, owner VARCHAR(60), vehicle LONGTEXT, stored INT);
INSERT INTO owned_vehicles VALUES
    ('ab12cd', 'char1:aaaa1111', '{"model":1,"plate":"AB12CD","plateIndex":1}', 1),
    ('XY 99', 'char1:bbbb2222', '{"model":2,"plate":" XY 99 "}', 1),
    ('KING', 'char1:cccc3333', '{"model":3,"plate":"KING"}', 1);
CREATE TABLE vehicle_tuning (id INT NOT NULL PRIMARY KEY, plate VARCHAR(8), mods TEXT);
INSERT INTO vehicle_tuning VALUES
    (1, 'AB12CD', '{"plateIndex":1,"modPlateHolder":-1,"padding":"................"}'),
    (2, ' XY 99', '{"plateIndex":2,"padding":"......................"}'),
    (3, 'KING2', '{"plateIndex":3,"padding":"......................"}');
CREATE TABLE evidence_records (id INT NOT NULL PRIMARY KEY, target_ref VARCHAR(32), note VARCHAR(200));
INSERT INTO evidence_records VALUES (1, 'ab12cd', 'lastname King, seen near the car'), (2, 'KING', 'plate KING');
CREATE TABLE vehicle_tuning_backup (id INT NOT NULL PRIMARY KEY, plate VARCHAR(8));
INSERT INTO vehicle_tuning_backup VALUES (1, 'ab12cd');
