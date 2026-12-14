package com.rpis.backend.service;

import com.rpis.backend.dto.ActivePriorityAgendaResponse;
import com.rpis.backend.dto.PriorityAgendaItemRequest;
import com.rpis.backend.dto.PriorityAgendaSetRequest;
import com.rpis.backend.model.ActivityLog;
import com.rpis.backend.model.PriorityAgenda;
import com.rpis.backend.model.PriorityAgendaSet;
import com.rpis.backend.repository.PriorityAgendaRepository;
import com.rpis.backend.repository.PriorityAgendaSetRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * Priority Agenda master data (section 05 of the Create Proposal form), stored in the
 * database so frameworks and coverage periods can change without a redeployment.
 * {@link #activateSet(Long)} deactivates every other set in the same transaction; the
 * partial unique index {@code uk_priority_agenda_set_single_active} prevents a second
 * active row under concurrency. Sets and items are only deactivated, never deleted, and
 * {@code agendaKey} is immutable once created so historical proposals keep resolving.
 */
@Service
@RequiredArgsConstructor
public class PriorityAgendaService {

    private static final Pattern KEY_PATTERN = Pattern.compile("^[a-z0-9]+(?:-[a-z0-9]+)*$");

    private static final int MIN_YEAR = 1900;
    private static final int MAX_YEAR = 3000;

    private final PriorityAgendaSetRepository agendaSetRepository;
    private final PriorityAgendaRepository agendaRepository;
    private final ActivityLogService activityLogService;

    /**
     * The active set and its active items. Every field is null / empty when no set is
     * active; the form renders its empty state rather than an error or hard-coded agendas.
     */
    @Transactional(readOnly = true)
    public ActivePriorityAgendaResponse getActiveConfiguration() {
        ActivePriorityAgendaResponse response = new ActivePriorityAgendaResponse();
        Optional<PriorityAgendaSet> activeSet = agendaSetRepository.findFirstByActiveTrue();
        if (activeSet.isEmpty()) {
            return response;
        }
        PriorityAgendaSet set = activeSet.get();
        response.setAgendaSetId(set.getId());
        response.setFrameworkName(set.getFrameworkName());
        response.setCoverageStartYear(set.getCoverageStartYear());
        response.setCoverageEndYear(set.getCoverageEndYear());
        response.setLabel(formatLabel(set));
        for (PriorityAgenda item :
                agendaRepository.findByAgendaSetIdAndActiveTrueOrderByDisplayOrderAscIdAsc(set.getId())) {
            response.getAgendas().add(toItem(item));
        }
        return response;
    }

    /** Resolves display metadata for arbitrary keys, including deactivated ones. */
    @Transactional(readOnly = true)
    public List<ActivePriorityAgendaResponse.Item> lookup(Collection<String> agendaKeys) {
        List<ActivePriorityAgendaResponse.Item> items = new ArrayList<>();
        Set<String> requested = distinctLowercased(agendaKeys);
        if (requested.isEmpty()) {
            return items;
        }
        Map<String, ActivePriorityAgendaResponse.Item> byKey = new LinkedHashMap<>();
        for (PriorityAgenda item : agendaRepository.findByAgendaKeyInIgnoreCase(requested)) {
            byKey.putIfAbsent(item.getAgendaKey().toLowerCase(Locale.ROOT), toItem(item));
        }
        for (String key : requested) {
            ActivePriorityAgendaResponse.Item item = byKey.get(key);
            if (item != null) {
                items.add(item);
            }
        }
        return items;
    }

    @Transactional(readOnly = true)
    public Set<String> activeAgendaKeys() {
        Optional<PriorityAgendaSet> activeSet = agendaSetRepository.findFirstByActiveTrue();
        if (activeSet.isEmpty()) {
            return Set.of();
        }
        Set<String> keys = new LinkedHashSet<>();
        for (PriorityAgenda item : agendaRepository
                .findByAgendaSetIdAndActiveTrueOrderByDisplayOrderAscIdAsc(activeSet.get().getId())) {
            keys.add(item.getAgendaKey());
        }
        return keys;
    }

    /**
     * Active keys plus the keys the proposal already stores, so a revision under a
     * deactivated agenda still validates without accepting unknown keys.
     */
    @Transactional(readOnly = true)
    public Set<String> allowedProposalKeys(Collection<String> alreadyStoredKeys) {
        Set<String> allowed = new LinkedHashSet<>(activeAgendaKeys());
        if (alreadyStoredKeys != null) {
            for (String key : alreadyStoredKeys) {
                if (key != null && !key.isBlank()) {
                    allowed.add(key.trim().toLowerCase(Locale.ROOT));
                }
            }
        }
        return allowed;
    }

    private static String frameworkLabel(PriorityAgendaSet set) {
        if (set == null || set.getFrameworkName() == null || set.getFrameworkName().isBlank()) {
            return "framework";
        }
        String name = set.getFrameworkName().trim();
        if (set.getCoverageStartYear() == null || set.getCoverageEndYear() == null) {
            return name;
        }
        return name + " " + set.getCoverageStartYear() + "–" + set.getCoverageEndYear();
    }

    public static String formatLabel(PriorityAgendaSet set) {
        if (set == null || set.getFrameworkName() == null || set.getFrameworkName().isBlank()) {
            return "";
        }
        if (set.getCoverageStartYear() == null || set.getCoverageEndYear() == null) {
            return "(based on " + set.getFrameworkName().trim() + ")";
        }
        return "(based on " + set.getFrameworkName().trim() + " "
                + set.getCoverageStartYear() + "\u2013" + set.getCoverageEndYear() + ")";
    }

    @Transactional(readOnly = true)
    public List<PriorityAgendaSet> getAllSets() {
        List<PriorityAgendaSet> sets =
                agendaSetRepository.findAllByOrderByActiveDescCoverageStartYearDescIdDesc();
        // Load items inside the transaction before the persistence context closes.
        for (PriorityAgendaSet set : sets) {
            set.getAgendas().size();
        }
        return sets;
    }

    @Transactional(readOnly = true)
    public PriorityAgendaSet getSet(Long id) {
        PriorityAgendaSet set = agendaSetRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Priority agenda set not found: " + id));
        set.getAgendas().size();
        return set;
    }

    @Transactional
    public PriorityAgendaSet createSet(PriorityAgendaSetRequest request) {
        String frameworkName = requireFrameworkName(request);
        Integer startYear = requireYear(request != null ? request.getCoverageStartYear() : null, "start");
        Integer endYear = requireYear(request != null ? request.getCoverageEndYear() : null, "end");
        requireValidPeriod(startYear, endYear);
        requireUniquePeriod(frameworkName, startYear, endYear, null);

        PriorityAgendaSet set = new PriorityAgendaSet();
        set.setFrameworkName(frameworkName);
        set.setCoverageStartYear(startYear);
        set.setCoverageEndYear(endYear);
        set.setActive(Boolean.FALSE);
        PriorityAgendaSet saved = agendaSetRepository.save(set);

        boolean activated = Boolean.TRUE.equals(request != null ? request.getActive() : null);
        if (activated) {
            applyActive(saved);
        }
        activityLogService.success(ActivityLog.ACTION_FRAMEWORK_CREATED,
                ActivityLog.MODULE_PRIORITY_AGENDA,
                "Created a new framework, " + frameworkLabel(saved),
                activated
                        ? "The framework was created and activated for new submissions."
                        : "The framework was created as inactive.");
        if (activated) {
            activityLogService.success(ActivityLog.ACTION_FRAMEWORK_ACTIVATED,
                    ActivityLog.MODULE_PRIORITY_AGENDA,
                    "Activated the " + saved.getFrameworkName() + " framework",
                    "New proposals now use " + frameworkLabel(saved) + ".");
        }
        return getSet(saved.getId());
    }

    @Transactional
    public PriorityAgendaSet updateSet(Long id, PriorityAgendaSetRequest request) {
        PriorityAgendaSet set = getSet(id);
        String frameworkName = requireFrameworkName(request);
        Integer startYear = requireYear(request != null ? request.getCoverageStartYear() : null, "start");
        Integer endYear = requireYear(request != null ? request.getCoverageEndYear() : null, "end");
        requireValidPeriod(startYear, endYear);
        requireUniquePeriod(frameworkName, startYear, endYear, id);

        boolean wasActive = Boolean.TRUE.equals(set.getActive());
        set.setFrameworkName(frameworkName);
        set.setCoverageStartYear(startYear);
        set.setCoverageEndYear(endYear);
        agendaSetRepository.save(set);

        boolean activateNow = Boolean.TRUE.equals(request != null ? request.getActive() : null);
        if (activateNow) {
            applyActive(set);
        }
        activityLogService.success(ActivityLog.ACTION_FRAMEWORK_UPDATED,
                ActivityLog.MODULE_PRIORITY_AGENDA,
                "Updated the " + set.getFrameworkName() + " framework",
                "The framework " + frameworkLabel(set) + " was updated.");
        if (activateNow && !wasActive) {
            activityLogService.success(ActivityLog.ACTION_FRAMEWORK_ACTIVATED,
                    ActivityLog.MODULE_PRIORITY_AGENDA,
                    "Activated the " + set.getFrameworkName() + " framework",
                    "New proposals now use " + frameworkLabel(set) + ".");
        }
        return getSet(id);
    }

    @Transactional
    public PriorityAgendaSet activateSet(Long id) {
        PriorityAgendaSet set = getSet(id);
        boolean wasActive = Boolean.TRUE.equals(set.getActive());
        applyActive(set);
        if (!wasActive) {
            activityLogService.success(ActivityLog.ACTION_FRAMEWORK_ACTIVATED,
                    ActivityLog.MODULE_PRIORITY_AGENDA,
                    "Activated the " + set.getFrameworkName() + " framework",
                    "New proposals now use " + frameworkLabel(set)
                            + "; any previously active framework was deactivated.");
        }
        return getSet(id);
    }

    /**
     * Deactivates one set without touching other sets or agenda items. With no active set,
     * {@link #getActiveConfiguration()} returns its empty state; the set and its items are
     * kept so it can be activated again.
     */
    @Transactional
    public PriorityAgendaSet deactivateSet(Long id) {
        PriorityAgendaSet set = getSet(id);
        boolean wasActive = Boolean.TRUE.equals(set.getActive());
        set.setActive(false);
        agendaSetRepository.saveAndFlush(set);
        if (wasActive) {
            activityLogService.success(ActivityLog.ACTION_FRAMEWORK_DEACTIVATED,
                    ActivityLog.MODULE_PRIORITY_AGENDA,
                    "Deactivated the " + set.getFrameworkName() + " framework",
                    "New proposals now show their empty state until a framework is activated. "
                            + "The framework's agendas were not changed.");
        }
        return getSet(id);
    }

    @Transactional
    public PriorityAgenda addItem(Long setId, PriorityAgendaItemRequest request) {
        PriorityAgendaSet set = getSet(setId);
        String name = requireItemName(request);
        if (agendaRepository.existsByAgendaSetIdAndNameIgnoreCase(setId, name)) {
            throw new IllegalStateException(
                    "\"" + name + "\" is already an agenda of " + set.getFrameworkName() + ".");
        }
        String key = resolveKey(setId, request != null ? request.getAgendaKey() : null, name);

        PriorityAgenda item = new PriorityAgenda();
        item.setAgendaSet(set);
        item.setAgendaKey(key);
        item.setName(name);
        item.setSubLabel(trimToNull(request != null ? request.getSubLabel() : null,
                PriorityAgenda.SUB_LABEL_MAX_LENGTH, "Sub-label"));
        item.setDescription(trimToNull(request != null ? request.getDescription() : null, null, null));
        item.setDisplayOrder(request != null && request.getDisplayOrder() != null
                ? request.getDisplayOrder()
                : nextDisplayOrder(setId));
        item.setActive(request == null || request.getActive() == null || request.getActive());
        PriorityAgenda saved = agendaRepository.save(item);
        activityLogService.success(ActivityLog.ACTION_AGENDA_CREATED,
                ActivityLog.MODULE_PRIORITY_AGENDA,
                "Created a new agenda, " + saved.getName() + ", under " + set.getFrameworkName(),
                "\"" + saved.getName() + "\" (" + saved.getAgendaKey() + ") was added to "
                        + frameworkLabel(set) + ".");
        return saved;
    }

    /** The stable key is never editable; items are retired via {@code active}, never deleted. */
    @Transactional
    public PriorityAgenda updateItem(Long id, PriorityAgendaItemRequest request) {
        PriorityAgenda item = agendaRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Priority agenda not found: " + id));
        PriorityAgendaSet set = item.getAgendaSet();
        Long setId = set.getId();
        String name = requireItemName(request);
        if (agendaRepository.existsByAgendaSetIdAndNameIgnoreCaseAndIdNot(setId, name, id)) {
            throw new IllegalStateException("\"" + name + "\" is already an agenda of this set.");
        }

        // Capture old values to distinguish an edit from an activation / deactivation.
        boolean wasActive = Boolean.TRUE.equals(item.getActive());
        String previousName = item.getName();
        String previousSubLabel = item.getSubLabel();
        String previousDescription = item.getDescription();
        Integer previousOrder = item.getDisplayOrder();

        item.setName(name);
        item.setSubLabel(trimToNull(request != null ? request.getSubLabel() : null,
                PriorityAgenda.SUB_LABEL_MAX_LENGTH, "Sub-label"));
        item.setDescription(trimToNull(request != null ? request.getDescription() : null, null, null));
        if (request != null && request.getDisplayOrder() != null) {
            item.setDisplayOrder(request.getDisplayOrder());
        }
        if (request != null && request.getActive() != null) {
            item.setActive(request.getActive());
        }
        PriorityAgenda saved = agendaRepository.save(item);

        boolean contentChanged = !Objects.equals(previousName, saved.getName())
                || !Objects.equals(previousSubLabel, saved.getSubLabel())
                || !Objects.equals(previousDescription, saved.getDescription())
                || !Objects.equals(previousOrder, saved.getDisplayOrder());
        boolean activeChanged = request != null && request.getActive() != null
                && !request.getActive().equals(wasActive);
        if (contentChanged) {
            activityLogService.success(ActivityLog.ACTION_AGENDA_UPDATED,
                    ActivityLog.MODULE_PRIORITY_AGENDA,
                    "Updated the " + saved.getName() + " agenda",
                    "\"" + saved.getName() + "\" under " + frameworkLabel(set) + " was updated.");
        }
        if (activeChanged) {
            boolean nowActive = Boolean.TRUE.equals(saved.getActive());
            activityLogService.success(
                    nowActive ? ActivityLog.ACTION_AGENDA_ACTIVATED
                            : ActivityLog.ACTION_AGENDA_DEACTIVATED,
                    ActivityLog.MODULE_PRIORITY_AGENDA,
                    (nowActive ? "Activated the " : "Deactivated the ") + saved.getName()
                            + " agenda",
                    "\"" + saved.getName() + "\" under " + frameworkLabel(set)
                            + (nowActive
                                    ? " is now offered to new proposals."
                                    : " is no longer offered to new proposals; existing proposals keep their selection."));
        }
        return saved;
    }

    /** Deactivates others first and flushes so the partial unique index never sees two active rows. */
    private void applyActive(PriorityAgendaSet target) {
        boolean changed = false;
        for (PriorityAgendaSet set : agendaSetRepository.findAll()) {
            if (!set.getId().equals(target.getId()) && Boolean.TRUE.equals(set.getActive())) {
                set.setActive(false);
                changed = true;
            }
        }
        if (changed) {
            agendaSetRepository.flush();
        }
        if (!Boolean.TRUE.equals(target.getActive())) {
            target.setActive(true);
        }
        agendaSetRepository.saveAndFlush(target);
    }

    private static ActivePriorityAgendaResponse.Item toItem(PriorityAgenda item) {
        ActivePriorityAgendaResponse.Item dto = new ActivePriorityAgendaResponse.Item();
        dto.setId(item.getId());
        dto.setAgendaKey(item.getAgendaKey());
        dto.setName(item.getName());
        dto.setSubLabel(item.getSubLabel());
        dto.setDescription(item.getDescription());
        dto.setDisplayOrder(item.getDisplayOrder());
        return dto;
    }

    private String requireFrameworkName(PriorityAgendaSetRequest request) {
        String raw = request != null ? request.getFrameworkName() : null;
        String name = raw == null ? "" : raw.trim().replaceAll("\\s+", " ");
        if (name.isEmpty()) {
            throw new IllegalArgumentException("Framework name is required.");
        }
        if (name.length() > PriorityAgendaSet.FRAMEWORK_NAME_MAX_LENGTH) {
            throw new IllegalArgumentException("Framework name must be at most "
                    + PriorityAgendaSet.FRAMEWORK_NAME_MAX_LENGTH + " characters.");
        }
        return name;
    }

    private static Integer requireYear(Integer year, String which) {
        if (year == null) {
            throw new IllegalArgumentException("Coverage " + which + " year is required.");
        }
        if (year < MIN_YEAR || year > MAX_YEAR) {
            throw new IllegalArgumentException("Coverage " + which + " year must be between "
                    + MIN_YEAR + " and " + MAX_YEAR + ".");
        }
        return year;
    }

    private static void requireValidPeriod(Integer startYear, Integer endYear) {
        if (endYear < startYear) {
            throw new IllegalArgumentException(
                    "Coverage end year must not be earlier than the start year.");
        }
    }

    private void requireUniquePeriod(String frameworkName, Integer startYear, Integer endYear, Long id) {
        boolean exists = id == null
                ? agendaSetRepository.existsByFrameworkNameIgnoreCaseAndCoverageStartYearAndCoverageEndYear(
                        frameworkName, startYear, endYear)
                : agendaSetRepository.existsByFrameworkNameIgnoreCaseAndCoverageStartYearAndCoverageEndYearAndIdNot(
                        frameworkName, startYear, endYear, id);
        if (exists) {
            throw new IllegalStateException(frameworkName + " " + startYear + "-" + endYear
                    + " already exists. Deactivate it or edit the existing set instead.");
        }
    }

    private String requireItemName(PriorityAgendaItemRequest request) {
        String raw = request != null ? request.getName() : null;
        String name = raw == null ? "" : raw.trim().replaceAll("\\s+", " ");
        if (name.isEmpty()) {
            throw new IllegalArgumentException("Agenda name is required.");
        }
        if (name.length() > PriorityAgenda.NAME_MAX_LENGTH) {
            throw new IllegalArgumentException("Agenda name must be at most "
                    + PriorityAgenda.NAME_MAX_LENGTH + " characters.");
        }
        return name;
    }

    /** Uses the supplied key if valid, otherwise derives a unique one with a numeric suffix. */
    private String resolveKey(Long setId, String rawKey, String name) {
        String key = rawKey == null ? "" : rawKey.trim().toLowerCase(Locale.ROOT);
        if (!key.isEmpty()) {
            if (!KEY_PATTERN.matcher(key).matches() || key.length() > PriorityAgenda.KEY_MAX_LENGTH) {
                throw new IllegalArgumentException(
                        "Agenda key may only contain lowercase letters, digits and hyphens (max "
                                + PriorityAgenda.KEY_MAX_LENGTH + " characters).");
            }
            if (agendaRepository.existsByAgendaSetIdAndAgendaKeyIgnoreCase(setId, key)) {
                throw new IllegalStateException(
                        "\"" + key + "\" is already used by another agenda of this set.");
            }
            return key;
        }
        String base = slugify(name);
        if (base.isEmpty()) {
            base = "agenda";
        }
        if (base.length() > PriorityAgenda.KEY_MAX_LENGTH) {
            base = base.substring(0, PriorityAgenda.KEY_MAX_LENGTH);
        }
        String candidate = base;
        int suffix = 2;
        while (agendaRepository.existsByAgendaSetIdAndAgendaKeyIgnoreCase(setId, candidate)) {
            String tail = "-" + suffix++;
            int maxBase = Math.max(1, PriorityAgenda.KEY_MAX_LENGTH - tail.length());
            candidate = (base.length() > maxBase ? base.substring(0, maxBase) : base) + tail;
        }
        return candidate;
    }

    static String slugify(String value) {
        if (value == null) {
            return "";
        }
        return value.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(^-+)|(-+$)", "");
    }

    private int nextDisplayOrder(Long setId) {
        int max = -1;
        for (PriorityAgenda item : agendaRepository.findByAgendaSetIdOrderByDisplayOrderAscIdAsc(setId)) {
            if (item.getDisplayOrder() != null && item.getDisplayOrder() > max) {
                max = item.getDisplayOrder();
            }
        }
        return max + 1;
    }

    private static String trimToNull(String value, Integer maxLength, String label) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (maxLength != null && trimmed.length() > maxLength) {
            throw new IllegalArgumentException(
                    (label == null ? "Value" : label) + " must be at most " + maxLength + " characters.");
        }
        return trimmed;
    }

    private static Set<String> distinctLowercased(Collection<String> values) {
        Set<String> result = new TreeSet<>();
        if (values == null) {
            return result;
        }
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                result.add(value.trim().toLowerCase(Locale.ROOT));
            }
        }
        return result;
    }
}
