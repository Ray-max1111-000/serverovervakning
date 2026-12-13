# Serverövervakning

## 1. Applikationen
Ett system som övervakar servrar. Programmet mäter temperatur, processor, minne och disk på datorn
som det körs på och sparar värdena i en databas. Ett värde som är högre än larmgränsen visas som larm.

På webbsidan kan man mäta servern, söka, sortera, bläddra, radera mätningar, ändra larmgränser och
se en rapport med lägsta, medel och högsta värde.

Databasen behöver hantera servrar, platser där de står, typer av mätvärden och själva mätningarna.

"Min server" får riktiga mätningar. Webbserver, Filserver och Skolserver är påhittade testdata.

## 2. ER-diagram

```mermaid
erDiagram
    platser  ||--o{ servrar : "har"
    servrar  ||--o{ matningar : "mäts i"
    mattyper ||--o{ matningar : "används i"

    platser {
        INT plats_id PK
        VARCHAR namn UK
    }
    servrar {
        INT server_id PK
        VARCHAR namn UK
        INT plats_id FK
    }
    mattyper {
        INT typ_id PK
        VARCHAR namn UK
        VARCHAR enhet
        SMALLINT larmgrans
    }
    matningar {
        INT matning_id PK
        INT server_id FK
        INT typ_id FK
        DECIMAL varde
        DATETIME tid
    }
```

- **One-to-Many:** på en plats kan det stå många servrar (`platser` → `servrar`).
- **Many-to-Many:** en server mäter många typer, och en typ mäts på många servrar
  (`servrar` ↔ `mattyper` via `matningar`).

## 3. Filer
| Fil | Vad den gör |
|---|---|
| `tabeller.sql` | Skapar tabeller, nycklar, vyn `matlista` och användaren `webapp` |
| `testdata.sql` | Påhittade testdata (3 platser, 4 servrar, 4 mättyper, 108 mätningar) |
| `fragor.sql` | Exempel på alla typer av SQL-frågor i uppgiften |
| `App.java` | Programmet i Java som mäter servern, kör SQL-frågorna och visar webbsidan |
| `index.html` | Hur webbsidan ser ut |
| `docker-compose.yml` | Startar MySQL och webbsidan |

## 4. Testa projektet
Det enda som behövs är Docker, och DBeaver för att titta i databasen.

### Steg 1: Starta
```bash
git clone https://github.com/Ray-max1111-000/serverovervakning.git
cd serverovervakning
docker compose up -d
```
Första gången tar det några minuter, eftersom Docker laddar ner MySQL och Java.

### Steg 2: Öppna webbsidan
Gå till http://localhost:8080 och tryck på **Mät servern nu**. Då mäts den här datorn.
Temperatur mäts bara om Docker kommer åt en givare, till exempel på en Raspberry Pi.

### Steg 3: Anslut med DBeaver
Välj **Ny databasanslutning → MySQL** och fyll i:

| Fält | Värde |
|---|---|
| Server Host | `localhost` |
| Port | `3307` |
| Database | `overvakning` |
| Username | `root` |
| Password | `rootpass` |

Porten är 3307 och inte 3306, så att den inte krockar med en MySQL som redan finns på datorn.

Om det står *"Public Key Retrieval is not allowed"*: öppna **Driver properties** och sätt
`allowPublicKeyRetrieval` till `true`.

### Steg 4: Prova i DBeaver
- **Se ER-diagrammet:** dubbelklicka på databasen `overvakning` och välj fliken **ER Diagram**.
- **Köra exempelfrågorna:** öppna en SQL-editor, klistra in innehållet i `fragor.sql` och kör hela
  skriptet med **Alt+X**. Enskilda frågor körs med **Ctrl+Enter**.
- **Se att webbsidan och databasen hör ihop:** tryck på **Mät servern nu** på webbsidan och kör sedan:
  ```sql
  SELECT * FROM matlista ORDER BY tid DESC;
  ```

### Utan DBeaver
Exempelfrågorna går också att köra i en terminal (inte PowerShell):
```bash
docker compose exec -T db mysql -uroot -prootpass --default-character-set=utf8mb4 -t overvakning < fragor.sql
```

### Stoppa
Det här raderar databasen. Nästa start ger nya testdata.
```bash
docker compose down -v
```

## 5. Designval
- **Fyra tabeller**, en per sak, så att samma information inte sparas flera gånger. Enheten och
  larmgränsen står till exempel bara en gång per mättyp, inte på varje mätning.
- **En rad per mätvärde.** En ny sorts mätning blir en ny rad i `mattyper`. Tabellerna behöver inte
  ändras, men `App.java` måste också få veta hur värdet läses av.
- **`DECIMAL(5,1)` för värdet** sparar exakt en decimal, vilket räcker för grader och procent.
- **`DATETIME` för tiden** så att det går att sortera på både datum och klockslag.
- **Index på `tid`** eftersom sidan oftast visar de nyaste mätningarna och tabellen växer hela tiden.
- **Vyn `matlista`** innehåller JOIN mellan alla fyra tabeller och räknar ut om värdet är ett larm.
  Larmet sparas inte, så det stämmer alltid med den larmgräns som gäller just nu.
- **Java utan ramverk.** Webbservern `HttpServer` och databaskopplingen JDBC ingår i Java. Det enda som
  hämtas utifrån är MySQL-drivrutinen.
- **Processor** är belastningen under senaste minuten delat med antalet kärnor. Den kan bli över
  100 % om datorn har mer att göra än den hinner med.

## 6. Säkerhet
- **Behörigheter:** webbsidan loggar in som `webapp`. Den kan läsa, lägga till och radera mätningar
  och ändra larmgränsen, men inte ändra servrar eller ta bort tabeller.
- **SQL-injektion:** allt användaren skriver skickas som parametrar (`?` i en `PreparedStatement`) och blir aldrig SQL-kod.
  Kolumnnamn går inte att skicka som parameter, så sorteringen väljs från en fast lista i `App.java`.
- **Referensintegritet:** en mätning måste höra till en server och en mättyp som finns. Raderas en
  server försvinner dess mätningar (`ON DELETE CASCADE`). En plats eller mättyp som används kan inte
  raderas (`ON DELETE RESTRICT`).
- **Begränsningar:** sidan har ingen inloggning, så alla som når den kan radera mätningar och ändra
  larmgränser. Lösenorden står i filerna för att det är ett skolprojekt. I ett riktigt system skulle
  de ligga utanför koden.

## 7. Checklista
| # | Krav | Var |
|---|---|---|
| 1 | Beskriva applikationen | Avsnitt 1 |
| 2 | ER-diagram | Avsnitt 2 |
| 3 | Tabeller, datatyper, primär- och främmande nycklar | `tabeller.sql` |
| 4 | One-to-Many och Many-to-Many | `tabeller.sql`, avsnitt 2 |
| 5 | Realistiska testdata | `testdata.sql` |
| 6 | Lägga till, läsa, uppdatera, radera | `fragor.sql` 1–4, `App.java` |
| 7 | WHERE, LIKE, sortering, paginering | `fragor.sql` 5, `byggSida()` i `App.java` |
| 8 | JOIN | `fragor.sql` 6, vyn i `tabeller.sql` |
| 9 | Rapport med GROUP BY och aggregatfunktion | `fragor.sql` 7, rapporten på sidan |
| 10 | VIEW | `matlista` i `tabeller.sql` |
| 11 | Ansluta från Java och köra SQL | `App.java` |
| 12 | Parametriserade frågor | `App.java` |
| 13 | Säkerhet | Avsnitt 6 |
| 14 | Designval | Avsnitt 5 |
