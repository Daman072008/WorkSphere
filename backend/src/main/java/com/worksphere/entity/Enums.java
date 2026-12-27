package com.worksphere.entity;

/**
 * Shared domain enums for WorkSphere roles, statuses, priorities, and reviews.
 */
public final class Enums {

    private Enums() {}

    public enum RoleName {
        ADMIN,
        MANAGER,
        EMPLOYEE
    }

    public enum ProjectStatus {
        ACTIVE,
        IN_REVIEW,
        ON_HOLD,
        COMPLETED
    }

    public enum TaskPriority {
        HIGH,
        MEDIUM,
        LOW
    }

    public enum TaskStatus {
        TO_DO,
        IN_PROGRESS,
        DONE
    }

    public enum ReviewType {
        MANAGER_REVIEW,
        SELF_ASSESSMENT
    }

    public enum HelpCategory {
        TECHNICAL_ISSUE,
        CODING_HELP,
        PROJECT_RELATED_ISSUE,
        DATABASE_ISSUE,
        FRONTEND_ISSUE,
        BACKEND_ISSUE,
        OTHER
    }

    public enum HelpPriority {
        LOW,
        MEDIUM,
        HIGH
    }

    public enum HelpStatus {
        OPEN,
        IN_PROGRESS,
        RESOLVED,
        CLOSED
    }

    public enum HelpContactMethod {
        CHAT,
        PHONE
    }

    public enum HelpSessionStatus {
        ACTIVE,
        COMPLETED
    }
}
