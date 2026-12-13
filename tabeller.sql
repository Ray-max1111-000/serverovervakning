-- tabeller.sql: skapar tabellerna, vyn och en begränsad användare.
-- Docker kör filen automatiskt första gången databasen startar.
USE overvakning;
SET NAMES utf8mb4;  -- läs filen som UTF-8 så att å, ä och ö blir rätt

CREATE TABLE platser (
  plats_id INT AUTO_INCREMENT PRIMARY KEY,
  namn     VARCHAR(50) NOT NULL UNIQUE
);

-- One-to-Many: på en plats kan det stå många servrar.
CREATE TABLE servrar (
  server_id INT AUTO_INCREMENT PRIMARY KEY,
  namn      VARCHAR(50) NOT NULL UNIQUE,
  plats_id  INT NOT NULL,
  FOREIGN KEY (plats_id) REFERENCES platser(plats_id) ON DELETE RESTRICT
);

-- Det som kan mätas, till exempel temperatur i °C
CREATE TABLE mattyper (
  typ_id    INT AUTO_INCREMENT PRIMARY KEY,
  namn      VARCHAR(50) NOT NULL UNIQUE,
  enhet     VARCHAR(10) NOT NULL,
  larmgrans SMALLINT NOT NULL   -- högre värden än så här ger larm
);

-- Many-to-Many: en server mäter många typer, och en typ mäts på många servrar.
CREATE TABLE matningar (
  matning_id INT AUTO_INCREMENT PRIMARY KEY,
  server_id  INT NOT NULL,
  typ_id     INT NOT NULL,
  varde      DECIMAL(5,1) NOT NULL,   -- en decimal, t.ex. 45.8
  tid        DATETIME NOT NULL,
  INDEX (tid),                        -- gör det snabbare att sortera på tid
  FOREIGN KEY (server_id) REFERENCES servrar(server_id) ON DELETE CASCADE,
  FOREIGN KEY (typ_id)    REFERENCES mattyper(typ_id)   ON DELETE RESTRICT
);

-- Vy: slår ihop alla fyra tabeller och räknar ut om värdet är ett larm (1 eller 0).
CREATE VIEW matlista AS
SELECT m.matning_id, s.namn AS server, p.namn AS plats, t.namn AS typ,
       m.varde, t.enhet, m.varde > t.larmgrans AS larm, m.tid
FROM matningar m
JOIN servrar s  ON s.server_id = m.server_id
JOIN platser p  ON p.plats_id = s.plats_id
JOIN mattyper t ON t.typ_id = m.typ_id;

-- Säkerhet: webbsidan loggar in som 'webapp' och får bara göra det den behöver.
CREATE USER 'webapp'@'%' IDENTIFIED BY 'webapp123';
GRANT SELECT ON overvakning.matlista TO 'webapp'@'%';
GRANT SELECT, INSERT, DELETE ON overvakning.matningar TO 'webapp'@'%';
GRANT SELECT, UPDATE (larmgrans) ON overvakning.mattyper TO 'webapp'@'%';
