package com.worksphere.entity;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

@Entity
@Table(name = "help_ratings")
public class HelpRating {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "session_id", nullable = false, unique = true)
    private HelpSession session;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "request_id", nullable = false)
    private HelpRequest request;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "requester_id", nullable = false)
    private User requester;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "helper_id", nullable = false)
    private User helper;

    @Column(name = "overall_rating", nullable = false)
    private int overallRating;

    @Column(name = "communication_rating", nullable = false)
    private int communicationRating;

    @Column(name = "problem_solving_rating", nullable = false)
    private int problemSolvingRating;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String review;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @PrePersist
    void onCreate() {
        this.createdAt = OffsetDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public HelpSession getSession() { return session; }
    public void setSession(HelpSession session) { this.session = session; }

    public HelpRequest getRequest() { return request; }
    public void setRequest(HelpRequest request) { this.request = request; }

    public User getRequester() { return requester; }
    public void setRequester(User requester) { this.requester = requester; }

    public User getHelper() { return helper; }
    public void setHelper(User helper) { this.helper = helper; }

    public int getOverallRating() { return overallRating; }
    public void setOverallRating(int overallRating) { this.overallRating = overallRating; }

    public int getCommunicationRating() { return communicationRating; }
    public void setCommunicationRating(int communicationRating) { this.communicationRating = communicationRating; }

    public int getProblemSolvingRating() { return problemSolvingRating; }
    public void setProblemSolvingRating(int problemSolvingRating) { this.problemSolvingRating = problemSolvingRating; }

    public String getReview() { return review; }
    public void setReview(String review) { this.review = review; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
}
