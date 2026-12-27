package com.worksphere.entity;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

@Entity
@Table(name = "help_requests")
public class HelpRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 180)
    private String title;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "project_id")
    private Project project;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "requester_id", nullable = false)
    private User requester;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Enums.HelpCategory category = Enums.HelpCategory.OTHER;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Enums.HelpPriority priority = Enums.HelpPriority.MEDIUM;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Enums.HelpStatus status = Enums.HelpStatus.OPEN;

    @Enumerated(EnumType.STRING)
    @Column(name = "preferred_contact", nullable = false, length = 15)
    private Enums.HelpContactMethod preferredContact = Enums.HelpContactMethod.CHAT;

    @Column(name = "share_phone", nullable = false)
    private boolean sharePhone = false;

    @Column(name = "resolution_suggested", nullable = false)
    private boolean resolutionSuggested = false;

    @Column(name = "resolution_note", columnDefinition = "TEXT")
    private String resolutionNote;

    @Column(name = "resolved_at")
    private OffsetDateTime resolvedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @PrePersist
    void onCreate() {
        OffsetDateTime now = OffsetDateTime.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = OffsetDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public Project getProject() { return project; }
    public void setProject(Project project) { this.project = project; }

    public User getRequester() { return requester; }
    public void setRequester(User requester) { this.requester = requester; }

    public Enums.HelpCategory getCategory() { return category; }
    public void setCategory(Enums.HelpCategory category) { this.category = category; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public Enums.HelpPriority getPriority() { return priority; }
    public void setPriority(Enums.HelpPriority priority) { this.priority = priority; }

    public Enums.HelpStatus getStatus() { return status; }
    public void setStatus(Enums.HelpStatus status) { this.status = status; }

    public Enums.HelpContactMethod getPreferredContact() { return preferredContact; }
    public void setPreferredContact(Enums.HelpContactMethod preferredContact) { this.preferredContact = preferredContact; }

    public boolean isSharePhone() { return sharePhone; }
    public void setSharePhone(boolean sharePhone) { this.sharePhone = sharePhone; }

    public boolean isResolutionSuggested() { return resolutionSuggested; }
    public void setResolutionSuggested(boolean resolutionSuggested) { this.resolutionSuggested = resolutionSuggested; }

    public String getResolutionNote() { return resolutionNote; }
    public void setResolutionNote(String resolutionNote) { this.resolutionNote = resolutionNote; }

    public OffsetDateTime getResolvedAt() { return resolvedAt; }
    public void setResolvedAt(OffsetDateTime resolvedAt) { this.resolvedAt = resolvedAt; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
}
