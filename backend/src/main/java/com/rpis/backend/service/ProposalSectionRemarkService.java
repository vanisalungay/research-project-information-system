package com.rpis.backend.service;

import com.rpis.backend.dto.FieldRemarkRequest;
import com.rpis.backend.dto.ProposalSectionRemarksResponse;
import com.rpis.backend.dto.SectionRemarkDTO;
import com.rpis.backend.model.Proposal;
import com.rpis.backend.model.ProposalSectionRemark;
import com.rpis.backend.model.User;
import com.rpis.backend.repository.ProposalSectionRemarkRepository;
import com.rpis.backend.repository.UserRepository;
import com.rpis.backend.security.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Persistence and read model for section- and field-level revision remarks.
 *
 * <p>One revision cycle is one round. Writes append to the open round (creating round 1
 * when none is open); {@link #closeActiveRound(Proposal)} closes it on resubmission, so
 * earlier rounds are retained as history and nothing is overwritten or deleted.
 *
 * <p>A remark stores a stable data path ({@code field_key}) plus best-effort
 * {@code entry_id}, {@code entry_snapshot} and {@code entry_index} so the frontend can
 * re-align it after rows are added, removed, or reordered.
 *
 * <p>Only authenticated reviewer roles may write, and the reviewer's identity comes from
 * the security context rather than the request body.
 */
@Service
@RequiredArgsConstructor
public class ProposalSectionRemarkService {

    /** Upper bound per remark, mirroring the reviewer text areas. */
    public static final int MAX_REMARK_LENGTH = 5000;

    public static final int MAX_FIELD_KEY_LENGTH = 120;
    public static final int MAX_FIELD_LABEL_LENGTH = 255;

    /**
     * Accepted field-key shape: dotted paths with optional zero-based indexes, e.g.
     * {@code projectTitle}, {@code personnel[1]}, {@code personnel[1].time},
     * {@code priorityAgenda.kalikasan.value}.
     */
    private static final Pattern FIELD_KEY_PATTERN =
            Pattern.compile("^[A-Za-z][A-Za-z0-9_]*(\\[\\d+\\])?(\\.[A-Za-z][A-Za-z0-9_]*(\\[\\d+\\])?)*$");

    private final ProposalSectionRemarkRepository sectionRemarkRepository;
    private final UserRepository userRepository;
    private final CurrentUser currentUser;

    private record Actor(String role, Long userId, String name) {
    }

    /**
     * Creates or updates the remark for one field; saving the same field again updates
     * the open round's remark instead of duplicating it.
     */
    @Transactional
    public ProposalSectionRemarksResponse.Item upsertFieldRemark(Proposal proposal, FieldRemarkRequest request) {
        requireReviewer();
        if (request == null || request.getRemark() == null || request.getRemark().isBlank()) {
            throw new IllegalArgumentException("A remark text is required.");
        }

        String sectionKey = ProposalSectionCatalog.normalize(request.getSectionKey());
        if (!ProposalSectionCatalog.isValid(sectionKey)) {
            throw new IllegalArgumentException(
                    "Unknown proposal section for remark: " + request.getSectionKey());
        }
        String fieldKey = normalizeFieldKey(request.getFieldKey());
        Actor actor = resolveActor();

        List<ProposalSectionRemark> active = activeRemarks(proposal);
        int round = roundFor(proposal, active);

        ProposalSectionRemark entity = active.stream()
                .filter(row -> sameField(row, sectionKey, fieldKey, request.getEntryIndex()))
                .findFirst()
                .orElseGet(() -> {
                    ProposalSectionRemark created = new ProposalSectionRemark();
                    created.setProposal(proposal);
                    created.setSectionKey(sectionKey);
                    created.setFieldKey(fieldKey);
                    created.setRound(round);
                    created.setStatus(ProposalSectionRemark.STATUS_ACTIVE);
                    return created;
                });

        entity.setSectionLabel(ProposalSectionCatalog.labelFor(sectionKey));
        entity.setFieldLabel(truncate(
                request.getFieldLabel() != null && !request.getFieldLabel().isBlank()
                        ? request.getFieldLabel().trim()
                        : null,
                MAX_FIELD_LABEL_LENGTH));
        entity.setEntryIndex(request.getEntryIndex());
        entity.setEntryId(request.getEntryId());
        entity.setEntrySnapshot(truncate(request.getEntrySnapshot(), MAX_REMARK_LENGTH));
        entity.setRemark(truncate(request.getRemark().trim(), MAX_REMARK_LENGTH));
        entity.setReviewerRole(actor.role());
        entity.setReviewerId(actor.userId());
        entity.setReviewerName(actor.name());

        return toItem(sectionRemarkRepository.save(entity));
    }

    @Transactional
    public void deleteRemark(Long proposalId, Long remarkId) {
        requireReviewer();
        ProposalSectionRemark remark = sectionRemarkRepository.findById(remarkId)
                .orElseThrow(() -> new IllegalArgumentException("Remark not found: " + remarkId));
        if (remark.getProposal() == null || !proposalId.equals(remark.getProposal().getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "That remark does not belong to this proposal.");
        }
        sectionRemarkRepository.delete(remark);
    }

    /** Appends return remarks to the open round so previously saved field remarks stay visible. */
    @Transactional
    public void recordReturnRemarks(Proposal proposal, List<SectionRemarkDTO> remarks,
                                    String reviewerRole, Long reviewerId, String reviewerName) {
        appendAll(proposal, remarks, reviewerRole, reviewerId, reviewerName);
    }

    @Transactional
    public void recordForwardRemarks(Proposal proposal, List<SectionRemarkDTO> remarks,
                                     String reviewerRole, Long reviewerId, String reviewerName) {
        appendAll(proposal, remarks, reviewerRole, reviewerId, reviewerName);
    }

    /**
     * Closes the open round on resubmission: it becomes history and the next review cycle
     * starts a fresh round.
     */
    @Transactional
    public void closeActiveRound(Proposal proposal) {
        if (proposal == null || proposal.getId() == null) {
            return;
        }
        List<ProposalSectionRemark> active = activeRemarks(proposal);
        if (active.isEmpty()) {
            return;
        }
        for (ProposalSectionRemark row : active) {
            row.setStatus(ProposalSectionRemark.STATUS_SUPERSEDED);
        }
        sectionRemarkRepository.saveAll(active);
    }

    @Transactional(readOnly = true)
    public ProposalSectionRemarksResponse getRemarksForProposal(Long proposalId) {
        List<ProposalSectionRemark> all = sectionRemarkRepository
                .findByProposalIdOrderByRoundDescIdAsc(proposalId);

        ProposalSectionRemarksResponse response = new ProposalSectionRemarksResponse();
        response.setProposalId(proposalId);

        Integer activeRound = null;
        ProposalSectionRemarksResponse.Round current = null;

        for (ProposalSectionRemark remark : all) {
            int roundNumber = remark.getRound() != null ? remark.getRound() : 1;
            if (current == null || current.getRound() == null || current.getRound() != roundNumber) {
                current = new ProposalSectionRemarksResponse.Round();
                current.setRound(roundNumber);
                current.setActive(ProposalSectionRemark.STATUS_ACTIVE.equals(remark.getStatus()));
                response.getRounds().add(current);
            }
            if (ProposalSectionRemark.STATUS_ACTIVE.equals(remark.getStatus()) && activeRound == null) {
                activeRound = roundNumber;
            }
            current.getRemarks().add(toItem(remark));
        }

        response.setActiveRound(activeRound);
        return response;
    }

    /**
     * Appends remarks to the open round (creating round 1 when none is open); a remark
     * for the same field replaces the existing one.
     */
    private void appendAll(Proposal proposal, List<SectionRemarkDTO> remarks,
                           String fallbackRole, Long fallbackId, String fallbackName) {
        List<SectionRemarkDTO> usable = normalize(remarks);
        if (usable.isEmpty()) {
            return;
        }
        requireReviewer();
        Actor actor = resolveActor(fallbackRole, fallbackId, fallbackName);
        List<ProposalSectionRemark> active = activeRemarks(proposal);
        int round = roundFor(proposal, active);

        for (SectionRemarkDTO dto : usable) {
            ProposalSectionRemark entity = active.stream()
                    .filter(row -> sameField(row, dto.getSectionKey(), dto.getFieldKey(), dto.getEntryIndex()))
                    .findFirst()
                    .orElseGet(() -> {
                        ProposalSectionRemark created = new ProposalSectionRemark();
                        created.setProposal(proposal);
                        created.setSectionKey(dto.getSectionKey());
                        created.setFieldKey(dto.getFieldKey());
                        created.setRound(round);
                        created.setStatus(ProposalSectionRemark.STATUS_ACTIVE);
                        active.add(created);
                        return created;
                    });
            entity.setSectionKey(dto.getSectionKey());
            entity.setSectionLabel(ProposalSectionCatalog.labelFor(dto.getSectionKey()));
            entity.setFieldLabel(truncate(dto.getFieldLabel(), MAX_FIELD_LABEL_LENGTH));
            entity.setEntryIndex(dto.getEntryIndex());
            entity.setEntryId(dto.getEntryId());
            entity.setEntrySnapshot(truncate(dto.getEntrySnapshot(), MAX_REMARK_LENGTH));
            entity.setRemark(truncate(dto.getRemark(), MAX_REMARK_LENGTH));
            entity.setReviewerRole(actor.role());
            entity.setReviewerId(actor.userId());
            entity.setReviewerName(actor.name());
        }

        List<ProposalSectionRemark> toSave = active.stream()
                .filter(row -> row.getId() == null || row.getRemark() != null)
                .toList();
        sectionRemarkRepository.saveAll(toSave);
    }

    private List<ProposalSectionRemark> activeRemarks(Proposal proposal) {
        if (proposal == null || proposal.getId() == null) {
            return new java.util.ArrayList<>();
        }
        return new java.util.ArrayList<>(sectionRemarkRepository
                .findByProposalIdAndStatus(proposal.getId(), ProposalSectionRemark.STATUS_ACTIVE));
    }

    /**
     * The open round, or the next unused round number. Rounds close only via
     * {@link #closeActiveRound(Proposal)}, keeping all remarks saved in a cycle together.
     */
    private int roundFor(Proposal proposal, List<ProposalSectionRemark> active) {
        if (!active.isEmpty() && active.get(0).getRound() != null) {
            return active.get(0).getRound();
        }
        Integer maxRound = sectionRemarkRepository.findMaxRound(proposal.getId());
        return (maxRound != null ? maxRound : 0) + 1;
    }

    /**
     * Same field of the same section. Entry position is part of the identity, so remarks
     * on the same column of different rows stay separate.
     */
    private boolean sameField(ProposalSectionRemark row, String sectionKey, String fieldKey,
                              Integer entryIndex) {
        if (!java.util.Objects.equals(row.getSectionKey(), sectionKey)) {
            return false;
        }
        if (!java.util.Objects.equals(row.getFieldKey(), fieldKey)) {
            return false;
        }
        if (fieldKey == null) {
            // One section-level remark per section per round.
            return true;
        }
        return java.util.Objects.equals(row.getEntryIndex(), entryIndex);
    }

    /** Validates and trims remarks; unknown sections are rejected. */
    private List<SectionRemarkDTO> normalize(List<SectionRemarkDTO> remarks) {
        List<SectionRemarkDTO> result = new java.util.ArrayList<>();
        if (remarks == null) {
            return result;
        }
        for (SectionRemarkDTO dto : remarks) {
            if (dto == null || dto.getRemark() == null || dto.getRemark().isBlank()) {
                continue;
            }
            String sectionKey = ProposalSectionCatalog.normalize(dto.getSectionKey());
            if (!ProposalSectionCatalog.isValid(sectionKey)) {
                throw new IllegalArgumentException(
                        "Unknown proposal section for remark: " + dto.getSectionKey());
            }
            SectionRemarkDTO normalized = new SectionRemarkDTO();
            normalized.setSectionKey(sectionKey);
            normalized.setSectionLabel(ProposalSectionCatalog.labelFor(sectionKey));
            normalized.setFieldKey(normalizeFieldKey(dto.getFieldKey()));
            normalized.setFieldLabel(truncate(dto.getFieldLabel(), MAX_FIELD_LABEL_LENGTH));
            normalized.setEntryIndex(dto.getEntryIndex());
            normalized.setEntryId(dto.getEntryId());
            normalized.setEntrySnapshot(truncate(dto.getEntrySnapshot(), MAX_REMARK_LENGTH));
            normalized.setRemark(truncate(dto.getRemark(), MAX_REMARK_LENGTH));
            result.add(normalized);
        }
        return result;
    }

    public boolean hasUsableRemarks(List<SectionRemarkDTO> remarks) {
        return !normalize(remarks).isEmpty();
    }

    /** Validates a stable field path; blank becomes {@code null} (section-level remark). */
    private String normalizeFieldKey(String fieldKey) {
        if (fieldKey == null || fieldKey.isBlank()) {
            return null;
        }
        String value = fieldKey.trim();
        if (value.length() > MAX_FIELD_KEY_LENGTH || !FIELD_KEY_PATTERN.matcher(value).matches()) {
            throw new IllegalArgumentException("Invalid field identifier for remark: " + fieldKey);
        }
        return value;
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() > max ? trimmed.substring(0, max) : trimmed;
    }

    private void requireReviewer() {
        if (!currentUser.isPrivileged()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Only authorized reviewers may manage revision remarks.");
        }
    }

    private Actor resolveActor() {
        return resolveActor(null, null, null);
    }

    private Actor resolveActor(String fallbackRole, Long fallbackId, String fallbackName) {
        Long userId = currentUser.getUserId();
        if (userId != null) {
            User user = userRepository.findById(userId).orElse(null);
            if (user != null) {
                // The session's selected role, not the account's primary one: a Proponent
                // who is also a Dean writes remarks in the role they signed in as.
                String role = currentUser.getRole() != null
                        ? currentUser.getRole()
                        : user.getRole();
                return new Actor(role, user.getId(), user.getName());
            }
        }
        return new Actor(fallbackRole, fallbackId, fallbackName);
    }

    private ProposalSectionRemarksResponse.Item toItem(ProposalSectionRemark remark) {
        ProposalSectionRemarksResponse.Item item = new ProposalSectionRemarksResponse.Item();
        item.setId(remark.getId());
        item.setSectionKey(remark.getSectionKey());
        item.setSectionLabel(remark.getSectionLabel());
        item.setFieldKey(remark.getFieldKey());
        item.setFieldLabel(remark.getFieldLabel());
        item.setEntryIndex(remark.getEntryIndex());
        item.setEntryId(remark.getEntryId());
        item.setEntrySnapshot(remark.getEntrySnapshot());
        item.setRemark(remark.getRemark());
        item.setReviewerRole(remark.getReviewerRole());
        item.setReviewerName(remark.getReviewerName());
        item.setReviewerId(remark.getReviewerId());
        item.setCreatedAt(remark.getCreatedAt());
        return item;
    }
}
