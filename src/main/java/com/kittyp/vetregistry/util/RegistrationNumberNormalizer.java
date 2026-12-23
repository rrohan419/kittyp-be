package com.kittyp.vetregistry.util;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import com.kittyp.vetregistry.entity.VeterinaryCouncil;

/**
 * Reusable, council-aware registration number normalization and junk filtering.
 * Shared identically across ingestion, signup verification, doctor settings re-checks,
 * admin rechecks, and duplicate detection.
 */
public final class RegistrationNumberNormalizer {

    public static final int MAX_LENGTH = 100;

    private static final Pattern APPROVED_SEPARATORS = Pattern.compile("[\\s\\-_/:.]+");
    private static final Pattern DIGITS_ONLY = Pattern.compile("^\\d+$");
    private static final Pattern ALL_ZEROS = Pattern.compile("^0+$");
    private static final Pattern HAS_DIGIT = Pattern.compile(".*\\d.*");
    private static final Pattern HAS_ALNUM = Pattern.compile(".*[A-Z0-9].*");
    private static final Pattern PREFIX_THEN_ZEROS = Pattern.compile("^[A-Z]+0+$");
    /** Council-scoped alternate prefixes mapped to the council's canonical {@code regNoPrefix}. */
    private static final Map<String, Set<String>> COUNCIL_PREFIX_ALIASES = Map.of(
            "GJ_VC", Set.of("GVC"));
    private static final Set<String> JUNK_EXACT_TOKENS = Set.of(
            "TEST", "TESTING", "DUMMY", "SAMPLE", "NA", "NIL", "NONE", "FAKE", "NULL", "UNDEFINED", "UNKNOWN");
    private static final Pattern PROBE_PATTERN = Pattern.compile(
            "(?i)(<script|'\\s*or\\s|\\bunion\\s+select\\b|--|;\\s*drop\\b|\\$\\{|\\.\\./)");

    private RegistrationNumberNormalizer() {
    }

    /**
     * Normalizes a registration number inside the given council's context.
     * <ul>
     *   <li>Trims, uppercases ({@link Locale#ROOT}), strips approved separators
     *       ({@code space}, {@code -}, {@code _}, {@code /}, {@code :}, {@code .}).</li>
     *   <li>When {@code council.regNoPrefix} is configured (e.g. {@code MSVC}) and the cleaned value
     *       is digits-only (e.g. {@code 123}), prepends the council prefix ({@code MSVC123}).</li>
     *   <li>When {@code council.regNoPrefix} is {@code null} or blank, never adds an artificial prefix.</li>
     *   <li>Never strips foreign prefixes (e.g. {@code GVC123} under {@code MH_MSVC}) or meaningful
     *       trailing suffixes (e.g. {@code MSVC123A}).</li>
     * </ul>
     */
    public static String normalizeForCouncil(VeterinaryCouncil council, String raw) {
        String cleaned = cleanBasic(raw);
        if (cleaned == null) {
            return null;
        }
        String prefix = council == null ? null : cleanBasic(council.getRegNoPrefix());
        if (prefix != null) {
            if (DIGITS_ONLY.matcher(cleaned).matches()) {
                return prefix + cleaned;
            }
            Set<String> aliases = council.getCouncilCode() == null
                    ? Set.of()
                    : COUNCIL_PREFIX_ALIASES.getOrDefault(council.getCouncilCode().toUpperCase(Locale.ROOT), Set.of());
            for (String alias : aliases) {
                if (cleaned.startsWith(alias) && DIGITS_ONLY.matcher(cleaned.substring(alias.length())).matches()) {
                    return prefix + cleaned.substring(alias.length());
                }
            }
        }
        return cleaned;
    }

    public static String cleanBasic(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        String upper = trimmed.toUpperCase(Locale.ROOT);
        String collapsed = APPROVED_SEPARATORS.matcher(upper).replaceAll("");
        return collapsed.isEmpty() ? null : collapsed;
    }

    /**
     * Returns {@code true} only when the normalized registration number safely matches
     * the council's expected format. Unresolvable formats and foreign prefixes return
     * {@code false} so callers route to {@code MANUAL_REVIEW_REQUIRED} instead of guessing
     * or returning {@code NOT_FOUND}.
     */
    public static boolean isFormatResolvable(VeterinaryCouncil council, String normalized) {
        if (!hasValidCharacters(normalized)) {
            return false;
        }
        if (council == null) {
            return HAS_ALNUM.matcher(normalized).matches();
        }
        String regex = council.getRegNoFormatRegex();
        if (regex != null && !regex.isBlank()) {
            return Pattern.compile(regex).matcher(normalized).matches();
        }
        String prefix = cleanBasic(council.getRegNoPrefix());
        if (prefix != null) {
            return normalized.startsWith(prefix) && HAS_DIGIT.matcher(normalized).matches();
        }
        return HAS_ALNUM.matcher(normalized).matches();
    }

    /**
     * Identifies placeholder, test, SQLi/XSS probe, or malformed registration numbers
     * that must be skipped during registry ingestion.
     */
    public static boolean isJunkRegistrationNumber(String raw, String normalized) {
        if (raw == null || raw.isBlank() || normalized == null || normalized.isBlank()) {
            return true;
        }
        String trimmedRaw = raw.trim();
        if (trimmedRaw.length() > MAX_LENGTH || normalized.length() > MAX_LENGTH) {
            return true;
        }
        if (hasControlChars(trimmedRaw) || hasControlChars(normalized)) {
            return true;
        }
        if (PROBE_PATTERN.matcher(trimmedRaw).find()
                || trimmedRaw.indexOf('<') >= 0
                || trimmedRaw.indexOf('>') >= 0
                || trimmedRaw.indexOf(';') >= 0
                || trimmedRaw.indexOf('\'') >= 0) {
            return true;
        }
        if (ALL_ZEROS.matcher(normalized).matches() || PREFIX_THEN_ZEROS.matcher(normalized).matches()) {
            return true;
        }
        if (normalized.startsWith("ZZTEST") || JUNK_EXACT_TOKENS.contains(normalized)) {
            return true;
        }
        return !HAS_ALNUM.matcher(normalized).matches();
    }

    public static boolean hasValidCharacters(String value) {
        if (value == null || value.isBlank() || value.length() > MAX_LENGTH) {
            return false;
        }
        return !hasControlChars(value);
    }

    static boolean hasControlChars(String value) {
        for (int i = 0; i < value.length(); i++) {
            if (Character.isISOControl(value.charAt(i))) {
                return true;
            }
        }
        return false;
    }
}
