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
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** Testet die REST-API von außen, mit einer eigenen temporären Datenbank. */
@SpringBootTest
@AutoConfigureMockMvc
class ApiTest {

    @TempDir
    static Path tempDir;

    @DynamicPropertySource
    static void dbPath(DynamicPropertyRegistry registry) {
        registry.add("zeiterfassung.db", () -> tempDir.resolve("api-test.db").toString());
    }

    /** Alle Tests teilen sich eine DB, darum eindeutige E-Mails/Projektnummern pro Test. */
    private static String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID();
    }

    @Autowired
    private MockMvc mvc;

    private int createEmployee(String email) throws Exception {
        String body = mvc.perform(post("/api/employees").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Max\",\"lastName\":\"Mustermann\",\"email\":\"" + email + "\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private int createProject(String number) throws Exception {
        String body = mvc.perform(post("/api/projects").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"projectNumber\":\"" + number + "\",\"projectName\":\"Website\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    @Test
    void zeitBuchenUndLesen() throws Exception {
        int e = createEmployee(unique("max") + "@example.com");
        int p = createProject(unique("P"));
        mvc.perform(post("/api/time-records").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"employeeId\":" + e + ",\"projectId\":" + p + ",\"date\":\"2026-12-15\","
                                + "\"startTime\":\"08:00\",\"endTime\":\"17:00\",\"breakMinutes\":60,\"comment\":\"Konzept\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.workMinutes", is(480)))
                .andExpect(jsonPath("$.endsNextDay", is(false)));

        mvc.perform(get("/api/time-records").param("employeeId", String.valueOf(e))
                        .param("from", "2026-12-01").param("to", "2026-12-31"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].date", is("2026-12-15")))
                .andExpect(jsonPath("$[0].startTime", is("08:00")))
                .andExpect(jsonPath("$[0].comment", is("Konzept")));
    }

    @Test
    void ungueltigeBuchungGibt400MitMeldung() throws Exception {
        int e = createEmployee(unique("max") + "@example.com");
        int p = createProject(unique("P"));
        mvc.perform(post("/api/time-records").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"employeeId\":" + e + ",\"projectId\":" + p + ",\"date\":\"2026-12-15\","
                                + "\"startTime\":\"08:00\",\"endTime\":\"09:00\",\"breakMinutes\":90}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", is("Pause ist länger als die Anwesenheit")));
    }

    @Test
    void doppelteEmailGibt409() throws Exception {
        String email = unique("max") + "@example.com";
        createEmployee(email);
        mvc.perform(post("/api/employees").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"A\",\"lastName\":\"B\",\"email\":\"" + email + "\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void mitarbeiterBearbeitenUndLoeschen() throws Exception {
        String email = unique("max") + "@example.com";
        int e = createEmployee(email);
        mvc.perform(put("/api/employees/" + e).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Max\",\"lastName\":\"Muster\",\"email\":\"" + email + "\",\"position\":\"Teamleiter\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lastName", is("Muster")));
        mvc.perform(delete("/api/employees/" + e)).andExpect(status().isNoContent());
        mvc.perform(get("/api/employees/" + e)).andExpect(status().isNotFound());
    }

    @Test
    void mitarbeiterMitBuchungenLoeschenGibt409() throws Exception {
        int e = createEmployee(unique("max") + "@example.com");
        int p = createProject(unique("P"));
        mvc.perform(post("/api/time-records").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"employeeId\":" + e + ",\"projectId\":" + p + ",\"date\":\"2026-12-15\","
                                + "\"startTime\":\"08:00\",\"endTime\":\"09:00\"}"))
                .andExpect(status().isCreated());
        mvc.perform(delete("/api/employees/" + e)).andExpect(status().isConflict());
    }
}
