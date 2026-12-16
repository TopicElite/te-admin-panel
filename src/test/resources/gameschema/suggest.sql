-- GameReferenceSuggestDbTest: phone numbers in tables early and late in the alphabet, a snapshot copy and a
-- foreign key with ON UPDATE CASCADE, and names with `-` and `#` (SqlIdentifier).
CREATE TABLE phone_phones (id VARCHAR(100) NOT NULL PRIMARY KEY, owner_id VARCHAR(100) NOT NULL, phone_number VARCHAR(15) NOT NULL UNIQUE);
INSERT INTO phone_phones VALUES ('p1', 'char1:aaaa1111', '5551234'), ('p2', 'char1:bbbb2222', '5555678');
CREATE TABLE aaa_contacts (id INT NOT NULL PRIMARY KEY, contact_number VARCHAR(15));
INSERT INTO aaa_contacts VALUES (1, '999');
CREATE TABLE mmm_messages (
    id INT NOT NULL PRIMARY KEY,
    sender_number VARCHAR(15),
    CONSTRAINT fk_mmm_sender FOREIGN KEY (sender_number) REFERENCES phone_phones (phone_number) ON UPDATE CASCADE ON DELETE CASCADE
);
INSERT INTO mmm_messages VALUES (1, '5551234');
CREATE TABLE zzz_calls (id INT NOT NULL PRIMARY KEY, caller_number VARCHAR(15), callee_number VARCHAR(15));
INSERT INTO zzz_calls VALUES (1, '5551234', '5555678'), (2, '5555678', '111');
CREATE TABLE zzz_calls_backup (id INT NOT NULL PRIMARY KEY, caller_number VARCHAR(15));
INSERT INTO zzz_calls_backup VALUES (1, '5551234');
CREATE TABLE `zerio-bossmenu-transactions` (`#` INT NOT NULL PRIMARY KEY, target_number VARCHAR(15));
INSERT INTO `zerio-bossmenu-transactions` VALUES (1, '5555678'), (2, '000');
