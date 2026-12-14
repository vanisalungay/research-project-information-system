package com.rpis.backend.service;

import com.rpis.backend.dto.ProposalRequest;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Server-side validation of the split Address/Contact sections
 * ({@link ProposalService#validateAddressAndContact}): the backend enforces the rules
 * independently of the form, while a client predating the split keeps working.
 */
class ProposalAddressContactValidationTest {

    private static ProposalRequest request() {
        ProposalRequest request = new ProposalRequest();
        request.setAddressCountry("Philippines");
        request.setAddressRegion("Northern Mindanao");
        request.setAddressProvince("Misamis Oriental");
        request.setAddressDistrict("");
        request.setAddressMunicipality("Naawan");
        request.setAddressBarangay("Balintad");
        request.setContactType("CONTACT_NUMBER");
        request.setContactValue("0917 123 4567");
        return request;
    }

    @Test
    void aCompleteAddressAndContactIsAccepted() {
        assertDoesNotThrow(() -> ProposalService.validateAddressAndContact(request()));
    }

    @Test
    void aRequestWithoutTheSplitSectionsIsNotAffected() {
        ProposalRequest legacy = new ProposalRequest();
        legacy.setAddress("San Miguel, Naawan / 0917 000 0000");

        assertDoesNotThrow(() -> ProposalService.validateAddressAndContact(legacy));
    }

    @Test
    void everyRequiredAddressPartIsEnforced() {
        // The country is omitted: the form no longer sends one, so the parts must be complete.
        for (String part : new String[] { "region", "municipality", "barangay" }) {
            ProposalRequest request = request();
            switch (part) {
                case "region" -> request.setAddressRegion("");
                case "municipality" -> request.setAddressMunicipality("");
                default -> request.setAddressBarangay("");
            }
            assertThrows(IllegalArgumentException.class,
                    () -> ProposalService.validateAddressAndContact(request),
                    "an address without its " + part + " must be rejected");
        }
    }

    @Test
    void anAddressWithoutACountryIsValidatedAsAPhilippineOne() {
        ProposalRequest withoutCountry = request();
        withoutCountry.setAddressCountry(null);

        assertDoesNotThrow(() -> ProposalService.validateAddressAndContact(withoutCountry));

        ProposalRequest wrongProvince = request();
        wrongProvince.setAddressCountry(null);
        wrongProvince.setAddressProvince("Leyte");
        assertThrows(IllegalArgumentException.class,
                () -> ProposalService.validateAddressAndContact(wrongProvince));
    }

    @Test
    void anAddressNeedsItsApplicableAreaLevel() {
        ProposalRequest missingBoth = request();
        missingBoth.setAddressProvince("");
        missingBoth.setAddressDistrict("");
        assertThrows(IllegalArgumentException.class,
                () -> ProposalService.validateAddressAndContact(missingBoth));

        // A province-less region (NCR) is identified by its city; a district is optional.
        ProposalRequest ncr = request();
        ncr.setAddressRegion("NCR");
        ncr.setAddressProvince("");
        ncr.setAddressDistrict("");
        ncr.setAddressMunicipality("City of Manila");
        assertDoesNotThrow(() -> ProposalService.validateAddressAndContact(ncr));

        ProposalRequest ncrWithDistrict = request();
        ncrWithDistrict.setAddressRegion("NCR");
        ncrWithDistrict.setAddressProvince("");
        ncrWithDistrict.setAddressDistrict("First District");
        ncrWithDistrict.setAddressMunicipality("City of Manila");
        assertDoesNotThrow(() -> ProposalService.validateAddressAndContact(ncrWithDistrict));
    }

    @Test
    void aSiteCountryMustBeThePhilippines() {
        ProposalRequest philippines = request();
        ProposalRequest.SiteDTO ph = new ProposalRequest.SiteDTO();
        ph.setCountry("Philippines");
        philippines.setSites(java.util.List.of(ph));
        assertDoesNotThrow(() -> ProposalService.validateAddressAndContact(philippines));

        ProposalRequest blank = request();
        ProposalRequest.SiteDTO noCountry = new ProposalRequest.SiteDTO();
        noCountry.setCountry("");
        blank.setSites(java.util.List.of(noCountry));
        assertDoesNotThrow(() -> ProposalService.validateAddressAndContact(blank));

        ProposalRequest foreign = request();
        ProposalRequest.SiteDTO japan = new ProposalRequest.SiteDTO();
        japan.setCountry("Japan");
        foreign.setSites(java.util.List.of(japan));
        assertThrows(IllegalArgumentException.class,
                () -> ProposalService.validateAddressAndContact(foreign),
                "a foreign site must be rejected by the API");
    }

    @Test
    void theContactValueMustMatchTheSelectedType() {
        ProposalRequest numberAsEmail = request();
        numberAsEmail.setContactType("EMAIL_ADDRESS");
        numberAsEmail.setContactValue("0917 123 4567");
        assertThrows(IllegalArgumentException.class,
                () -> ProposalService.validateAddressAndContact(numberAsEmail));

        ProposalRequest badEmail = request();
        badEmail.setContactType("EMAIL_ADDRESS");
        badEmail.setContactValue("not-an-email");
        assertThrows(IllegalArgumentException.class,
                () -> ProposalService.validateAddressAndContact(badEmail));

        ProposalRequest goodEmail = request();
        goodEmail.setContactType("EMAIL_ADDRESS");
        goodEmail.setContactValue("juan.delaacruz@msunaawan.edu.ph");
        assertDoesNotThrow(() -> ProposalService.validateAddressAndContact(goodEmail));
    }

    @Test
    void theContactTypeAndValueMustArriveTogether() {
        ProposalRequest valueWithoutType = request();
        valueWithoutType.setContactType(null);
        assertThrows(IllegalArgumentException.class,
                () -> ProposalService.validateAddressAndContact(valueWithoutType));

        ProposalRequest typeWithoutValue = request();
        typeWithoutValue.setContactValue("");
        assertThrows(IllegalArgumentException.class,
                () -> ProposalService.validateAddressAndContact(typeWithoutValue));

        ProposalRequest unsupportedType = request();
        unsupportedType.setContactType("PHONE");
        assertThrows(IllegalArgumentException.class,
                () -> ProposalService.validateAddressAndContact(unsupportedType));
    }

    @Test
    void philippineAndInternationalNumbersAreAccepted() {
        assertTrue(ProposalService.isValidContactNumber("0917 123 4567"));
        assertTrue(ProposalService.isValidContactNumber("+63 917 123 4567"));
        assertTrue(ProposalService.isValidContactNumber("(088) 555-1234"));
        assertTrue(ProposalService.isValidContactNumber("088-555-12-34"));

        assertFalse(ProposalService.isValidContactNumber("0917ABC4567"));
        assertFalse(ProposalService.isValidContactNumber("12345"));
        assertFalse(ProposalService.isValidContactNumber("12345678901234567"));
        assertFalse(ProposalService.isValidContactNumber("63+9123456789"));
        assertFalse(ProposalService.isValidContactNumber(""));
    }

    @Test
    void anInvalidContactNumberIsRejected() {
        ProposalRequest request = request();
        request.setContactValue("call me maybe");
        assertThrows(IllegalArgumentException.class,
                () -> ProposalService.validateAddressAndContact(request));
    }

    @Test
    void anAddressPartThatDoesNotBelongToItsParentIsRejected() {
        // Leyte is a province of Region VIII, not of Region X (Northern Mindanao).
        ProposalRequest wrongProvince = request();
        wrongProvince.setAddressProvince("Leyte");
        assertThrows(IllegalArgumentException.class,
                () -> ProposalService.validateAddressAndContact(wrongProvince));

        // Naawan is a municipality of Misamis Oriental, not of Camiguin.
        ProposalRequest wrongProvinceForCity = request();
        wrongProvinceForCity.setAddressProvince("Camiguin");
        assertThrows(IllegalArgumentException.class,
                () -> ProposalService.validateAddressAndContact(wrongProvinceForCity));

        // Neither does a city of another region belong to this one.
        ProposalRequest cityOfAnotherRegion = request();
        cityOfAnotherRegion.setAddressMunicipality("City of Manila");
        assertThrows(IllegalArgumentException.class,
                () -> ProposalService.validateAddressAndContact(cityOfAnotherRegion));

        ProposalRequest unknownRegion = request();
        unknownRegion.setAddressRegion("Northern Mindano");
        assertThrows(IllegalArgumentException.class,
                () -> ProposalService.validateAddressAndContact(unknownRegion));
    }

    @Test
    void anUnknownCountryIsRejected() {
        ProposalRequest request = request();
        request.setAddressCountry("Atlantis");
        assertThrows(IllegalArgumentException.class,
                () -> ProposalService.validateAddressAndContact(request));
    }

    @Test
    void aForeignAddressIsTypedInAndKeepsTheProvinceOrDistrictRule() {
        ProposalRequest foreign = request();
        foreign.setAddressCountry("Japan");
        foreign.setAddressRegion("Kanto");
        foreign.setAddressProvince("Tokyo");
        foreign.setAddressMunicipality("Shinjuku");
        foreign.setAddressBarangay("Kabukicho");
        assertDoesNotThrow(() -> ProposalService.validateAddressAndContact(foreign));

        ProposalRequest withoutArea = request();
        withoutArea.setAddressCountry("Japan");
        withoutArea.setAddressRegion("Kanto");
        withoutArea.setAddressProvince("");
        withoutArea.setAddressDistrict("");
        assertThrows(IllegalArgumentException.class,
                () -> ProposalService.validateAddressAndContact(withoutArea));
    }

    @Test
    void anIndependentCityIsCompleteWithoutAProvince() {
        ProposalRequest isabela = request();
        isabela.setAddressRegion("Zamboanga Peninsula");
        isabela.setAddressProvince("");
        isabela.setAddressDistrict("");
        isabela.setAddressMunicipality("City of Isabela");
        isabela.setAddressBarangay("Balintad");
        assertDoesNotThrow(() -> ProposalService.validateAddressAndContact(isabela));

        ProposalRequest dipolog = request();
        dipolog.setAddressRegion("Zamboanga Peninsula");
        dipolog.setAddressProvince("");
        dipolog.setAddressDistrict("");
        dipolog.setAddressMunicipality("City of Dipolog");
        assertThrows(IllegalArgumentException.class,
                () -> ProposalService.validateAddressAndContact(dipolog));
    }
}
