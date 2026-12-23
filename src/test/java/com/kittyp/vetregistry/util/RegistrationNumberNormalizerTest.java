package com.kittyp.vetregistry.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.kittyp.vetregistry.entity.VeterinaryCouncil;

class RegistrationNumberNormalizerTest {

    private static VeterinaryCouncil msvc() {
        return VeterinaryCouncil.builder()
                .councilCode("MH_MSVC")
                .stateUtCode("MH")
                .stateUtName("Maharashtra")
                .councilName("Maharashtra State Veterinary Council")
                .regNoPrefix("MSVC")
                .regNoFormatRegex("^MSVC\\d+$")
                .build();
    }

    private static VeterinaryCouncil gvc() {
        return VeterinaryCouncil.builder()
                .councilCode("GJ_VC")
                .stateUtCode("GJ")
                .stateUtName("Gujarat")
                .councilName("Gujarat Veterinary Council")
                .regNoPrefix("GUJSVC")
                .build();
    }

    private static VeterinaryCouncil noPrefixCouncil() {
        return VeterinaryCouncil.builder()
                .councilCode("KL_TEST")
                .stateUtCode("KL")
                .stateUtName("Kerala")
                .councilName("Test Prefixless Council")
                .regNoPrefix(null)
                .regNoFormatRegex(null)
                .build();
    }

    @ParameterizedTest
    @ValueSource(strings = { "MSVC-123", "msvc-123", "MSVC_123", "msvc_123", "MSVC 123", "msvc 123", "MSVC123", "msvc123", "123", "  M.S.V.C.-123  " })
    void normalizesEquivalentMsvcFormatsToCanonicalKey(String input) {
        String normalized = RegistrationNumberNormalizer.normalizeForCouncil(msvc(), input);
        assertEquals("MSVC123", normalized);
        assertTrue(RegistrationNumberNormalizer.isFormatResolvable(msvc(), normalized));
    }

    @Test
    void isolatesIdenticalNumbersAcrossDifferentCouncils() {
        String mh = RegistrationNumberNormalizer.normalizeForCouncil(msvc(), "123");
        String gj = RegistrationNumberNormalizer.normalizeForCouncil(gvc(), "123");
        assertEquals("MSVC123", mh);
        assertEquals("GUJSVC123", gj);
        assertNotEquals(mh, gj);
    }

    @ParameterizedTest
    @ValueSource(strings = { "GujSVC/25", "GUJSVC-25", "GVC-25", "G.V.C. 25", "gvc_25", "gvc25", "G.V.C.-25", "25" })
    void normalizesGujaratGvcAndDottedAliasesToCanonicalGujSvc(String input) {
        String normalized = RegistrationNumberNormalizer.normalizeForCouncil(gvc(), input);
        assertEquals("GUJSVC25", normalized);
        assertTrue(RegistrationNumberNormalizer.isFormatResolvable(gvc(), normalized));
    }

    @Test
    void supportsCouncilsWithoutPrefixWithoutAddingArtificialPrefix() {
        String normalized = RegistrationNumberNormalizer.normalizeForCouncil(noPrefixCouncil(), "  ab-123 / 4  ");
        assertEquals("AB1234", normalized);
        assertTrue(RegistrationNumberNormalizer.isFormatResolvable(noPrefixCouncil(), normalized));

        String bareDigits = RegistrationNumberNormalizer.normalizeForCouncil(noPrefixCouncil(), "456");
        assertEquals("456", bareDigits);
        assertTrue(RegistrationNumberNormalizer.isFormatResolvable(noPrefixCouncil(), bareDigits));
    }

    @Test
    void rejectsForeignPrefixAndUnresolvableFormats() {
        String foreign = RegistrationNumberNormalizer.normalizeForCouncil(msvc(), "GVC-123");
        assertEquals("GVC123", foreign);
        assertFalse(RegistrationNumberNormalizer.isFormatResolvable(msvc(), foreign));

        String withSuffix = RegistrationNumberNormalizer.normalizeForCouncil(msvc(), "MSVC-123A");
        assertEquals("MSVC123A", withSuffix);
        assertFalse(RegistrationNumberNormalizer.isFormatResolvable(msvc(), withSuffix));
        assertNotEquals("MSVC123", withSuffix);

        String garbage = RegistrationNumberNormalizer.normalizeForCouncil(msvc(), "???");
        assertFalse(RegistrationNumberNormalizer.isFormatResolvable(msvc(), garbage));
    }

    @Test
    void handlesBlankAndNullSafely() {
        assertNull(RegistrationNumberNormalizer.normalizeForCouncil(msvc(), null));
        assertNull(RegistrationNumberNormalizer.normalizeForCouncil(msvc(), "   "));
        assertTrue(RegistrationNumberNormalizer.isJunkRegistrationNumber("", null));
        assertTrue(RegistrationNumberNormalizer.isJunkRegistrationNumber("   ", null));
    }

    @ParameterizedTest
    @ValueSource(strings = { "0", "000", "MSVC-0", "ZZTEST123", "TEST", "DUMMY", "N/A", "<script>alert(1)</script>", "1' OR '1'='1", "123; DROP TABLE x" })
    void detectsJunkAndProbeRegistrationNumbers(String raw) {
        String normalized = RegistrationNumberNormalizer.normalizeForCouncil(msvc(), raw);
        assertTrue(RegistrationNumberNormalizer.isJunkRegistrationNumber(raw, normalized));
    }

    @Test
    void acceptsValidRegistrationNumbersAsNonJunk() {
        String normalized = RegistrationNumberNormalizer.normalizeForCouncil(msvc(), "MSVC-10884");
        assertFalse(RegistrationNumberNormalizer.isJunkRegistrationNumber("MSVC-10884", normalized));
    }
}
