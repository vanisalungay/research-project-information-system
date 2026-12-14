package com.rpis.backend.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Server-side validation of the structured Philippine address against the bundled catalog
 * generated from the same PSGC extract as the form ({@code public/locations/ph}).
 * Province/city/district parent relationships and the country are checked; barangays
 * only need to be present. The catalog loads lazily from the classpath; if unavailable,
 * the hierarchy checks are skipped rather than blocking submissions
 * (see {@link ProposalService#validateAddressHierarchy}).
 */
public final class PhilippineAddressCatalog {

    private static final Logger log = LoggerFactory.getLogger(PhilippineAddressCatalog.class);

    static final String RESOURCE = "/locations/ph-address-catalog.json";

    public static final String PHILIPPINES = "Philippines";

    private static final Object LOCK = new Object();
    private static volatile PhilippineAddressCatalog shared;
    private static volatile boolean loadAttempted;

    private record City(String name, String regionCode, String provinceCode, String districtCode) {
    }

    private final Set<String> countries = new HashSet<>();
    /** Region name (and dropdown label) -> region code; keys are normalised. */
    private final Map<String, String> regionCodeByName = new HashMap<>();
    private final Map<String, String> regionNameByCode = new HashMap<>();
    /** {@code regionCode + "|" + province name} -> province code. */
    private final Map<String, String> provinceCodeByName = new HashMap<>();
    private final Map<String, String> provinceNameByCode = new HashMap<>();
    /** {@code regionCode + "|" + district name} -> district code. */
    private final Map<String, String> districtCodeByName = new HashMap<>();
    private final Map<String, String> districtNameByCode = new HashMap<>();
    private final Set<String> regionsWithProvinces = new HashSet<>();
    private final List<City> cities = new ArrayList<>();

    private PhilippineAddressCatalog() {
    }

    /** Bundled catalog, or {@code null} when it cannot be read. */
    public static PhilippineAddressCatalog shared() {
        if (!loadAttempted) {
            synchronized (LOCK) {
                if (!loadAttempted) {
                    shared = loadFromClasspath();
                    loadAttempted = true;
                }
            }
        }
        return shared;
    }

    private static PhilippineAddressCatalog loadFromClasspath() {
        try (InputStream stream = PhilippineAddressCatalog.class.getResourceAsStream(RESOURCE)) {
            if (stream == null) {
                log.warn("Address catalog {} is missing from the classpath; the administrative "
                        + "hierarchy of a submitted address will not be verified.", RESOURCE);
                return null;
            }
            return fromJson(stream);
        } catch (Exception error) {
            log.warn("Address catalog {} could not be read ({}); the administrative hierarchy of a "
                    + "submitted address will not be verified.", RESOURCE, error.getMessage());
            return null;
        }
    }

    /** Reads a catalog from any stream (used by {@link #shared()} and tests). */
    static PhilippineAddressCatalog fromJson(InputStream stream) throws Exception {
        JsonNode root = new ObjectMapper().readTree(stream);
        PhilippineAddressCatalog catalog = new PhilippineAddressCatalog();

        for (JsonNode country : root.path("countries")) {
            catalog.countries.add(normalize(country.path("name").asText()));
        }
        for (JsonNode region : root.path("regions")) {
            String code = region.path("code").asText();
            String name = region.path("name").asText();
            String regionName = region.path("regionName").asText();
            catalog.regionNameByCode.put(code, name);
            catalog.regionCodeByName.put(normalize(name), code);
            // A client may post the displayed label "Region VIII - Eastern Visayas".
            if (!regionName.isBlank() && !regionName.equals(name)) {
                catalog.regionCodeByName.putIfAbsent(normalize(regionName + " \u2013 " + name), code);
            }
        }
        for (JsonNode province : root.path("provinces")) {
            String regionCode = province.path("regionCode").asText();
            String code = province.path("code").asText();
            String name = province.path("name").asText();
            catalog.provinceCodeByName.put(key(regionCode, name), code);
            catalog.provinceNameByCode.put(code, name);
            catalog.regionsWithProvinces.add(regionCode);
        }
        for (JsonNode district : root.path("districts")) {
            String regionCode = district.path("regionCode").asText();
            String code = district.path("code").asText();
            String name = district.path("name").asText();
            catalog.districtCodeByName.put(key(regionCode, name), code);
            catalog.districtNameByCode.put(code, name);
        }
        for (JsonNode city : root.path("cities")) {
            catalog.cities.add(new City(
                    city.path("name").asText(),
                    city.path("regionCode").asText(),
                    textOrNull(city.path("provinceCode")),
                    textOrNull(city.path("districtCode"))));
        }
        return catalog;
    }

    /** True when the name is one of the ISO 3166-1 countries the form offers. */
    public boolean isKnownCountry(String country) {
        return country != null && countries.contains(normalize(country));
    }

    public boolean isPhilippines(String country) {
        return country != null && PHILIPPINES.equalsIgnoreCase(country.trim());
    }

    public int countryCount() {
        return countries.size();
    }

    public int regionCount() {
        return regionNameByCode.size();
    }

    public int cityCount() {
        return cities.size();
    }

    public boolean hasRegion(String region) {
        return resolveRegionCode(region) != null;
    }

    /** True when PSGC defines provinces (every region but NCR). */
    public boolean regionHasProvinces(String region) {
        String regionCode = resolveRegionCode(region);
        return regionCode != null && regionsWithProvinces.contains(regionCode);
    }

    /** Returns {@code null} when every part belongs to its parent, otherwise the rejection reason. */
    public String describeProblem(String region, String province, String district, String municipality) {
        String regionCode = resolveRegionCode(region);
        if (regionCode == null) {
            return "Unknown Philippine region: " + trimToEmpty(region) + ".";
        }
        String regionName = regionNameByCode.get(regionCode);

        String provinceCode = null;
        if (isNotBlank(province)) {
            provinceCode = provinceCodeByName.get(key(regionCode, province.trim()));
            if (provinceCode == null) {
                return "Province \"" + province.trim() + "\" does not belong to " + regionName + ".";
            }
        }

        String districtCode = null;
        if (isNotBlank(district)) {
            districtCode = districtCodeByName.get(key(regionCode, district.trim()));
            if (districtCode == null) {
                return "District \"" + district.trim() + "\" does not belong to " + regionName + ".";
            }
        }

        // Section 01 of the Proposal Form no longer asks for a District, so a
        // province-less request is completed from the city itself: in NCR the PSGC
        // records the city's district, and an independent city (City of Isabela,
        // City of Cotabato) belongs to neither level. A region with provinces still
        // requires the province unless the city is independent.
        if (provinceCode == null && districtCode == null) {
            City city = findCity(regionCode, municipality);
            if (city == null) {
                return regionsWithProvinces.contains(regionCode)
                        ? "Province is required for the address."
                        : "Municipality / city \"" + trimToEmpty(municipality)
                                + "\" does not belong to " + regionName + ".";
            }
            if (regionsWithProvinces.contains(regionCode) && city.provinceCode() != null) {
                return "Province is required for the address.";
            }
        }

        City city = findCity(regionCode, municipality);
        if (city == null) {
            return "Municipality / city \"" + trimToEmpty(municipality) + "\" does not belong to "
                    + regionName + ".";
        }
        if (districtCode != null && !districtCode.equals(city.districtCode())) {
            return "Municipality / city \"" + city.name() + "\" does not belong to district \""
                    + districtNameByCode.get(districtCode) + "\".";
        }
        if (districtCode == null && provinceCode != null && !provinceCode.equals(city.provinceCode())) {
            return "Municipality / city \"" + city.name() + "\" does not belong to province \""
                    + provinceNameByCode.get(provinceCode) + "\".";
        }
        return null;
    }

    private City findCity(String regionCode, String municipality) {
        String wanted = trimToEmpty(municipality);
        if (wanted.isEmpty()) {
            return null;
        }
        for (City city : cities) {
            if (city.regionCode().equals(regionCode) && city.name().equals(wanted)) {
                return city;
            }
        }
        return null;
    }

    private boolean isIndependentCity(String regionCode, String municipality) {
        City city = findCity(regionCode, municipality);
        return city != null && city.provinceCode() == null && city.districtCode() == null;
    }

    /** PSGC code of a region, accepting its dropdown label as well. */
    private String resolveRegionCode(String region) {
        return regionCodeByName.get(normalize(region));
    }

    private static String key(String parentCode, String name) {
        return trimToEmpty(parentCode) + "|" + trimToEmpty(name);
    }

    /** Lower-cases, trims and folds dashes so labels match names. */
    private static String normalize(String value) {
        return trimToEmpty(value).toLowerCase().replace('\u2013', '-').replaceAll("\\s+", " ");
    }

    private static String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    private static boolean isNotBlank(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private static String textOrNull(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        String value = node.asText();
        return value == null || value.isBlank() ? null : value;
    }
}
