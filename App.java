// App.java: mäter servern, sparar i databasen och visar resultatet på en webbsida.
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.File;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public class App {

    static final int PER_SIDA = 10;
    static final int MIN_SERVER = 1; // server_id för datorn som kör programmet

    // Kolumnnamn kan inte skickas som parameter (?).
    // Därför får användaren bara välja bland de här färdiga sorteringarna.
    static final Map<String, String> SORTERINGAR = Map.of(
            "nyast", "tid DESC, matning_id DESC",
            "hogst", "varde DESC, matning_id DESC",
            "lagst", "varde, matning_id DESC");

    // Programmet startar här
    public static void main(String[] args) throws IOException {
        // Mät automatiskt var femte minut
        Executors.newScheduledThreadPool(1).scheduleAtFixedRate(App::matAutomatiskt, 5, 5, TimeUnit.MINUTES);

        // Starta webbsidan. Tio trådar gör att flera kan använda sidan samtidigt.
        HttpServer server = HttpServer.create(new InetSocketAddress(5000), 0);
        server.setExecutor(Executors.newFixedThreadPool(10));
        server.createContext("/", App::hantera);
        server.start();
    }

    // Körs varje gång någon öppnar sidan (GET) eller trycker på en knapp som ändrar något (POST)
    static void hantera(HttpExchange http) throws IOException {
        try {
            if (http.getRequestMethod().equals("POST")) {
                String text = new String(http.getRequestBody().readNBytes(1000), StandardCharsets.UTF_8);
                Map<String, String> falt = lasFalt(text);

                switch (http.getRequestURI().getPath()) {
                    case "/mat" -> sparaMatning();
                    case "/larmgrans" -> andraLarmgrans(falt.get("id"), falt.get("grans"));
                    case "/radera" -> radera(falt.get("id"));
                }
                // Skicka tillbaka användaren till startsidan
                http.getResponseHeaders().set("Location", "/");
                http.sendResponseHeaders(303, -1);
            } else {
                svara(http, 200, byggSida(lasFalt(http.getRequestURI().getRawQuery())));
            }
        } catch (Exception fel) {
            System.out.println("Fel: " + fel);
            svara(http, 400, "Något gick fel. Gå tillbaka och försök igen.");
        }
        http.close();
    }

    static Connection anslut() throws SQLException {
        return DriverManager.getConnection("jdbc:mysql://db:3306/overvakning", "webapp", "webapp123");
    }

    // LÄGG TILL: läs av datorn och spara en rad för varje värde
    static void sparaMatning() throws Exception {
        String sql = "INSERT INTO matningar (server_id, typ_id, varde, tid) "
                   + "SELECT ?, typ_id, ?, NOW() FROM mattyper WHERE namn = ?";
        try (Connection db = anslut()) {
            PreparedStatement fraga = db.prepareStatement(sql);
            for (Map.Entry<String, Double> matning : lasAv().entrySet()) {
                fraga.setInt(1, MIN_SERVER);
                fraga.setDouble(2, matning.getValue());
                fraga.setString(3, matning.getKey());
                fraga.executeUpdate();
            }
        }
    }

    // ÄNDRA: ny larmgräns för en mättyp
    static void andraLarmgrans(String id, String grans) throws SQLException {
        int nyGrans = Integer.parseInt(grans);
        if (nyGrans < 0 || nyGrans > 200) {
            throw new IllegalArgumentException("Larmgränsen måste vara mellan 0 och 200");
        }
        try (Connection db = anslut()) {
            PreparedStatement fraga = db.prepareStatement("UPDATE mattyper SET larmgrans = ? WHERE typ_id = ?");
            fraga.setInt(1, nyGrans);
            fraga.setInt(2, Integer.parseInt(id));
            fraga.executeUpdate();
        }
    }

    // RADERA: ta bort en mätning
    static void radera(String id) throws SQLException {
        try (Connection db = anslut()) {
            PreparedStatement fraga = db.prepareStatement("DELETE FROM matningar WHERE matning_id = ?");
            fraga.setInt(1, Integer.parseInt(id));
            fraga.executeUpdate();
        }
    }

    // LÄS: hämta allt från databasen och fyll i index.html
    static String byggSida(Map<String, String> falt) throws Exception {
        String sok = falt.getOrDefault("sok", "");
        String sort = falt.getOrDefault("sort", "nyast");
        if (!SORTERINGAR.containsKey(sort)) sort = "nyast";
        int sida = Math.max(1, Integer.parseInt(falt.getOrDefault("sida", "1")));

        String matningar = "";
        String larmgranser = "";
        String rapport = "";
        int antal = 0;

        try (Connection db = anslut()) {
            // Mätningarna: sökning, sortering och paginering
            PreparedStatement fraga = db.prepareStatement(
                    "SELECT * FROM matlista WHERE server LIKE ? OR plats LIKE ? OR typ LIKE ? "
                  + "ORDER BY " + SORTERINGAR.get(sort) + " LIMIT ? OFFSET ?");
            fraga.setString(1, "%" + sok + "%");
            fraga.setString(2, "%" + sok + "%");
            fraga.setString(3, "%" + sok + "%");
            fraga.setInt(4, PER_SIDA);
            fraga.setInt(5, (sida - 1) * PER_SIDA);
            ResultSet rad = fraga.executeQuery();
            while (rad.next()) {
                antal++;
                String larm = rad.getBoolean("larm") ? "LARM" : "";
                matningar += "<tr class='" + larm + "'><td>" + rad.getString("tid")
                        + "</td><td>" + rad.getString("server")
                        + "</td><td>" + rad.getString("plats")
                        + "</td><td>" + rad.getString("typ")
                        + "</td><td>" + rad.getString("varde") + " " + rad.getString("enhet") + " <b>" + larm + "</b>"
                        + "</td><td><form method='post' action='/radera'>"
                        + "<button name='id' value='" + rad.getInt("matning_id") + "'>Radera</button></form></td></tr>";
            }

            // Larmgränserna: ett litet formulär för varje mättyp
            rad = db.prepareStatement("SELECT typ_id, namn, enhet, larmgrans FROM mattyper ORDER BY typ_id").executeQuery();
            while (rad.next()) {
                larmgranser += "<form method='post' action='/larmgrans'><label>" + rad.getString("namn")
                        + " <input type='number' name='grans' min='0' max='200' required value='" + rad.getInt("larmgrans") + "'> "
                        + rad.getString("enhet") + "</label> <button name='id' value='" + rad.getInt("typ_id") + "'>Spara</button></form>";
            }

            // Rapporten: GROUP BY med MIN, AVG och MAX
            rad = db.prepareStatement(
                    "SELECT server, typ, enhet, MIN(varde) AS lagst, ROUND(AVG(varde), 1) AS medel, MAX(varde) AS hogst "
                  + "FROM matlista GROUP BY server, typ, enhet ORDER BY server, typ").executeQuery();
            while (rad.next()) {
                String enhet = " " + rad.getString("enhet");
                rapport += "<tr><td>" + rad.getString("server") + "</td><td>" + rad.getString("typ")
                        + "</td><td>" + rad.getString("lagst") + enhet
                        + "</td><td>" + rad.getString("medel") + enhet
                        + "</td><td>" + rad.getString("hogst") + enhet + "</td></tr>";
            }
        }

        if (antal == 0) matningar = "<tr><td colspan='6'>Inga träffar.</td></tr>";

        // Länkar till förra och nästa sida
        String lank = "<a href='?sok=" + URLEncoder.encode(sok, StandardCharsets.UTF_8) + "&sort=" + sort + "&sida=";
        String sidor = "Sida " + sida;
        if (sida > 1) sidor = lank + (sida - 1) + "'>Förra</a> " + sidor;
        if (antal == PER_SIDA) sidor += " " + lank + (sida + 1) + "'>Nästa</a>";

        return Files.readString(Path.of("index.html"))
                .replace("{{matningar}}", matningar)
                .replace("{{larmgranser}}", larmgranser)
                .replace("{{rapport}}", rapport)
                .replace("{{sidor}}", sidor)
                .replace("value=\"" + sort + "\"", "value=\"" + sort + "\" selected")
                .replace("{{sok}}", saker(sok));
    }

    // Läser av datorn. Linux visar minne och temperatur som vanliga textfiler.
    static Map<String, Double> lasAv() throws IOException {
        Map<String, Double> varden = new HashMap<>();

        // Processor: belastning senaste minuten delat med antal kärnor
        double belastning = Double.parseDouble(Files.readString(Path.of("/proc/loadavg")).split(" ")[0]);
        varden.put("Processor", belastning / Runtime.getRuntime().availableProcessors() * 100);

        // Minne: rad 1 i filen är totalt minne och rad 3 är ledigt minne
        String[] rader = Files.readString(Path.of("/proc/meminfo")).split("\n");
        double totalt = Double.parseDouble(rader[0].replaceAll("[^0-9]", ""));
        double ledigt = Double.parseDouble(rader[2].replaceAll("[^0-9]", ""));
        varden.put("Minne", (totalt - ledigt) / totalt * 100);

        // Disk: hur stor del som är använd
        File disk = new File("/");
        varden.put("Disk", 100.0 * (disk.getTotalSpace() - disk.getFreeSpace()) / disk.getTotalSpace());

        // Temperatur: filen innehåller tusendels grader, 45750 betyder 45.75 °C.
        // Alla datorer har ingen temperaturgivare.
        Path temperatur = Path.of("/sys/class/thermal/thermal_zone0/temp");
        if (Files.exists(temperatur)) {
            varden.put("Temperatur", Double.parseDouble(Files.readString(temperatur).trim()) / 1000);
        }
        return varden;
    }

    // Felet fångas här, annars skulle de automatiska mätningarna sluta vid första felet
    static void matAutomatiskt() {
        try {
            sparaMatning();
        } catch (Exception fel) {
            System.out.println("Kunde inte mäta: " + fel);
        }
    }

    // Gör om "sok=disk&sida=2" till en Map: sok -> disk, sida -> 2
    static Map<String, String> lasFalt(String text) {
        Map<String, String> falt = new HashMap<>();
        if (text == null) return falt;
        for (String del : text.split("&")) {
            String[] par = del.split("=", 2);
            if (par.length == 2) falt.put(par[0], URLDecoder.decode(par[1], StandardCharsets.UTF_8));
        }
        return falt;
    }

    // Gör text från användaren säker att visa, så att den inte kan bli HTML-kod
    static String saker(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    static void svara(HttpExchange http, int status, String html) throws IOException {
        byte[] svar = html.getBytes(StandardCharsets.UTF_8);
        http.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
        http.sendResponseHeaders(status, svar.length);
        http.getResponseBody().write(svar);
    }
}
