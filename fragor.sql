-- fragor.sql: exempel på SQL-frågor till uppgiften.
-- Kör med: docker compose exec -T db mysql -uroot -prootpass --default-character-set=utf8mb4 -t overvakning < fragor.sql

-- 1) LÄGG TILL en server och en mätning
INSERT INTO servrar (namn, plats_id) VALUES ('Testserver', 2);
INSERT INTO matningar (server_id, typ_id, varde, tid) VALUES (LAST_INSERT_ID(), 1, 99.9, NOW());

-- 2) LÄS mätningen
SELECT * FROM matlista WHERE server = 'Testserver';

-- 3) UPPDATERA: flytta servern till en annan plats
UPDATE servrar SET plats_id = 3 WHERE namn = 'Testserver';
SELECT * FROM matlista WHERE server = 'Testserver';

-- 4) RADERA servern (dess mätningar försvinner också, ON DELETE CASCADE)
DELETE FROM servrar WHERE namn = 'Testserver';

-- 5) SÖK med WHERE och LIKE, sortering och paginering
SELECT server, typ, varde, tid FROM matlista
WHERE server LIKE '%skol%'
ORDER BY varde DESC
LIMIT 5 OFFSET 0;   -- sida 1, OFFSET 5 ger sida 2

-- 6) JOIN: de varmaste temperaturerna och var servern står
SELECT s.namn AS server, p.namn AS plats, m.varde, m.tid
FROM matningar m
JOIN servrar s  ON s.server_id = m.server_id
JOIN platser p  ON p.plats_id = s.plats_id
JOIN mattyper t ON t.typ_id = m.typ_id
WHERE t.namn = 'Temperatur'
ORDER BY m.varde DESC
LIMIT 5;

-- 7) RAPPORT med GROUP BY: lägsta, medel och högsta värde per server och typ
SELECT server, typ, MIN(varde) AS lagst, ROUND(AVG(varde), 1) AS medel, MAX(varde) AS hogst
FROM matlista
GROUP BY server, typ
ORDER BY server, typ;

-- 8) VY: alla larm
SELECT server, typ, varde, enhet, tid FROM matlista WHERE larm = 1 ORDER BY tid DESC;
