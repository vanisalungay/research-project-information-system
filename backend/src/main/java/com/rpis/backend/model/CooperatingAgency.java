package com.rpis.backend.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * One cooperating agency of the shared RPIS directory, reusable across proposals and
 * never deleted when unchecked on a proposal. Duplicate rows are prevented by the
 * case-insensitive unique index {@code uk_cooperating_agencies_name_lower}.
 */
@Entity
@Table(name = "cooperating_agencies")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CooperatingAgency {

    public static final int NAME_MAX_LENGTH = 200;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "name", nullable = false, length = NAME_MAX_LENGTH)
    private String name;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
