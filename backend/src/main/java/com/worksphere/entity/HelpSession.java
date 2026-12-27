package com.worksphere.entity;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

@Entity
@Table(name = "help_sessions")
public class HelpSession {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "request_id", nullable = false, unique = true)
    private HelpRequest request;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "helper_id", nullable = false)
    private User helper;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Enums.HelpSessionStatus status = Enums.HelpSessionStatus.ACTIVE;

    @Column(name = "accepted_at", nullable = false, updatable = false)
    private OffsetDateTime acceptedAt;

    @Column(name = "completed_at")
    private OffsetDateTime completedAt;

    @PrePersist
    void onCreate() {
        this.acceptedAt = OffsetDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public HelpRequest getRequest() { return request; }
    public void setRequest(HelpRequest request) { this.request = request; }

    public User getHelper() { return helper; }
    public void setHelper(User helper) { this.helper = helper; }

    public Enums.HelpSessionStatus getStatus() { return status; }
    public void setStatus(Enums.HelpSessionStatus status) { this.status = status; }

    public OffsetDateTime getAcceptedAt() { return acceptedAt; }
    public OffsetDateTime getCompletedAt() { return completedAt; }
    public void setCompletedAt(OffsetDateTime completedAt) { this.completedAt = completedAt; }
}
