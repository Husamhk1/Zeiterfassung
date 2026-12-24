package timesheet.web;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Testet die REST-API von außen, inkl. Anmeldung und Rechten, mit eigener temporärer Datenbank. */
@SpringBootTest
@AutoConfigureMockMvc
class ApiTest {

    private static final String ADMIN_CODE = "test-admin-code";

    @TempDir
    static Path tempDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("zeiterfassung.db", () -> tempDir.resolve("api-test.db").toString());
        registry.add("zeiterfassung.admin-code", () -> ADMIN_CODE);
    }

    @Autowired
    private MockMvc mvc;

    /** Ein Admin und zwei Mitarbeiter, pro Test neu (eindeutige E-Mails, weil sich alle Tests eine DB teilen). */
    private Account admin;
    private Account anna;
    private Account ben;
    private int projectId;

    private record Account(String token, int employeeId) {
    }

    @BeforeEach
    void setUp() throws Exception {
        admin = register("Chef", ADMIN_CODE);
        anna = register("Anna", null);
        ben = register("Ben", null);
        String body = mvc.perform(as(admin, post("/api/projects")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"projectNumber\":\"" + unique("P") + "\",\"projectName\":\"Website\",\"kundeName\":\"Hoffmann AG\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        projectId = JsonPath.read(body, "$.id");
    }

    private static String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID();
    }

    private Account register(String name, String adminCode) throws Exception {
        String json = "{\"firstName\":\"" + name + "\",\"lastName\":\"Test\",\"email\":\"" + unique(name) + "@example.com\","
                + "\"password\":\"passwort123\"" + (adminCode == null ? "" : ",\"adminCode\":\"" + adminCode + "\"") + "}";
        String body = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return new Account(JsonPath.read(body, "$.token"), JsonPath.read(body, "$.user.employee.id"));
    }

    private static MockHttpServletRequestBuilder as(Account a, MockHttpServletRequestBuilder req) {
        return req.header("Authorization", "Bearer " + a.token());
    }

    private String booking(int employeeId) {
        return "{\"employeeId\":" + employeeId + ",\"projectId\":" + projectId + ",\"date\":\"2026-12-15\","
                + "\"startTime\":\"08:00\",\"endTime\":\"17:00\",\"breakMinutes\":60,\"comment\":\"Konzept\"}";
    }

    private int book(Account who, int employeeId) throws Exception {
        String body = mvc.perform(as(who, post("/api/time-records")).contentType(MediaType.APPLICATION_JSON)
                        .content(booking(employeeId)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private void bookOn(Account who, int project, String date, String start, String end) throws Exception {
        mvc.perform(as(who, post("/api/time-records")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"employeeId\":" + who.employeeId() + ",\"projectId\":" + project + ",\"date\":\"" + date
                                + "\",\"startTime\":\"" + start + "\",\"endTime\":\"" + end + "\",\"breakMinutes\":0}"))
                .andExpect(status().isCreated());
    }

    // ---------- Anmeldung ----------

    @Test
    void ohneAnmeldungGibt401() throws Exception {
        mvc.perform(get("/api/time-records")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/employees").header("Authorization", "Bearer falsch")).andExpect(status().isUnauthorized());
    }

    @Test
    void rollenNachRegistrierung() throws Exception {
        mvc.perform(as(admin, get("/api/auth/me"))).andExpect(jsonPath("$.role", is("ADMIN")));
        mvc.perform(as(anna, get("/api/auth/me"))).andExpect(jsonPath("$.role", is("EMPLOYEE")));
    }

    @Test
    void falscherAdminCodeGibt400() throws Exception {
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"X\",\"lastName\":\"Y\",\"email\":\"" + unique("x") + "@example.com\","
                                + "\"password\":\"passwort123\",\"adminCode\":\"falsch\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", is("Der Admin-Code ist falsch")));
    }

    @Test
    void abmeldenMachtTokenUngueltig() throws Exception {
        mvc.perform(as(anna, post("/api/auth/logout"))).andExpect(status().isNoContent());
        mvc.perform(as(anna, get("/api/auth/me"))).andExpect(status().isUnauthorized());
    }

    // ---------- Rechte der Mitarbeiter ----------

    @Test
    void mitarbeiterSiehtNurEigeneBuchungen() throws Exception {
        book(anna, anna.employeeId());
        book(ben, ben.employeeId());

        mvc.perform(as(anna, get("/api/time-records")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].employeeId", is(anna.employeeId())));
        mvc.perform(as(anna, get("/api/time-records").param("employeeId", String.valueOf(ben.employeeId()))))
                .andExpect(status().isForbidden());
    }

    @Test
    void mitarbeiterKannNichtFuerAndereBuchen() throws Exception {
        mvc.perform(as(anna, post("/api/time-records")).contentType(MediaType.APPLICATION_JSON)
                        .content(booking(ben.employeeId())))
                .andExpect(status().isForbidden());
    }

    @Test
    void mitarbeiterKannFremdeBuchungNichtAendernOderLoeschen() throws Exception {
        int bens = book(ben, ben.employeeId());
        mvc.perform(as(anna, get("/api/time-records/" + bens))).andExpect(status().isNotFound());
        mvc.perform(as(anna, put("/api/time-records/" + bens)).contentType(MediaType.APPLICATION_JSON)
                .content(booking(anna.employeeId()))).andExpect(status().isNotFound());
        mvc.perform(as(anna, delete("/api/time-records/" + bens))).andExpect(status().isNotFound());
    }

    @Test
    void mitarbeiterKannEigeneBuchungAendernUndLoeschen() throws Exception {
        int own = book(anna, anna.employeeId());
        mvc.perform(as(anna, put("/api/time-records/" + own)).contentType(MediaType.APPLICATION_JSON)
                        .content(booking(anna.employeeId()).replace("17:00", "18:00")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workMinutes", is(540)));
        // ... aber nicht einem anderen Mitarbeiter zuschieben
        mvc.perform(as(anna, put("/api/time-records/" + own)).contentType(MediaType.APPLICATION_JSON)
                .content(booking(ben.employeeId()))).andExpect(status().isForbidden());
        mvc.perform(as(anna, delete("/api/time-records/" + own))).andExpect(status().isNoContent());
        mvc.perform(as(anna, get("/api/time-records/" + own))).andExpect(status().isNotFound());
    }

    @Test
    void mitarbeiterKannProjektAnlegenAberNichtAendernOderLoeschen() throws Exception {
        String body = mvc.perform(as(anna, post("/api/projects")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"projectNumber\":\"" + unique("A") + "\",\"projectName\":\"Annas Projekt\",\"kundeName\":\"Kunde A\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        int annasProject = JsonPath.read(body, "$.id");
        // Neues Projekt ist für alle offen: auch Ben kann darauf buchen
        mvc.perform(as(ben, post("/api/time-records")).contentType(MediaType.APPLICATION_JSON)
                        .content(booking(ben.employeeId()).replace("\"projectId\":" + projectId, "\"projectId\":" + annasProject)))
                .andExpect(status().isCreated());
        // Bearbeiten, Löschen und Zuordnen nur für Admins
        mvc.perform(as(anna, put("/api/projects/" + annasProject)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"projectNumber\":\"X\",\"projectName\":\"Y\",\"kundeName\":\"Z\"}")).andExpect(status().isForbidden());
        mvc.perform(as(anna, delete("/api/projects/" + annasProject))).andExpect(status().isForbidden());
        mvc.perform(as(anna, delete("/api/projects/" + projectId))).andExpect(status().isForbidden());
    }

    @Test
    void mitarbeiterSiehtNurSichSelbstInDerMitarbeiterliste() throws Exception {
        mvc.perform(as(anna, get("/api/employees")))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id", is(anna.employeeId())));
        mvc.perform(as(anna, get("/api/employees/" + ben.employeeId()))).andExpect(status().isForbidden());
        mvc.perform(as(anna, get("/api/users"))).andExpect(status().isForbidden());
    }

    // ---------- Rechte der Admins ----------

    @Test
    void adminSiehtUndBearbeitetAlles() throws Exception {
        int annas = book(anna, anna.employeeId());
        book(admin, ben.employeeId()); // Admin darf für andere buchen

        mvc.perform(as(admin, get("/api/time-records").param("employeeId", String.valueOf(ben.employeeId()))))
                .andExpect(jsonPath("$", hasSize(1)));
        mvc.perform(as(admin, delete("/api/time-records/" + annas))).andExpect(status().isNoContent());
        mvc.perform(as(admin, get("/api/users"))).andExpect(status().isOk());
    }

    private int userIdOf(Account a) throws Exception {
        String users = mvc.perform(as(admin, get("/api/users"))).andReturn().getResponse().getContentAsString();
        List<Integer> ids = JsonPath.read(users, "$[?(@.employeeId == " + a.employeeId() + ")].id");
        return ids.get(0);
    }

    private org.springframework.test.web.servlet.ResultActions setRole(Account who, int userId, String role, String code)
            throws Exception {
        String codeJson = code == null ? "" : ",\"adminCode\":\"" + code + "\"";
        return mvc.perform(as(who, put("/api/users/" + userId + "/role")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"role\":\"" + role + "\"" + codeJson + "}"));
    }

    @Test
    void adminKannRolleNurMitAdminCodeAendern() throws Exception {
        int annaUserId = userIdOf(anna);
        setRole(admin, annaUserId, "ADMIN", null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", is("Bitte den Admin-Code eingeben")));
        setRole(admin, annaUserId, "ADMIN", "falsch").andExpect(status().isBadRequest());
        setRole(admin, annaUserId, "ADMIN", ADMIN_CODE).andExpect(status().isOk())
                .andExpect(jsonPath("$.role", is("ADMIN")));
        mvc.perform(as(anna, get("/api/users"))).andExpect(status().isOk());
    }

    @Test
    void mitarbeiterKannMitCodeSelbstAdminWerden() throws Exception {
        int benUserId = userIdOf(ben);
        setRole(ben, benUserId, "ADMIN", "falsch").andExpect(status().isBadRequest());
        setRole(ben, benUserId, "ADMIN", ADMIN_CODE).andExpect(status().isOk());
        mvc.perform(as(ben, get("/api/auth/me"))).andExpect(jsonPath("$.role", is("ADMIN")));
    }

    @Test
    void mitarbeiterKannRolleAndererNichtAendern() throws Exception {
        setRole(anna, userIdOf(ben), "ADMIN", ADMIN_CODE).andExpect(status().isForbidden());
    }

    // ---------- Fachliche Prüfungen ----------

    @Test
    void ungueltigeBuchungGibt400MitMeldung() throws Exception {
        mvc.perform(as(anna, post("/api/time-records")).contentType(MediaType.APPLICATION_JSON)
                        .content(booking(anna.employeeId()).replace("\"breakMinutes\":60", "\"breakMinutes\":600")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", is("Pause ist länger als die Anwesenheit")));
    }

    @Test
    void mitarbeiterMitBuchungenLoeschenGibt409() throws Exception {
        book(anna, anna.employeeId());
        mvc.perform(as(admin, delete("/api/employees/" + anna.employeeId()))).andExpect(status().isConflict());
    }

    // ---------- Projekt-Zuordnung ----------

    private void assign(int project, int... employeeIds) throws Exception {
        StringBuilder ids = new StringBuilder();
        for (int id : employeeIds) {
            ids.append(ids.length() == 0 ? "" : ",").append(id);
        }
        mvc.perform(as(admin, put("/api/projects/" + project + "/members")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"employeeIds\":[" + ids + "]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memberIds", hasSize(employeeIds.length)));
    }

    @Test
    void mitarbeiterKannNurAufZugeordneteOderOffeneProjekteBuchen() throws Exception {
        assign(projectId, anna.employeeId());
        book(anna, anna.employeeId());
        mvc.perform(as(ben, post("/api/time-records")).contentType(MediaType.APPLICATION_JSON)
                        .content(booking(ben.employeeId())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message", is("Du bist diesem Projekt nicht zugeordnet")));
        book(admin, ben.employeeId()); // Admins dürfen trotzdem buchen

        assign(projectId); // leere Liste: wieder für alle offen
        mvc.perform(as(ben, post("/api/time-records")).contentType(MediaType.APPLICATION_JSON)
                        .content(booking(ben.employeeId()).replace("2026-12-15", "2026-12-16")))
                .andExpect(status().isCreated());
    }

    @Test
    void projektlisteZeigtNurPassendeProjekte() throws Exception {
        assign(projectId, anna.employeeId());
        String ids = mvc.perform(as(ben, get("/api/projects"))).andReturn().getResponse().getContentAsString();
        List<Integer> benSees = JsonPath.read(ids, "$[*].id");
        org.junit.jupiter.api.Assertions.assertFalse(benSees.contains(projectId));
        mvc.perform(as(ben, get("/api/projects/" + projectId))).andExpect(status().isNotFound());
        mvc.perform(as(anna, get("/api/projects/" + projectId))).andExpect(status().isOk())
                .andExpect(jsonPath("$.bookable", is(true)));
    }

    @Test
    void alteBuchungBleibtNachEntfernenSichtbarUndKorrigierbar() throws Exception {
        int own = book(ben, ben.employeeId());
        assign(projectId, anna.employeeId()); // Ben wird "entfernt"
        mvc.perform(as(ben, get("/api/time-records/" + own))).andExpect(status().isOk());
        mvc.perform(as(ben, get("/api/projects/" + projectId))).andExpect(jsonPath("$.bookable", is(false)));
        // Korrektur der alten Buchung auf demselben Projekt ist erlaubt
        mvc.perform(as(ben, put("/api/time-records/" + own)).contentType(MediaType.APPLICATION_JSON)
                .content(booking(ben.employeeId()).replace("17:00", "16:00"))).andExpect(status().isOk());
    }

    @Test
    void nurAdminsKoennenZuordnen() throws Exception {
        mvc.perform(as(anna, put("/api/projects/" + projectId + "/members")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"employeeIds\":[" + anna.employeeId() + "]}")).andExpect(status().isForbidden());
        mvc.perform(as(admin, put("/api/projects/" + projectId + "/members")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"employeeIds\":[999999]}")).andExpect(status().isBadRequest());
    }

    // ---------- Anfragen nach Admin-Rechten ----------

    private int requestAdmin(Account who) throws Exception {
        String body = mvc.perform(as(who, post("/api/role-requests")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Ich leite Projekt X\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status", is("PENDING")))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    @Test
    void anfrageStellenUndVomAdminMitCodeGenehmigen() throws Exception {
        int id = requestAdmin(anna);
        // zweite offene Anfrage nicht möglich
        mvc.perform(as(anna, post("/api/role-requests")).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isConflict());
        mvc.perform(as(anna, get("/api/role-requests/mine"))).andExpect(jsonPath("$.status", is("PENDING")));
        // Mitarbeiter sehen die Liste nicht und dürfen nicht genehmigen
        mvc.perform(as(ben, get("/api/role-requests"))).andExpect(status().isForbidden());
        mvc.perform(as(anna, post("/api/role-requests/" + id + "/approve")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"adminCode\":\"" + ADMIN_CODE + "\"}")).andExpect(status().isForbidden());
        // Admin sieht die Anfrage; genehmigen nur mit Code
        mvc.perform(as(admin, get("/api/role-requests")))
                .andExpect(jsonPath("$[?(@.id == " + id + ")].reason").value(org.hamcrest.Matchers.hasItem("Ich leite Projekt X")));
        mvc.perform(as(admin, post("/api/role-requests/" + id + "/approve")).contentType(MediaType.APPLICATION_JSON)
                .content("{}")).andExpect(status().isBadRequest());
        mvc.perform(as(admin, post("/api/role-requests/" + id + "/approve")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"adminCode\":\"" + ADMIN_CODE + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("APPROVED")));
        mvc.perform(as(anna, get("/api/auth/me"))).andExpect(jsonPath("$.role", is("ADMIN")));
        // nicht zweimal entscheiden
        mvc.perform(as(admin, post("/api/role-requests/" + id + "/reject"))).andExpect(status().isBadRequest());
    }

    @Test
    void anfrageAblehnenUndZurueckziehen() throws Exception {
        int id = requestAdmin(ben);
        mvc.perform(as(admin, post("/api/role-requests/" + id + "/reject")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status", is("REJECTED")));
        mvc.perform(as(ben, get("/api/auth/me"))).andExpect(jsonPath("$.role", is("EMPLOYEE")));
        mvc.perform(as(ben, get("/api/role-requests/mine"))).andExpect(jsonPath("$.status", is("REJECTED")));
        // neue Anfrage möglich, dann zurückziehen
        requestAdmin(ben);
        mvc.perform(as(ben, delete("/api/role-requests/mine"))).andExpect(status().isNoContent());
        mvc.perform(as(ben, get("/api/role-requests/mine"))).andExpect(jsonPath("$.status", is("WITHDRAWN")));
        mvc.perform(as(ben, delete("/api/role-requests/mine"))).andExpect(status().isNotFound());
    }

    @Test
    void adminKannKeineAnfrageStellen() throws Exception {
        mvc.perform(as(admin, post("/api/role-requests")).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    // ---------- Mehrere Projekte am Tag / Überschneidungen ----------

    private org.springframework.test.web.servlet.ResultActions bookTime(Account who, String start, String end)
            throws Exception {
        return mvc.perform(as(who, post("/api/time-records")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"employeeId\":" + who.employeeId() + ",\"projectId\":" + projectId
                        + ",\"date\":\"2026-12-17\",\"startTime\":\"" + start + "\",\"endTime\":\"" + end
                        + "\",\"breakMinutes\":0}"));
    }

    @Test
    void tagAufMehrereBuchungenAufteilen() throws Exception {
        bookTime(anna, "08:00", "11:30").andExpect(status().isCreated());
        bookTime(anna, "11:30", "15:00").andExpect(status().isCreated()); // direkt anschließend: erlaubt
        bookTime(anna, "15:30", "17:00").andExpect(status().isCreated());
        mvc.perform(as(anna, get("/api/time-records").param("from", "2026-12-17").param("to", "2026-12-17")))
                .andExpect(jsonPath("$", hasSize(3)));
    }

    @Test
    void ueberschneidungWirdAbgelehnt() throws Exception {
        bookTime(anna, "08:00", "12:00").andExpect(status().isCreated());
        bookTime(anna, "10:00", "14:00")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", org.hamcrest.Matchers.startsWith(
                        "Überschneidet sich mit der Buchung am 17.12.2026 von 08:00 bis 12:00")));
        bookTime(ben, "10:00", "14:00").andExpect(status().isCreated()); // anderer Mitarbeiter: kein Problem
    }

    @Test
    void aendernPrueftUeberschneidungOhneDieEigeneBuchung() throws Exception {
        String body = bookTime(anna, "08:00", "12:00").andReturn().getResponse().getContentAsString();
        int first = JsonPath.read(body, "$.id");
        bookTime(anna, "13:00", "15:00").andExpect(status().isCreated());
        String update = "{\"employeeId\":" + anna.employeeId() + ",\"projectId\":" + projectId
                + ",\"date\":\"2026-12-17\",\"startTime\":\"%s\",\"endTime\":\"%s\",\"breakMinutes\":0}";
        // eigene Zeit verlängern bis 13:00: ok (die eigene Buchung zählt nicht)
        mvc.perform(as(anna, put("/api/time-records/" + first)).contentType(MediaType.APPLICATION_JSON)
                .content(String.format(update, "08:00", "13:00"))).andExpect(status().isOk());
        // bis 14:00: überschneidet sich mit 13:00–15:00
        mvc.perform(as(anna, put("/api/time-records/" + first)).contentType(MediaType.APPLICATION_JSON)
                .content(String.format(update, "08:00", "14:00"))).andExpect(status().isConflict());
    }

    @Test
    void projektOhneKundeWirdAbgelehnt() throws Exception {
        mvc.perform(as(admin, post("/api/projects")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"projectNumber\":\"" + unique("K") + "\",\"projectName\":\"Ohne Kunde\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(as(admin, get("/api/projects/" + projectId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kundeName").value("Hoffmann AG"));
    }


    @Test
    void buchungenNachKundeFilternUndMitarbeiterSiehtNurEigene() throws Exception {
        String body = mvc.perform(as(admin, post("/api/projects")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"projectNumber\":\"" + unique("S") + "\",\"projectName\":\"Shop\",\"kundeName\":\"Schulz GmbH\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        int schulz = JsonPath.read(body, "$.id");
        bookOn(anna, projectId, "2026-12-07", "08:00", "12:00");
        bookOn(anna, schulz, "2026-12-07", "13:00", "16:00");
        bookOn(ben, schulz, "2026-12-07", "09:00", "11:00");
        mvc.perform(as(admin, get("/api/time-records").param("kunde", "Schulz GmbH").param("from", "2026-12-07").param("to", "2026-12-07")))
                .andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(2)));
        mvc.perform(as(anna, get("/api/time-records").param("kunde", "Schulz GmbH").param("from", "2026-12-07").param("to", "2026-12-07")))
                .andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(1)));
    }


    @Test
    void passwortAendernMeldetAndereGeraeteAb() throws Exception {
        String email = unique("pw") + "@example.com";
        String json = "{\"firstName\":\"Pia\",\"lastName\":\"Test\",\"email\":\"" + email + "\",\"password\":\"passwort123\"}";
        String first = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String second = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"passwort123\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String tokenLaptop = JsonPath.read(first, "$.token");
        String tokenHandy = JsonPath.read(second, "$.token");

        mvc.perform(post("/api/auth/password").header("Authorization", "Bearer " + tokenLaptop)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"passwort123\",\"newPassword\":\"neuesPasswort1\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + tokenLaptop)).andExpect(status().isOk());
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + tokenHandy)).andExpect(status().isUnauthorized());
    }

}
