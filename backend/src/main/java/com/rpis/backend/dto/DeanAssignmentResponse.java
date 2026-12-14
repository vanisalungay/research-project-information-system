package com.rpis.backend.dto;

import com.rpis.backend.model.DeanAssignment;
import com.rpis.backend.model.User;
import lombok.Data;

import java.time.LocalDateTime;

/** One Dean appointment (current or former) as shown in Dean Role Management. */
@Data
public class DeanAssignmentResponse {

    private Long id;
    private Long userId;
    private String name;
    private String email;
    private String assignedCollege;
    private String designation;
    private String status;
    private LocalDateTime dateAssigned;
    private LocalDateTime dateRevoked;
    private String createdByName;
    private String revokedByName;

    /**
     * The live account is the source of truth for current name and email; the
     * appointment snapshot is the fallback when the account is missing.
     */
    public static DeanAssignmentResponse of(DeanAssignment assignment, User account) {
        DeanAssignmentResponse response = new DeanAssignmentResponse();
        response.id = assignment.getId();
        response.userId = assignment.getUserId();
        response.name = account != null ? account.getName() : assignment.getDeanName();
        response.email = account != null ? account.getEmail() : assignment.getDeanEmail();
        response.assignedCollege = assignment.getAssignedCollege();
        response.designation = assignment.getDesignation();
        response.status = assignment.getStatus();
        response.dateAssigned = assignment.getDateAssigned();
        response.dateRevoked = assignment.getDateRevoked();
        response.createdByName = assignment.getCreatedByName();
        response.revokedByName = assignment.getRevokedByName();
        return response;
    }
}
