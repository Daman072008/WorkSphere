package com.worksphere.mapper;

import com.worksphere.dto.ApiDtos.*;
import com.worksphere.entity.*;
import java.util.Comparator;
import java.util.List;

/**
 * Simple manual mapper converting JPA entities to safe API DTOs
 * (never exposes password hashes or Hibernate proxy internals).
 */
public final class EntityMapper {

    private EntityMapper() {}

    public static UserDto toUserDto(User u) {
        if (u == null) return null;
        return new UserDto(
            u.getId(),
            u.getName(),
            u.getEmail(),
            u.getRole().getName(),
            u.getJobTitle(),
            u.getPhone(),
            u.getBio(),
            u.getAvatarColor(),
            u.getPhoto(),
            u.isActive(),
            u.getCreatedAt(),
            u.getUpdatedAt()
        );
    }

    public static AssignableUserDto toAssignableUserDto(User u) {
        if (u == null) return null;
        return new AssignableUserDto(
            u.getId(),
            u.getName(),
            u.getEmail(),
            u.getRole().getName(),
            u.getJobTitle(),
            u.getAvatarColor(),
            u.getPhoto()
        );
    }

    public static TeamDto toTeamDto(Team t, List<Long> projectIds) {
        List<UserDto> members = t.getMembers().stream()
            .sorted(Comparator.comparing(User::getName))
            .map(EntityMapper::toUserDto)
            .toList();
        return new TeamDto(
            t.getId(),
            t.getName(),
            t.getDescription(),
            toUserDto(t.getManager()),
            members,
            projectIds,
            t.getCreatedAt(),
            t.getUpdatedAt()
        );
    }

    public static ProjectDto toProjectDto(Project p, int taskCount) {
        List<UserDto> members = p.getMembers().stream()
            .sorted(Comparator.comparing(User::getName))
            .map(EntityMapper::toUserDto)
            .toList();
        return new ProjectDto(
            p.getId(),
            p.getName(),
            p.getDescription(),
            p.getStatus(),
            p.getProgress(),
            p.getStartDate(),
            p.getDeadline(),
            toUserDto(p.getManager()),
            p.getTeam() != null ? p.getTeam().getId() : null,
            p.getTeam() != null ? p.getTeam().getName() : null,
            members,
            taskCount,
            p.getCreatedAt(),
            p.getUpdatedAt()
        );
    }

    public static TaskDto toTaskDto(Task t) {
        return new TaskDto(
            t.getId(),
            t.getTitle(),
            t.getDescription(),
            t.getPriority(),
            t.getStatus(),
            t.getDueDate(),
            toUserDto(t.getAssignee()),
            t.getProject() != null ? t.getProject().getId() : null,
            t.getProject() != null ? t.getProject().getName() : null,
            t.getCreatedBy() != null ? t.getCreatedBy().getId() : null,
            t.getCreatedAt(),
            t.getUpdatedAt()
        );
    }

    public static PerformanceReviewDto toReviewDto(PerformanceReview r) {
        return new PerformanceReviewDto(
            r.getId(),
            toUserDto(r.getEmployee()),
            toUserDto(r.getReviewer()),
            r.getReviewType(),
            r.getTaskCompletionRating(),
            r.getWorkQualityRating(),
            r.getCommunicationRating(),
            r.getTeamworkRating(),
            r.getDeadlineManagementRating(),
            r.getOverallRating(),
            r.getCategory(),
            r.getFeedback(),
            r.getReviewDate(),
            r.getCreatedAt()
        );
    }
}
