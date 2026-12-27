package com.worksphere.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

@Entity
@Table(name = "performance_reviews")
public class PerformanceReview {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "employee_id", nullable = false)
    private User employee;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "reviewer_id", nullable = false)
    private User reviewer;

    @Enumerated(EnumType.STRING)
    @Column(name = "review_type", nullable = false, length = 25)
    private Enums.ReviewType reviewType;

    @Column(name = "task_completion_rating", nullable = false)
    private int taskCompletionRating;

    @Column(name = "work_quality_rating", nullable = false)
    private int workQualityRating;

    @Column(name = "communication_rating", nullable = false)
    private int communicationRating;

    @Column(name = "teamwork_rating", nullable = false)
    private int teamworkRating;

    @Column(name = "deadline_management_rating", nullable = false)
    private int deadlineManagementRating;

    @Column(name = "overall_rating", nullable = false, precision = 3, scale = 2)
    private BigDecimal overallRating;

    @Column(nullable = false, length = 50)
    private String category = "Overall";

    @Column(nullable = false, columnDefinition = "TEXT")
    private String feedback;

    @Column(name = "review_date", nullable = false)
    private LocalDate reviewDate;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @PrePersist
    void onCreate() {
        OffsetDateTime now = OffsetDateTime.now();
        this.createdAt = now;
        this.updatedAt = now;
        if (this.reviewDate == null) {
            this.reviewDate = LocalDate.now();
        }
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = OffsetDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public User getEmployee() { return employee; }
    public void setEmployee(User employee) { this.employee = employee; }

    public User getReviewer() { return reviewer; }
    public void setReviewer(User reviewer) { this.reviewer = reviewer; }

    public Enums.ReviewType getReviewType() { return reviewType; }
    public void setReviewType(Enums.ReviewType reviewType) { this.reviewType = reviewType; }

    public int getTaskCompletionRating() { return taskCompletionRating; }
    public void setTaskCompletionRating(int taskCompletionRating) { this.taskCompletionRating = taskCompletionRating; }

    public int getWorkQualityRating() { return workQualityRating; }
    public void setWorkQualityRating(int workQualityRating) { this.workQualityRating = workQualityRating; }

    public int getCommunicationRating() { return communicationRating; }
    public void setCommunicationRating(int communicationRating) { this.communicationRating = communicationRating; }

    public int getTeamworkRating() { return teamworkRating; }
    public void setTeamworkRating(int teamworkRating) { this.teamworkRating = teamworkRating; }

    public int getDeadlineManagementRating() { return deadlineManagementRating; }
    public void setDeadlineManagementRating(int deadlineManagementRating) { this.deadlineManagementRating = deadlineManagementRating; }

    public BigDecimal getOverallRating() { return overallRating; }
    public void setOverallRating(BigDecimal overallRating) { this.overallRating = overallRating; }

    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }

    public String getFeedback() { return feedback; }
    public void setFeedback(String feedback) { this.feedback = feedback; }

    public LocalDate getReviewDate() { return reviewDate; }
    public void setReviewDate(LocalDate reviewDate) { this.reviewDate = reviewDate; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
}
