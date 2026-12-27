package com.worksphere;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application-test.properties")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class HelpSupportApiTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    private static String adminToken;
    private static String managerToken;
    private static String emp1Token;
    private static String emp2Token;
    private static String emp3Token;

    private static Long emp1Id;
    private static Long emp2Id;
    private static Long managerId;

    private static Long req1Id;
    private static Long req2Id;
    private static Long session1Id;
    private static Long session2Id;

    @Test
    @Order(1)
    void setupUsersAndCheckUnauthBlocked() throws Exception {
        mockMvc.perform(get("/api/help-requests")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/help-requests/stats")).andExpect(status().isUnauthorized());

        adminToken = register("Help Admin", "h.admin@test.ws", "ADMIN");
        JsonNode mgr = registerNode("Help Manager", "h.manager@test.ws", "MANAGER");
        managerToken = mgr.get("token").asText();
        managerId = mgr.get("user").get("id").asLong();

        JsonNode e1 = registerNode("Emp One", "h.emp1@test.ws", "EMPLOYEE");
        emp1Token = e1.get("token").asText();
        emp1Id = e1.get("user").get("id").asLong();

        JsonNode e2 = registerNode("Emp Two", "h.emp2@test.ws", "EMPLOYEE");
        emp2Token = e2.get("token").asText();
        emp2Id = e2.get("user").get("id").asLong();

        emp3Token = register("Emp Three", "h.emp3@test.ws", "EMPLOYEE");

        // Save phone number on emp1 so we can verify strict phone privacy
        mockMvc.perform(put("/api/auth/profile")
                .header("Authorization", "Bearer " + emp1Token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "name", "Emp One",
                    "email", "h.emp1@test.ws",
                    "phone", "+91-9876543210"
                ))))
            .andExpect(status().isOk());
    }

    @Test
    @Order(2)
    void employeeCreatesHelpRequestsWithAttachmentAndPhonePrivacy() throws Exception {
        String tinyTxt = Base64.getEncoder().encodeToString("hello debug log".getBytes());

        // Request 1: phone sharing OFF (default)
        JsonNode r1 = postJson("/api/help-requests", Map.of(
            "title", "PostgreSQL pool timeout error",
            "category", "DATABASE_ISSUE",
            "description", "Connection pool times out after 30 seconds under load.",
            "priority", "HIGH",
            "preferredContact", "CHAT",
            "sharePhone", false,
            "attachments", List.of(Map.of(
                "fileName", "debug.txt",
                "contentType", "text/plain",
                "fileSize", 15,
                "dataUrl", "data:text/plain;base64," + tinyTxt
            ))
        ), emp1Token, 201);
        req1Id = r1.get("id").asLong();

        // Request 2: phone sharing explicitly ON
        JsonNode r2 = postJson("/api/help-requests", Map.of(
            "title", "CSS Flexbox clipping modal buttons",
            "category", "FRONTEND_ISSUE",
            "description", "Bottom buttons are clipped on laptop screen.",
            "priority", "MEDIUM",
            "preferredContact", "PHONE",
            "sharePhone", true
        ), emp1Token, 201);
        req2Id = r2.get("id").asLong();

        // Browse endpoint NEVER exposes phone numbers
        mockMvc.perform(get("/api/help-requests").header("Authorization", "Bearer " + emp2Token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content", hasSize(2)))
            .andExpect(jsonPath("$.content[0].requesterPhone").doesNotExist());

        // Detail endpoint hides phone when sharePhone=false
        mockMvc.perform(get("/api/help-requests/" + req1Id).header("Authorization", "Bearer " + emp2Token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.requesterPhone").value(nullValue()));

        // Detail endpoint hides phone even when sharePhone=true from non-participant emp3
        mockMvc.perform(get("/api/help-requests/" + req2Id).header("Authorization", "Bearer " + emp3Token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.requesterPhone").value(nullValue()));

        // Search and category filters work
        mockMvc.perform(get("/api/help-requests")
                .header("Authorization", "Bearer " + emp2Token)
                .param("category", "DATABASE_ISSUE")
                .param("search", "timeout"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content", hasSize(1)))
            .andExpect(jsonPath("$.content[0].id").value(req1Id));
    }

    @Test
    @Order(3)
    void acceptSessionPreventsSelfAcceptAndDuplicateAccept() throws Exception {
        // Requester cannot accept own request
        mockMvc.perform(post("/api/help-requests/" + req1Id + "/accept")
                .header("Authorization", "Bearer " + emp1Token))
            .andExpect(status().isBadRequest());

        // Emp Two accepts req1 -> creates session, status IN_PROGRESS
        JsonNode s1 = postJson("/api/help-requests/" + req1Id + "/accept", Map.of(), emp2Token, 201);
        session1Id = s1.get("id").asLong();

        // Duplicate accept by Emp Three blocked (409)
        mockMvc.perform(post("/api/help-requests/" + req1Id + "/accept")
                .header("Authorization", "Bearer " + emp3Token))
            .andExpect(status().isConflict());

        // Manager accepts req2 -> unlocks explicitly shared phone number for Manager!
        JsonNode s2 = postJson("/api/help-requests/" + req2Id + "/accept", Map.of(), managerToken, 201);
        session2Id = s2.get("id").asLong();

        mockMvc.perform(get("/api/help-requests/" + req2Id).header("Authorization", "Bearer " + managerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.requesterPhone").value("+91-9876543210"))
            .andExpect(jsonPath("$.status").value("IN_PROGRESS"));

        // Non-participant emp3 still CANNOT see req2's phone number
        mockMvc.perform(get("/api/help-requests/" + req2Id).header("Authorization", "Bearer " + emp3Token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.requesterPhone").value(nullValue()));
    }

    @Test
    @Order(4)
    void privateChatPersistsTracksUnreadAndBlocksUnauthorizedUsers() throws Exception {
        // Helper (emp2) sends a message
        postJson("/api/help-requests/" + req1Id + "/messages", Map.of(
            "body", "Check Hikari pool keepalive settings."
        ), emp2Token, 201);

        // Unrelated emp3 CANNOT read or send messages (403)
        mockMvc.perform(get("/api/help-requests/" + req1Id + "/messages")
                .header("Authorization", "Bearer " + emp3Token))
            .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/help-requests/" + req1Id + "/messages")
                .header("Authorization", "Bearer " + emp3Token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("body", "Snooping"))))
            .andExpect(status().isForbidden());

        // Manager who is NOT helper on req1 CANNOT read private chat (403)
        mockMvc.perform(get("/api/help-requests/" + req1Id + "/messages")
                .header("Authorization", "Bearer " + managerToken))
            .andExpect(status().isForbidden());

        // Admin CAN monitor chat legitimately (200)
        mockMvc.perform(get("/api/help-requests/" + req1Id + "/messages")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(1)));

        // Requester (emp1) sees 1 unread message before opening chat
        mockMvc.perform(get("/api/help-requests/stats").header("Authorization", "Bearer " + emp1Token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.unreadMessages").value(1));

        // Requester opens chat -> marks read and returns persisted message
        mockMvc.perform(get("/api/help-requests/" + req1Id + "/messages")
                .header("Authorization", "Bearer " + emp1Token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].body").value("Check Hikari pool keepalive settings."));

        mockMvc.perform(get("/api/help-requests/stats").header("Authorization", "Bearer " + emp1Token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.unreadMessages").value(0));

        // Requester replies
        postJson("/api/help-requests/" + req1Id + "/messages", Map.of(
            "body", "That fixed the timeout, thanks!"
        ), emp1Token, 201);
    }

    @Test
    @Order(5)
    void resolutionAndRatingWorkflowEnforcesAllRules() throws Exception {
        // Cannot rate before resolution (400)
        mockMvc.perform(post("/api/help-sessions/" + session1Id + "/rating")
                .header("Authorization", "Bearer " + emp1Token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "overallRating", 5,
                    "communicationRating", 5,
                    "problemSolvingRating", 5,
                    "review", "Too early"
                ))))
            .andExpect(status().isBadRequest());

        // Helper suggests resolution
        postJson("/api/help-requests/" + req1Id + "/suggest-resolution", Map.of(
            "note", "Increased keepalive and validated timeout."
        ), emp2Token, 200);

        // Unauthorized emp3 AND helper (emp2) AND Admin CANNOT mark Employee A's request as resolved
        mockMvc.perform(put("/api/help-sessions/" + session1Id + "/complete")
                .header("Authorization", "Bearer " + emp3Token))
            .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/help-sessions/" + session1Id + "/complete")
                .header("Authorization", "Bearer " + emp2Token))
            .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/help-sessions/" + session1Id + "/complete")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/help-requests/" + req1Id)
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("status", "RESOLVED"))))
            .andExpect(status().isForbidden());

        // Requester marks resolved -> saves resolvedAt & status RESOLVED
        mockMvc.perform(put("/api/help-sessions/" + session1Id + "/complete")
                .header("Authorization", "Bearer " + emp1Token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("COMPLETED"));
        mockMvc.perform(get("/api/help-requests/" + req1Id)
                .header("Authorization", "Bearer " + emp1Token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("RESOLVED"))
            .andExpect(jsonPath("$.resolvedAt").isNotEmpty());

        // Non-requester (emp2) CANNOT rate themselves
        mockMvc.perform(post("/api/help-sessions/" + session1Id + "/rating")
                .header("Authorization", "Bearer " + emp2Token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "overallRating", 5,
                    "communicationRating", 5,
                    "problemSolvingRating", 5,
                    "review", "Self rate"
                ))))
            .andExpect(status().isForbidden());

        // Requester submits 3-part rating (independent score, finalizes status to CLOSED)
        postJson("/api/help-sessions/" + session1Id + "/rating", Map.of(
            "overallRating", 4,
            "communicationRating", 4,
            "problemSolvingRating", 5,
            "review", "Very clear explanation and fast fix."
        ), emp1Token, 201);

        // Request automatically finalized to CLOSED after review submission
        mockMvc.perform(get("/api/help-requests/" + req1Id)
                .header("Authorization", "Bearer " + emp1Token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CLOSED"));

        // Duplicate rating blocked (409)
        mockMvc.perform(post("/api/help-sessions/" + session1Id + "/rating")
                .header("Authorization", "Bearer " + emp1Token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "overallRating", 3,
                    "communicationRating", 3,
                    "problemSolvingRating", 3,
                    "review", "Duplicate"
                ))))
            .andExpect(status().isConflict());

        // Helper (emp2) cannot modify submitted review (no PUT/DELETE endpoint)
        mockMvc.perform(put("/api/help-sessions/" + session1Id + "/rating")
                .header("Authorization", "Bearer " + emp2Token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("overallRating", 5))))
            .andExpect(status().isMethodNotAllowed());

        // Rating appears publicly on helper's profile summary AND public reviews feed
        mockMvc.perform(get("/api/users/" + emp2Id + "/ratings")
                .header("Authorization", "Bearer " + emp3Token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalReviews").value(1))
            .andExpect(jsonPath("$.averageOverallRating").value(4.0))
            .andExpect(jsonPath("$.averageCommunicationRating").value(4.0))
            .andExpect(jsonPath("$.averageProblemSolvingRating").value(5.0));
        mockMvc.perform(get("/api/help-ratings")
                .header("Authorization", "Bearer " + emp3Token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(1)));

        // Optional written review works on req2 (requester resolves req2, submits rating with blank review)
        mockMvc.perform(put("/api/help-sessions/" + session2Id + "/complete")
                .header("Authorization", "Bearer " + emp1Token))
            .andExpect(status().isOk());
        postJson("/api/help-sessions/" + session2Id + "/rating", Map.of(
            "overallRating", 3,
            "communicationRating", 4,
            "problemSolvingRating", 3,
            "review", ""
        ), emp1Token, 201);

        // Both req1 and req2 are now CLOSED after review submission
        mockMvc.perform(get("/api/help-requests/stats").header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalRequests").value(2))
            .andExpect(jsonPath("$.resolvedRequests").value(0))
            .andExpect(jsonPath("$.closedRequests").value(2))
            .andExpect(jsonPath("$.totalRatings").value(2));
    }

    private String register(String name, String email, String role) throws Exception {
        return registerNode(name, email, role).get("token").asText();
    }

    private JsonNode registerNode(String name, String email, String role) throws Exception {
        return postJson("/api/auth/register", Map.of(
            "name", name,
            "email", email,
            "password", "SecurePass1!",
            "role", role,
            "jobTitle", role
        ), null, 201);
    }

    private JsonNode postJson(String url, Object body, String token, int expectedStatus) throws Exception {
        var req = post(url)
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(body));
        if (token != null) req.header("Authorization", "Bearer " + token);
        MvcResult res = mockMvc.perform(req).andExpect(status().is(expectedStatus)).andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString());
    }
}
