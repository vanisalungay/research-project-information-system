package com.rpis.backend.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * One entry of the append-only audit trail of an endorsement request. Rows are only
 * inserted; the actor is always taken from the authenticated principal, never the request
 * body. A null {@link #endorsementRequestId} marks an account-level event (Dean role
 * assigned/revoked, or Dean college changed).
 */
@Entity
@Table(name = "endorsement_request_events")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class EndorsementRequestEvent {

    public static final String TYPE_CREATED = "CREATED";
    public static final String TYPE_ASSIGNED = "ASSIGNED";
    public static final String TYPE_APPROVED = "APPROVED";
    public static final String TYPE_REJECTED = "REJECTED";
    public static final String TYPE_LETTER_GENERATED = "LETTER_GENERATED";
    public static final String TYPE_LETTER_REISSUED = "LETTER_REISSUED";
    public static final String TYPE_CERTIFICATION_CREATED = "CERTIFICATION_CREATED";
    public static final String TYPE_PROPOSAL_LINKED = "PROPOSAL_LINKED";
    public static final String TYPE_DEAN_ROLE_ASSIGNED = "DEAN_ROLE_ASSIGNED";
    public static final String TYPE_DEAN_ROLE_REVOKED = "DEAN_ROLE_REVOKED";
    public static final String TYPE_DEAN_SCOPE_CHANGED = "DEAN_SCOPE_CHANGED";
    public static final String TYPE_DEAN_ROLE_REPLACED = "DEAN_ROLE_REPLACED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "endorsement_request_id")
    private Long endorsementRequestId;

    @Column(name = "event_type", nullable = false)
    private String eventType;

    @Column(name = "actor_id")
    private Long actorId;

    @Column(name = "actor_name")
    private String actorName;

    @Column(name = "actor_role")
    private String actorRole;

    @Column(columnDefinition = "TEXT")
    private String detail;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
