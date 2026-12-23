package com.kittyp.vetregistry.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class VeterinarianNameMatcherTest {

    @ParameterizedTest
    @CsvSource({
            "Mr John Doe, John Doe",
            "Mrs. John Doe, John Doe",
            "Ms John Doe, John Doe",
            "DR. JOHN DOE, John Doe",
            "Dr John Doe, John Doe",
            "john doe, John Doe",
            "DOE JOHN, John Doe",
            "Doe John, John Doe",
            "  Dr.   John   Doe. , JOHN DOE",
            "John Jane Doe, Doe John Jane",
            "Sharad Deshmukh, DESHMUKH SHARAD",
            "Dr. Mr. John Doe, Doe John"
    })
    void matchesEquivalentFullTokenNames(String entered, String official) {
        assertTrue(VeterinarianNameMatcher.matches(entered, official));
    }

    @ParameterizedTest
    @CsvSource({
            "John Doe, John Jane Doe",
            "John Smith, John Doe",
            "Sumedh Niture, NITURE SUMEDH SANJAY",
            "John John Doe, John Doe",
            "John S Doe, John Smith Doe",
            "John, John Doe"
    })
    void rejectsMissingExtraOrDifferentTokens(String entered, String official) {
        assertFalse(VeterinarianNameMatcher.matches(entered, official));
    }

    @Test
    void supportsFirstAndLastTokenMatchOptionAAndRejectsInitialsOrMismatches() {
        assertTrue(VeterinarianNameMatcher.matchesFirstAndLast("Sumedh", "Niture", "NITURE SUMEDH SANJAY"));
        assertTrue(VeterinarianNameMatcher.matchesFirstAndLast("Dr. John", "Doe", "DOE JOHN JANE"));
        assertFalse(VeterinarianNameMatcher.matchesFirstAndLast("S", "Niture", "NITURE SUMEDH SANJAY"));
        assertFalse(VeterinarianNameMatcher.matchesFirstAndLast("Sumedh", "", "NITURE SUMEDH SANJAY"));
        assertFalse(VeterinarianNameMatcher.matchesFirstAndLast("John", "Smith", "JOHN DOE"));
        assertFalse(VeterinarianNameMatcher.matchesFirstAndLast("John", "John", "JOHN DOE"));
    }

    @Test
    void doesNotCorruptNamesStartingWithTitleLetters() {
        assertTrue(VeterinarianNameMatcher.matches("Dray Patel", "Patel Dray"));
        assertTrue(VeterinarianNameMatcher.matches("Mrunal Joshi", "JOSHI MRUNAL"));
        assertFalse(VeterinarianNameMatcher.matches("Dray Patel", "Ay Patel"));
        assertFalse(VeterinarianNameMatcher.matches("Mrunal Joshi", "Unal Joshi"));
    }

    @Test
    void producesCanonicalSortedKeyAndFiltersJunkNames() {
        assertEquals("doe jane john", VeterinarianNameMatcher.canonicalSortedKey("Dr. John   Jane, Doe."));
        assertFalse(VeterinarianNameMatcher.isJunkName("Sumedh Niture"));
        assertTrue(VeterinarianNameMatcher.isJunkName(""));
        assertTrue(VeterinarianNameMatcher.isJunkName("ZZTEST USER"));
        assertTrue(VeterinarianNameMatcher.isJunkName("..."));
    }

    @ParameterizedTest
    @ValueSource(strings = { "<script>x</script>", "A' OR '1'='1", "12345" })
    void flagsProbeAndNumericOnlyNamesAsJunk(String raw) {
        assertTrue(VeterinarianNameMatcher.isJunkName(raw));
    }
}
