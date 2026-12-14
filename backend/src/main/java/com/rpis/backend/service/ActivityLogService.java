package com.rpis.backend.service;

import com.rpis.backend.dto.ActivityLogPageResponse;
import com.rpis.backend.model.ActivityLog;
import com.rpis.backend.model.User;
import com.rpis.backend.repository.ActivityLogRepository;
import com.rpis.backend.repository.UserRepository;
import com.rpis.backend.security.CurrentUser;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Activity history of the authenticated administrator: the actor is read from the Spring
 * Security context (never a request body) and reads are scoped to that principal.
 * Recording joins the caller's transaction, so a rolled-back action leaves no log and a
 * refused audit insert fails the operation. The action/module vocabulary must stay in
 * sync with the database CHECK constraints via {@code ActivityLogConstraintCoverageTest}.
 * Passwords, tokens and signatures are never recorded.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ActivityLogService {

    static final int DEFAULT_PAGE_SIZE = 10;

    /** Caps one request so it cannot pull the whole history. */
    static final int MAX_PAGE_SIZE = 100;

    private final ActivityLogRepository activityLogRepository;
    private final UserRepository userRepository;
    private final CurrentUser currentUser;

    @Transactional
    public void success(String action, String module, String description, String details) {
        record(action, module, description, details, ActivityLog.STATUS_SUCCESS);
    }

    @Transactional
    public void failed(String action, String module, String description, String details) {
        record(action, module, description, details, ActivityLog.STATUS_FAILED);
    }

    private void record(String action, String module, String description, String details,
            String status) {
        try {
            Long actorId = currentUser.getUserId();
            if (actorId == null) {
                // Background or seeding work has no signed-in actor to attribute.
                return;
            }
            ActivityLog entry = new ActivityLog();
            entry.setUserId(actorId);
            entry.setUserName(userRepository.findById(actorId).map(User::getName).orElse(null));
            entry.setAction(action);
            entry.setModule(module);
            entry.setDescription(description);
            entry.setDetails(details);
            entry.setStatus(status == null ? ActivityLog.STATUS_SUCCESS : status);
            activityLogRepository.save(entry);
        } catch (Exception e) {
            // The row shares the caller's transaction, so this normally means the action
            // is about to roll back with it.
            log.warn("Could not record the activity '{}' ({}): {}", action, module, e.getMessage());
        }
    }

    /** One page of the caller's own history, newest first; dates are inclusive. */
    @Transactional(readOnly = true)
    public ActivityLogPageResponse page(String search, String module, String status,
            LocalDate from, LocalDate to, Integer page, Integer size) {
        Long actorId = currentUser.requireUserId();
        Pageable pageable = PageRequest.of(page == null || page < 0 ? 0 : page, clampSize(size),
                Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by(Sort.Direction.DESC, "id")));

        Specification<ActivityLog> specification = (root, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            // The scope is not a filter the caller can drop: it is always the first term.
            predicates.add(builder.equal(root.get("userId"), actorId));

            String term = trimToNull(search);
            if (term != null) {
                String pattern = "%" + term.toLowerCase(Locale.ROOT) + "%";
                predicates.add(builder.or(
                        builder.like(builder.lower(root.get("description")), pattern),
                        builder.like(builder.lower(root.get("module")), pattern)));
            }
            String moduleFilter = trimToNull(module);
            if (moduleFilter != null) {
                predicates.add(builder.equal(builder.lower(root.get("module")),
                        moduleFilter.toLowerCase(Locale.ROOT)));
            }
            String statusFilter = trimToNull(status);
            if (statusFilter != null) {
                predicates.add(builder.equal(builder.upper(root.get("status")),
                        statusFilter.toUpperCase(Locale.ROOT)));
            }
            if (from != null) {
                predicates.add(builder.greaterThanOrEqualTo(root.get("createdAt"),
                        from.atStartOfDay()));
            }
            if (to != null) {
                // Inclusive of the whole closing day, so a "to" of today shows today's rows.
                predicates.add(builder.lessThan(root.get("createdAt"),
                        to.plusDays(1).atStartOfDay()));
            }
            return builder.and(predicates.toArray(new Predicate[0]));
        };

        return ActivityLogPageResponse.of(activityLogRepository.findAll(specification, pageable));
    }

    /** Distinct modules present in the caller's entries. */
    @Transactional(readOnly = true)
    public List<String> modules() {
        return activityLogRepository.findDistinctModulesForUser(currentUser.requireUserId());
    }

    /** Returns 404 for another administrator's entry so its existence is not confirmed. */
    @Transactional(readOnly = true)
    public ActivityLog find(Long id) {
        Long actorId = currentUser.requireUserId();
        return activityLogRepository.findByIdAndUserId(id, actorId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Activity not found."));
    }

    /** Lets callers compare the actor with the record being changed (own vs. someone else's profile). */
    public Long currentActorId() {
        return currentUser.getUserId();
    }

    private int clampSize(Integer size) {
        if (size == null || size <= 0) {
            return DEFAULT_PAGE_SIZE;
        }
        return Math.min(size, MAX_PAGE_SIZE);
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
