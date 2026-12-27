package com.worksphere.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.worksphere.entity.Enums;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * Clean Java 21 record DTOs for all WorkSphere API requests and responses.
 */
public final class ApiDtos {

    private ApiDtos() {}

    // ---------------- AUTH ----------------
    public record RegisterRequest(
        @NotBlank @Size(min = 2, max = 120) String name,
        @NotBlank @Email @Size(max = 180) String email,
        @NotBlank @Size(min = 6, max = 100) String password,
        Enums.RoleName role,
        @Size(max = 120) String jobTitle
    ) {}

    public record LoginRequest(
        @NotBlank @Email String email,
        @NotBlank String password
    ) {}

    public record AuthResponse(
        String token,
        String tokenType,
        UserDto user
    ) {}

    public record ProfileUpdateRequest(
        @NotBlank @Size(min = 2, max = 120) String name,
        @NotBlank @Email @Size(max = 180) String email,
        @Size(max = 120) String jobTitle,
        @Size(max = 40) String phone,
        String bio,
        @Size(max = 20) String avatarColor,
        String photo
    ) {}

    public record ChangePasswordRequest(
        @NotBlank String currentPassword,
        @NotBlank @Size(min = 6, max = 100) String newPassword
    ) {}

    // ---------------- USERS ----------------
    public record UserRequest(
        @NotBlank @Size(min = 2, max = 120) String name,
        @NotBlank @Email @Size(max = 180) String email,
        @Size(min = 6, max = 100) String password,
        @NotNull Enums.RoleName role,
        @Size(max = 120) String jobTitle,
        @Size(max = 40) String phone,
        String bio,
        @Size(max = 20) String avatarColor,
        String photo,
        Boolean active
    ) {}

    public record UserDto(
        Long id,
        String name,
        String email,
        Enums.RoleName role,
        String jobTitle,
        String phone,
        String bio,
        String avatarColor,
        String photo,
        boolean active,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
    ) {}

    public record AssignableUserDto(
        Long id,
        String name,
        String email,
        Enums.RoleName role,
        String jobTitle,
        String avatarColor,
        String photo
    ) {}

    // ---------------- TEAMS ----------------
    public record TeamRequest(
        @NotBlank @Size(min = 2, max = 120) String name,
        String description,
        Long managerId,
        List<Long> memberIds
    ) {}

    public record TeamDto(
        Long id,
        String name,
        String description,
        UserDto manager,
        List<UserDto> members,
        List<Long> projectIds,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
    ) {}

    // ---------------- PROJECTS ----------------
    public record ProjectRequest(
        @JsonAlias("projectName") @NotBlank @Size(min = 2, max = 150) String name,
        @NotBlank String description,
        Enums.ProjectStatus status,
        @Min(0) @Max(100) Integer progress,
        @NotNull LocalDate startDate,
        @JsonAlias("endDate") @NotNull LocalDate deadline,
        Long managerId,
        Long teamId,
        List<Long> memberIds
    ) {}

    public record ProjectDto(
        Long id,
        String name,
        String description,
        Enums.ProjectStatus status,
        int progress,
        LocalDate startDate,
        LocalDate deadline,
        UserDto manager,
        Long teamId,
        String teamName,
        List<UserDto> members,
        int taskCount,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
    ) {
        @JsonProperty("projectName")
        public String projectName() { return name; }

        @JsonProperty("endDate")
        public LocalDate endDate() { return deadline; }
    }

    // ---------------- TASKS ----------------
    public record TaskRequest(
        @NotBlank @Size(min = 2, max = 180) String title,
        @NotBlank String description,
        Enums.TaskPriority priority,
        Enums.TaskStatus status,
        @NotNull LocalDate dueDate,
        Long assigneeId,
        Long projectId,
        Boolean clearProject
    ) {}

    public record TaskDto(
        Long id,
        String title,
        String description,
        Enums.TaskPriority priority,
        Enums.TaskStatus status,
        LocalDate dueDate,
        UserDto assignee,
        Long projectId,
        String projectName,
        Long createdById,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
    ) {}

    // ---------------- PERFORMANCE ----------------
    public record PerformanceReviewRequest(
        @NotNull Long employeeId,
        @NotNull @Min(1) @Max(5) Integer taskCompletionRating,
        @NotNull @Min(1) @Max(5) Integer workQualityRating,
        @NotNull @Min(1) @Max(5) Integer communicationRating,
        @NotNull @Min(1) @Max(5) Integer teamworkRating,
        @NotNull @Min(1) @Max(5) Integer deadlineManagementRating,
        @Size(max = 50) String category,
        @NotBlank String feedback,
        LocalDate reviewDate
    ) {}

    public record SelfAssessmentRequest(
        @NotNull @Min(1) @Max(5) Integer taskCompletionRating,
        @NotNull @Min(1) @Max(5) Integer workQualityRating,
        @NotNull @Min(1) @Max(5) Integer communicationRating,
        @NotNull @Min(1) @Max(5) Integer teamworkRating,
        @NotNull @Min(1) @Max(5) Integer deadlineManagementRating,
        @Size(max = 50) String category,
        @NotBlank String feedback,
        LocalDate reviewDate
    ) {}

    public record PerformanceReviewDto(
        Long id,
        UserDto employee,
        UserDto reviewer,
        Enums.ReviewType reviewType,
        int taskCompletionRating,
        int workQualityRating,
        int communicationRating,
        int teamworkRating,
        int deadlineManagementRating,
        BigDecimal overallRating,
        String category,
        String feedback,
        LocalDate reviewDate,
        OffsetDateTime createdAt
    ) {}

    // ---------------- DASHBOARDS ----------------
    public record AdminDashboardDto(
        long totalUsers,
        long totalManagers,
        long totalEmployees,
        long totalTeams,
        long totalProjects,
        long totalTasks,
        long completedTasks,
        long pendingTasks
    ) {}

    public record ManagerDashboardDto(
        long totalTeamMembers,
        long myTeams,
        long assignedProjects,
        long totalTasks,
        long completedTasks,
        long pendingTasks,
        long overdueTasks
    ) {}

    public record EmployeeDashboardDto(
        long myAssignedTasks,
        long pendingTasks,
        long inProgressTasks,
        long completedTasks,
        long myProjects,
        long myTeams,
        BigDecimal myPerformanceRating
    ) {}

    // ---------------- COMMON ----------------
    public record MessageResponse(String message) {}

    public record ErrorResponse(
        OffsetDateTime timestamp,
        int status,
        String error,
        String message
    ) {}
}
