package com.worksphere.entity;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

@Entity
@Table(name = "help_messages")
public class HelpMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "request_id", nullable = false)
    private HelpRequest request;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "sender_id", nullable = false)
    private User sender;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String body;

    @Column(name = "read_by_requester", nullable = false)
    private boolean readByRequester = false;

    @Column(name = "read_by_helper", nullable = false)
    private boolean readByHelper = false;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @PrePersist
    void onCreate() {
        this.createdAt = OffsetDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public HelpRequest getRequest() { return request; }
    public void setRequest(HelpRequest request) { this.request = request; }

    public User getSender() { return sender; }
    public void setSender(User sender) { this.sender = sender; }

    public String getBody() { return body; }
    public void setBody(String body) { this.body = body; }

    public boolean isReadByRequester() { return readByRequester; }
    public void setReadByRequester(boolean readByRequester) { this.readByRequester = readByRequester; }

    public boolean isReadByHelper() { return readByHelper; }
    public void setReadByHelper(boolean readByHelper) { this.readByHelper = readByHelper; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
}
