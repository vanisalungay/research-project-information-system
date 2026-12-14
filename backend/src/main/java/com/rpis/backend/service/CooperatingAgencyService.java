package com.rpis.backend.service;

import com.rpis.backend.model.CooperatingAgency;
import com.rpis.backend.model.Proposal;
import com.rpis.backend.model.ProposalCooperatingAgency;
import com.rpis.backend.repository.CooperatingAgencyRepository;
import com.rpis.backend.repository.ProposalCooperatingAgencyRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * University-wide Cooperating Agency directory; agencies are never deleted when unchecked.
 * Proposals store only selected ids, and the legacy text column is derived by
 * {@link #describeSelection(List)}. Duplicates are rejected here and by the case-insensitive
 * unique index on {@code LOWER(name)}.
 */
@Service
@RequiredArgsConstructor
public class CooperatingAgencyService {

    private final CooperatingAgencyRepository cooperatingAgencyRepository;
    private final ProposalCooperatingAgencyRepository proposalCooperatingAgencyRepository;

    public List<CooperatingAgency> getAllAgencies() {
        return cooperatingAgencyRepository.findAllOrdered();
    }

    /** Admin only (see {@code SecurityConfig}); trims/collapses the name and rejects case-insensitive duplicates. */
    @Transactional
    public CooperatingAgency addAgency(String rawName) {
        String name = normalizeName(rawName);
        if (name.isEmpty()) {
            throw new IllegalArgumentException("Agency name is required.");
        }
        if (name.length() > CooperatingAgency.NAME_MAX_LENGTH) {
            throw new IllegalArgumentException(
                    "Agency name must be at most " + CooperatingAgency.NAME_MAX_LENGTH + " characters.");
        }

        if (cooperatingAgencyRepository.findFirstByNameIgnoreCase(name).isPresent()) {
            throw new IllegalStateException(duplicateMessage(name));
        }

        try {
            return cooperatingAgencyRepository.saveAndFlush(new CooperatingAgency(null, name, null));
        } catch (DataIntegrityViolationException e) {
            // Lost a race against a concurrent identical add; the unique index rejected it.
            throw new IllegalStateException(duplicateMessage(name));
        }
    }

    public List<CooperatingAgency> getSelection(Long proposalId) {
        if (proposalId == null) {
            return List.of();
        }
        return proposalCooperatingAgencyRepository.findByProposalIdOrderByAgencyNameAsc(proposalId).stream()
                .map(ProposalCooperatingAgency::getAgency)
                .filter(Objects::nonNull)
                .toList();
    }

    /** Unknown ids are rejected; unchecking removes only this proposal's link. */
    @Transactional
    public List<CooperatingAgency> replaceSelection(Proposal proposal, List<Long> agencyIds) {
        if (proposal == null || proposal.getId() == null) {
            throw new IllegalArgumentException(
                    "A proposal must be saved before its cooperating agencies can be stored.");
        }
        List<CooperatingAgency> selected = resolve(distinctIds(agencyIds));

        proposalCooperatingAgencyRepository.deleteByProposalId(proposal.getId());
        // Flush the delete before the new rows are inserted: the unique
        // (proposal_id, cooperating_agency_id) constraint must not see both at once.
        proposalCooperatingAgencyRepository.flush();
        for (CooperatingAgency agency : selected) {
            proposalCooperatingAgencyRepository.save(new ProposalCooperatingAgency(null, proposal, agency));
        }
        return selected;
    }

    /** Used by "Make a Copy": the copy references the same directory rows without duplicating them. */
    @Transactional
    public void copySelection(Long sourceProposalId, Proposal copy) {
        if (sourceProposalId == null || copy == null || copy.getId() == null) {
            return;
        }
        for (CooperatingAgency agency : getSelection(sourceProposalId)) {
            proposalCooperatingAgencyRepository.save(new ProposalCooperatingAgency(null, copy, agency));
        }
    }

    @Transactional
    public void deleteSelection(Long proposalId) {
        if (proposalId == null) {
            return;
        }
        proposalCooperatingAgencyRepository.deleteByProposalId(proposalId);
    }

    /** Legacy "Cooperating Agencies" text column, kept for existing screens, exports and printouts. */
    public static String describeSelection(List<CooperatingAgency> agencies) {
        if (agencies == null) {
            return "";
        }
        return agencies.stream()
                .map(CooperatingAgency::getName)
                .filter(name -> name != null && !name.isBlank())
                .collect(Collectors.joining(", "));
    }

    static String normalizeName(String rawName) {
        if (rawName == null) {
            return "";
        }
        return rawName.trim().replaceAll("\\s+", " ");
    }

    private List<CooperatingAgency> resolve(List<Long> ids) {
        if (ids.isEmpty()) {
            return new ArrayList<>();
        }
        Map<Long, CooperatingAgency> byId = cooperatingAgencyRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(CooperatingAgency::getId, Function.identity()));
        List<CooperatingAgency> selected = new ArrayList<>();
        for (Long id : ids) {
            CooperatingAgency agency = byId.get(id);
            if (agency == null) {
                throw new IllegalArgumentException("Unknown cooperating agency: " + id);
            }
            selected.add(agency);
        }
        selected.sort(Comparator.comparing(CooperatingAgency::getName, String.CASE_INSENSITIVE_ORDER));
        return selected;
    }

    private static List<Long> distinctIds(List<Long> agencyIds) {
        if (agencyIds == null) {
            return List.of();
        }
        return new ArrayList<>(
                agencyIds.stream().filter(Objects::nonNull).collect(Collectors.toCollection(LinkedHashSet::new)));
    }

    private static String duplicateMessage(String name) {
        return name + " is already in the cooperating agencies list.";
    }
}
