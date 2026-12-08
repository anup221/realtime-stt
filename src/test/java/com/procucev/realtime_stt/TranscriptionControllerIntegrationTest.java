package com.procucev.realtime_stt;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class TranscriptionControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void healthEndpointReportsUpAndConfigured() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("UP")))
                .andExpect(jsonPath("$.geminiConfigured", is(true)));
    }

    @Test
    void fullCrudLifecycleWorksEndToEnd() throws Exception {
        String createJson = """
                {
                  "title": "Standup Hinglish",
                  "content": "Aaj backend APIs aur Docker setup complete karna hai",
                  "languages": "Hindi + English",
                  "durationSeconds": 25
                }
                """;

        MvcResult created = mockMvc.perform(post("/api/transcriptions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createJson))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title", is("Standup Hinglish")))
                .andReturn();

        JsonNode node = objectMapper.readTree(created.getResponse().getContentAsString());
        long id = node.get("id").asLong();

        mockMvc.perform(get("/api/transcriptions").param("q", "Docker"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id", is((int) id)));

        String updateJson = """
                {
                  "title": "Standup Updated",
                  "content": "Sab kuch ready hai deployment ke liye",
                  "languages": "Hindi + English",
                  "durationSeconds": 30
                }
                """;

        mockMvc.perform(put("/api/transcriptions/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title", is("Standup Updated")))
                .andExpect(jsonPath("$.durationSeconds", is(30)));

        mockMvc.perform(delete("/api/transcriptions/{id}", id))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/transcriptions/{id}", id))
                .andExpect(status().isNotFound());
    }

    @Test
    void createRejectsBlankContent() throws Exception {
        String invalidJson = """
                {
                  "title": "Empty",
                  "content": "   "
                }
                """;

        mockMvc.perform(post("/api/transcriptions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidJson))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.content").exists());
    }
}
