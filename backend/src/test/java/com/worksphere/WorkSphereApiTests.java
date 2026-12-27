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
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application-test.properties")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class WorkSphereApiTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    private static String adminToken;
    private static String managerToken;
    private static String emp1Token;
    private static String emp2Token;

    private static Long managerId;
    private static Long emp1Id;
    private static Long emp2Id;
    private static Long teamId;
    private static Long projectId;
    private static Long taskId;

    @Test
    @Order(1)
    void healthEndpointIsPublic() throws Exception {
        mockMvc.perform(get("/api/health"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    @Order(2)
    void unauthenticatedRequestsReturn401() throws Exception {
        mockMvc.perform(get("/api/tasks")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
    }

    @Test
    @Order(3)
    void authRegisterLoginAndAdminBootstrapProtection() throws Exception {
        // First Admin bootstrap succeeds
        JsonNode adminRes = postJson("/api/auth/register", Map.of(
            "name", "Test Admin",
            "email", "admin@test.worksphere",
            "password", "SecurePass1!",
            "role", "ADMIN",
            "jobTitle", "Administrator"
        ), null, 201);
        adminToken = adminRes.get("token").asText();

        // Second Admin self-registration is blocked
        mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "name", "Fake Admin",
                    "email", "fakeadmin@test.worksphere",
                    "password", "SecurePass1!",
                    "role", "ADMIN"
                ))))
            .andExpect(status().isForbidden());

        // Register Manager
        JsonNode mgrRes = postJson("/api/auth/register", Map.of(
            "name", "Test Manager",
            "email", "manager@test.worksphere",
            "password", "SecurePass1!",
            "role", "MANAGER",
            "jobTitle", "Engineering Manager"
        ), null, 201);
        managerToken = mgrRes.get("token").asText();
        managerId = mgrRes.get("user").get("id").asLong();

        // Register two Employees
        JsonNode e1Res = postJson("/api/auth/register", Map.of(
            "name", "Employee One",
            "email", "emp1@test.worksphere",
            "password", "SecurePass1!",
            "role", "EMPLOYEE",
            "jobTitle", "Developer"
        ), null, 201);
        emp1Token = e1Res.get("token").asText();
        emp1Id = e1Res.get("user").get("id").asLong();

        JsonNode e2Res = postJson("/api/auth/register", Map.of(
            "name", "Employee Two",
            "email", "emp2@test.worksphere",
            "password", "SecurePass1!",
            "role", "EMPLOYEE",
            "jobTitle", "QA Engineer"
        ), null, 201);
        emp2Token = e2Res.get("token").asText();
        emp2Id = e2Res.get("user").get("id").asLong();

        // Login works with correct password and fails with wrong password
        postJson("/api/auth/login", Map.of(
            "email", "emp1@test.worksphere",
            "password", "SecurePass1!"
        ), null, 200);

        mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "email", "emp1@test.worksphere",
                    "password", "WrongPassword"
                ))))
            .andExpect(status().isUnauthorized());

        // /api/auth/me returns current user without password hash
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + emp1Token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.email").value("emp1@test.worksphere"))
            .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    @Order(4)
    void userManagementEnforcesRoles() throws Exception {
        // Admin lists all 4 users
        mockMvc.perform(get("/api/users").header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(4)));

        // Employee cannot create users or read another employee
        mockMvc.perform(post("/api/users")
                .header("Authorization", "Bearer " + emp1Token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "name", "Unauthorized",
                    "email", "no@test.worksphere",
                    "password", "SecurePass1!",
                    "role", "EMPLOYEE"
                ))))
            .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/users/" + emp2Id).header("Authorization", "Bearer " + emp1Token))
            .andExpect(status().isForbidden());
    }

    @Test
    @Order(5)
    void teamAndProjectManagementFlow() throws Exception {
        // Manager creates a team containing emp1
        JsonNode teamRes = postJson("/api/teams", Map.of(
            "name", "Core Delivery",
            "description", "Main engineering squad",
            "memberIds", List.of(emp1Id)
        ), managerToken, 201);
        teamId = teamRes.get("id").asLong();

        // Employee cannot create a team
        mockMvc.perform(post("/api/teams")
                .header("Authorization", "Bearer " + emp1Token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("name", "Rogue Team"))))
            .andExpect(status().isForbidden());

        // Manager creates a project linked to that team
        LocalDate start = LocalDate.now();
        LocalDate end = start.plusDays(30);
        JsonNode projRes = postJson("/api/projects", Map.of(
            "name", "WorkSphere API",
            "description", "Build Spring Boot REST backend",
            "status", "ACTIVE",
            "progress", 25,
            "startDate", start.toString(),
            "deadline", end.toString(),
            "teamId", teamId,
            "memberIds", List.of(emp1Id)
        ), managerToken, 201);
        projectId = projRes.get("id").asLong();

        // Manager creates a project including THEMSELVES in memberIds (regression test for duplicate project_members PK)
        JsonNode selfMemberProj = postJson("/api/projects", Map.of(
            "name", "Self Member Check",
            "description", "Ensure manager in memberIds does not hit duplicate PK",
            "status", "ACTIVE",
            "progress", 0,
            "startDate", start.toString(),
            "deadline", end.toString(),
            "managerId", managerId,
            "memberIds", List.of(managerId, emp1Id)
        ), managerToken, 201);
        mockMvc.perform(delete("/api/projects/" + selfMemberProj.get("id").asLong())
                .header("Authorization", "Bearer " + managerToken))
            .andExpect(status().isNoContent());

        // Manager can list all assignable workspace members for project/task assignment; Employee cannot
        mockMvc.perform(get("/api/users/assignable").header("Authorization", "Bearer " + managerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(4)));
        mockMvc.perform(get("/api/users/assignable").header("Authorization", "Bearer " + emp1Token))
            .andExpect(status().isForbidden());

        // Invalid date range rejected
        mockMvc.perform(post("/api/projects")
                .header("Authorization", "Bearer " + managerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "name", "Bad Dates",
                    "description", "Deadline before start",
                    "startDate", end.toString(),
                    "deadline", start.toString()
                ))))
            .andExpect(status().isBadRequest());

        // Employee assigned to project can view it, cannot delete it
        mockMvc.perform(get("/api/projects/" + projectId).header("Authorization", "Bearer " + emp1Token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.name").value("WorkSphere API"));

        mockMvc.perform(delete("/api/projects/" + projectId).header("Authorization", "Bearer " + emp1Token))
            .andExpect(status().isForbidden());
    }

    @Test
    @Order(6)
    void taskCrudAndFiltersWork() throws Exception {
        // Manager creates task via POST /api/tasks
        JsonNode created = postJson("/api/tasks", Map.of(
            "title", "Implement JWT Filter",
            "description", "Add stateless Bearer token validation",
            "priority", "HIGH",
            "status", "TO_DO",
            "dueDate", LocalDate.now().plusDays(7).toString(),
            "assigneeId", emp1Id,
            "projectId", projectId
        ), managerToken, 201);
        taskId = created.get("id").asLong();

        // GET /api/tasks with filters returns the task
        mockMvc.perform(get("/api/tasks")
                .header("Authorization", "Bearer " + emp1Token)
                .param("status", "TO_DO")
                .param("employeeId", String.valueOf(emp1Id))
                .param("projectId", String.valueOf(projectId)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(1)))
            .andExpect(jsonPath("$[0].title").value("Implement JWT Filter"));

        // Employee moves own task to DONE
        mockMvc.perform(put("/api/tasks/" + taskId)
                .header("Authorization", "Bearer " + emp1Token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "title", "Implement JWT Filter",
                    "description", "Completed Bearer validation",
                    "priority", "HIGH",
                    "status", "DONE",
                    "dueDate", LocalDate.now().plusDays(7).toString(),
                    "projectId", projectId
                ))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("DONE"));

        // Manager updates task WITHOUT passing assigneeId or projectId — both must be preserved
        mockMvc.perform(put("/api/tasks/" + taskId)
                .header("Authorization", "Bearer " + managerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "title", "Implement JWT Filter (Reviewed)",
                    "description", "Verified Bearer validation",
                    "priority", "MEDIUM",
                    "status", "DONE",
                    "dueDate", LocalDate.now().plusDays(10).toString()
                ))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.title").value("Implement JWT Filter (Reviewed)"))
            .andExpect(jsonPath("$.priority").value("MEDIUM"))
            .andExpect(jsonPath("$.assignee.id").value(emp1Id))
            .andExpect(jsonPath("$.projectId").value(projectId));

        // Updating a non-existent task returns 404 Not Found
        mockMvc.perform(put("/api/tasks/999999")
                .header("Authorization", "Bearer " + managerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "title", "Missing Task",
                    "description", "Should return 404",
                    "dueDate", LocalDate.now().plusDays(5).toString()
                ))))
            .andExpect(status().isNotFound());

        // Unrelated emp2 cannot view task assigned to emp1
        mockMvc.perform(get("/api/tasks/" + taskId).header("Authorization", "Bearer " + emp2Token))
            .andExpect(status().isForbidden());
    }

    @Test
    @Order(7)
    void performanceReviewsAndPrivacyWork() throws Exception {
        // Manager submits 5-star review for emp1
        JsonNode review = postJson("/api/performance/review", Map.of(
            "employeeId", emp1Id,
            "taskCompletionRating", 5,
            "workQualityRating", 4,
            "communicationRating", 5,
            "teamworkRating", 4,
            "deadlineManagementRating", 5,
            "category", "Overall",
            "feedback", "Consistent delivery and clean code."
        ), managerToken, 201);
        // Average of (5,4,5,4,5) = 4.60
        org.junit.jupiter.api.Assertions.assertEquals(4.6, review.get("overallRating").asDouble(), 0.01);

        // Employee cannot submit manager review
        mockMvc.perform(post("/api/performance/review")
                .header("Authorization", "Bearer " + emp1Token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "employeeId", emp2Id,
                    "taskCompletionRating", 5,
                    "workQualityRating", 5,
                    "communicationRating", 5,
                    "teamworkRating", 5,
                    "deadlineManagementRating", 5,
                    "feedback", "Not allowed"
                ))))
            .andExpect(status().isForbidden());

        // Employee can submit own self-assessment
        postJson("/api/performance/self-assessment", Map.of(
            "taskCompletionRating", 4,
            "workQualityRating", 4,
            "communicationRating", 5,
            "teamworkRating", 4,
            "deadlineManagementRating", 4,
            "feedback", "Delivered tasks on schedule."
        ), emp1Token, 201);

        // Employee 1 sees their own reviews (2 total)
        mockMvc.perform(get("/api/performance/employee/" + emp1Id).header("Authorization", "Bearer " + emp1Token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(2)));

        // Employee 2 CANNOT view Employee 1's private performance reviews
        mockMvc.perform(get("/api/performance/employee/" + emp1Id).header("Authorization", "Bearer " + emp2Token))
            .andExpect(status().isForbidden());
    }

    @Test
    @Order(8)
    void dashboardsReturnRealCountsAndEnforceRoles() throws Exception {
        mockMvc.perform(get("/api/dashboard/admin").header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalUsers").value(4))
            .andExpect(jsonPath("$.totalManagers").value(1))
            .andExpect(jsonPath("$.totalEmployees").value(2))
            .andExpect(jsonPath("$.totalTeams").value(1))
            .andExpect(jsonPath("$.totalProjects").value(1))
            .andExpect(jsonPath("$.totalTasks").value(1))
            .andExpect(jsonPath("$.completedTasks").value(1))
            .andExpect(jsonPath("$.pendingTasks").value(0));

        mockMvc.perform(get("/api/dashboard/manager").header("Authorization", "Bearer " + managerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalTeamMembers").value(1))
            .andExpect(jsonPath("$.myTeams").value(1))
            .andExpect(jsonPath("$.assignedProjects").value(1))
            .andExpect(jsonPath("$.completedTasks").value(1));

        mockMvc.perform(get("/api/dashboard/employee").header("Authorization", "Bearer " + emp1Token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.myAssignedTasks").value(1))
            .andExpect(jsonPath("$.completedTasks").value(1))
            .andExpect(jsonPath("$.myProjects").value(1))
            .andExpect(jsonPath("$.myTeams").value(1))
            .andExpect(jsonPath("$.myPerformanceRating").value(4.6));

        // Employee cannot access Admin or Manager dashboards
        mockMvc.perform(get("/api/dashboard/admin").header("Authorization", "Bearer " + emp1Token))
            .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/dashboard/manager").header("Authorization", "Bearer " + emp1Token))
            .andExpect(status().isForbidden());
    }

    @Test
    @Order(9)
    void logoutRevokesJwtToken() throws Exception {
        JsonNode login = postJson("/api/auth/login", Map.of(
            "email", "emp2@test.worksphere",
            "password", "SecurePass1!"
        ), null, 200);
        String token = login.get("token").asText();

        mockMvc.perform(post("/api/auth/logout").header("Authorization", "Bearer " + token))
            .andExpect(status().isOk());

        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
            .andExpect(status().isUnauthorized());
    }

    @Test
    @Order(10)
    void deleteTaskEnforcesAuthAndReturns204Or404() throws Exception {
        // Deleting a non-existent task returns 404 Not Found
        mockMvc.perform(delete("/api/tasks/999999")
                .header("Authorization", "Bearer " + managerToken))
            .andExpect(status().isNotFound());

        // Unrelated employee cannot delete task
        mockMvc.perform(delete("/api/tasks/" + taskId)
                .header("Authorization", "Bearer " + emp2Token))
            .andExpect(status().isForbidden());

        // Authorized manager deletes task and receives 204 No Content
        mockMvc.perform(delete("/api/tasks/" + taskId)
                .header("Authorization", "Bearer " + managerToken))
            .andExpect(status().isNoContent());

        // Confirm task no longer exists
        mockMvc.perform(get("/api/tasks/" + taskId)
                .header("Authorization", "Bearer " + managerToken))
            .andExpect(status().isNotFound());
    }

    @Test
    @Order(11)
    void projectCrudSupportsAliasesPreservesFieldsAndReturns204() throws Exception {
        LocalDate start = LocalDate.now();
        LocalDate end = start.plusDays(45);

        // Create using projectName & endDate aliases
        JsonNode created = postJson("/api/projects", Map.of(
            "projectName", "Portal Redesign",
            "description", "Modernize client dashboard UI",
            "startDate", start.toString(),
            "endDate", end.toString(),
            "status", "ACTIVE",
            "progress", 35,
            "teamId", teamId,
            "memberIds", List.of(emp1Id)
        ), managerToken, 201);
        Long newProjectId = created.get("id").asLong();

        // Response exposes both name/projectName and deadline/endDate
        mockMvc.perform(get("/api/projects/" + newProjectId)
                .header("Authorization", "Bearer " + managerToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.projectName").value("Portal Redesign"))
            .andExpect(jsonPath("$.endDate").value(end.toString()));

        // Update WITHOUT teamId/memberIds/progress — existing values preserved
        mockMvc.perform(put("/api/projects/" + newProjectId)
                .header("Authorization", "Bearer " + managerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "projectName", "Portal Redesign v2",
                    "description", "Updated scope",
                    "startDate", start.toString(),
                    "endDate", end.plusDays(15).toString(),
                    "status", "IN_REVIEW"
                ))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.projectName").value("Portal Redesign v2"))
            .andExpect(jsonPath("$.status").value("IN_REVIEW"))
            .andExpect(jsonPath("$.progress").value(35))
            .andExpect(jsonPath("$.teamId").value(teamId));

        // Non-existent project returns 404
        mockMvc.perform(get("/api/projects/999999")
                .header("Authorization", "Bearer " + managerToken))
            .andExpect(status().isNotFound());

        // Authorized manager deletes project -> 204 No Content
        mockMvc.perform(delete("/api/projects/" + newProjectId)
                .header("Authorization", "Bearer " + managerToken))
            .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/projects/" + newProjectId)
                .header("Authorization", "Bearer " + managerToken))
            .andExpect(status().isNotFound());
    }

    @Test
    @Order(12)
    void profileEmailChangePasswordAndTeamUserCrudWork() throws Exception {
        // Profile email update keeps the SAME JWT valid (uid claim lookup)
        mockMvc.perform(put("/api/auth/profile")
                .header("Authorization", "Bearer " + emp2Token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "name", "Employee Two Updated",
                    "email", "emp2.updated@test.worksphere",
                    "jobTitle", "Senior QA"
                ))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.email").value("emp2.updated@test.worksphere"));

        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + emp2Token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.name").value("Employee Two Updated"));

        // Change password rejects wrong current password, then updates cleanly
        mockMvc.perform(put("/api/auth/change-password")
                .header("Authorization", "Bearer " + emp2Token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "currentPassword", "WrongPass",
                    "newPassword", "NewSecurePass2!"
                ))))
            .andExpect(status().isBadRequest());

        mockMvc.perform(put("/api/auth/change-password")
                .header("Authorization", "Bearer " + emp2Token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "currentPassword", "SecurePass1!",
                    "newPassword", "NewSecurePass2!"
                ))))
            .andExpect(status().isOk());

        // Manager cannot review unrelated employee NOT on their team/projects
        mockMvc.perform(post("/api/performance/review")
                .header("Authorization", "Bearer " + managerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "employeeId", emp2Id,
                    "taskCompletionRating", 4,
                    "workQualityRating", 4,
                    "communicationRating", 4,
                    "teamworkRating", 4,
                    "deadlineManagementRating", 4,
                    "feedback", "Outside my team"
                ))))
            .andExpect(status().isForbidden());

        // List endpoints return 200 OK
        mockMvc.perform(get("/api/projects").header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk());
        mockMvc.perform(get("/api/performance").header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk());
        mockMvc.perform(get("/api/teams").header("Authorization", "Bearer " + managerToken))
            .andExpect(status().isOk());
        mockMvc.perform(get("/api/teams/" + teamId).header("Authorization", "Bearer " + managerToken))
            .andExpect(status().isOk());

        // Update and delete a team
        JsonNode tempTeam = postJson("/api/teams", Map.of(
            "name", "Temp Squad",
            "description", "Temporary"
        ), managerToken, 201);
        Long tempTeamId = tempTeam.get("id").asLong();

        mockMvc.perform(put("/api/teams/" + tempTeamId)
                .header("Authorization", "Bearer " + managerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "name", "Temp Squad Renamed",
                    "description", "Updated"
                ))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.name").value("Temp Squad Renamed"));

        mockMvc.perform(delete("/api/teams/" + tempTeamId)
                .header("Authorization", "Bearer " + managerToken))
            .andExpect(status().isOk());

        // Admin creates, updates (deactivates), blocks login, then deletes a user
        JsonNode tempUser = postJson("/api/users", Map.of(
            "name", "Temp User",
            "email", "temp@test.worksphere",
            "password", "TempPass1!",
            "role", "EMPLOYEE",
            "jobTitle", "Intern"
        ), adminToken, 201);
        Long tempUserId = tempUser.get("id").asLong();

        mockMvc.perform(put("/api/users/" + tempUserId)
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "name", "Temp User Disabled",
                    "email", "temp@test.worksphere",
                    "role", "EMPLOYEE",
                    "active", false
                ))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.active").value(false));

        mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "email", "temp@test.worksphere",
                    "password", "TempPass1!"
                ))))
            .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/users/" + tempUserId)
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk());
    }

    @Test
    @Order(13)
    void teamRbacDuplicatePreventionAndCrossManagerIsolation() throws Exception {
        // Admin creates a team with duplicate member IDs — cleanly deduplicated, no 500 error
        JsonNode adminTeam = postJson("/api/teams", Map.of(
            "name", "Executive Ops",
            "description", "Admin-only private squad",
            "memberIds", List.of(emp2Id, emp2Id)
        ), adminToken, 201);
        Long adminTeamId = adminTeam.get("id").asLong();
        // Admin + emp2 (deduplicated) = 2 members
        mockMvc.perform(get("/api/teams/" + adminTeamId).header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.members", hasSize(2)));

        // Manager CANNOT view, edit, delete, or link a project to Admin's private team
        mockMvc.perform(get("/api/teams/" + adminTeamId).header("Authorization", "Bearer " + managerToken))
            .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/teams/" + adminTeamId)
                .header("Authorization", "Bearer " + managerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("name", "Hijacked"))))
            .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/teams/" + adminTeamId).header("Authorization", "Bearer " + managerToken))
            .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/projects")
                .header("Authorization", "Bearer " + managerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "name", "Unauthorized Link",
                    "description", "Should be rejected",
                    "startDate", LocalDate.now().toString(),
                    "deadline", LocalDate.now().plusDays(10).toString(),
                    "teamId", adminTeamId
                ))))
            .andExpect(status().isForbidden());

        // Manager CANNOT assign a task to unrelated emp2 (not on manager's team or projects)
        mockMvc.perform(post("/api/tasks")
                .header("Authorization", "Bearer " + managerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "title", "Unauthorized Task",
                    "description", "Should be blocked",
                    "dueDate", LocalDate.now().plusDays(5).toString(),
                    "assigneeId", emp2Id
                ))))
            .andExpect(status().isForbidden());

        // Employee 1 sees only their own team (teamId), NOT adminTeamId
        mockMvc.perform(get("/api/teams").header("Authorization", "Bearer " + emp1Token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(1)))
            .andExpect(jsonPath("$[0].id").value(teamId));
        mockMvc.perform(get("/api/teams/" + adminTeamId).header("Authorization", "Bearer " + emp1Token))
            .andExpect(status().isForbidden());

        // Employee 2 cannot edit or delete Executive Ops team
        mockMvc.perform(put("/api/teams/" + adminTeamId)
                .header("Authorization", "Bearer " + emp2Token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("name", "Emp Edit"))))
            .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/teams/" + adminTeamId).header("Authorization", "Bearer " + emp2Token))
            .andExpect(status().isForbidden());

        // Admin cleans up Executive Ops team
        mockMvc.perform(delete("/api/teams/" + adminTeamId).header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk());
    }

    private JsonNode postJson(String url, Object body, String bearerToken, int expectedStatus) throws Exception {
        var req = post(url)
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(body));
        if (bearerToken != null) {
            req.header("Authorization", "Bearer " + bearerToken);
        }
        MvcResult result = mockMvc.perform(req)
            .andExpect(status().is(expectedStatus))
            .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }
}
