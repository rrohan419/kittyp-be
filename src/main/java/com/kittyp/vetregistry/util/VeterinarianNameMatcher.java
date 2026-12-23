package com.kittyp.vetregistry.util;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Reusable strict full-token multiset name normalizer and matcher.
 * <ul>
 *   <li>Case-, whitespace-, formatting-punctuation-, and common-title-insensitive
 *       ({@code Mr.}, {@code Mrs.}, {@code Ms.}, {@code Miss}, {@code Dr.}).</li>
 *   <li>Order-independent across first, middle, and last name tokens.</li>
 *   <li>No partial matching, no middle-name relaxation, no fuzzy matching.</li>
 * </ul>
 */
public final class VeterinarianNameMatcher {

    public static final int MAX_LENGTH = 255;

    private static final Pattern LEADING_TITLE = Pattern.compile(
            "^(?:dr|mr|mrs|ms|miss)(?:\\.\\s*|\\s+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern FORMATTING_PUNCT = Pattern.compile("[.,;'\"()]+");
    private static final Pattern PROBE_PATTERN = Pattern.compile(
            "(?i)(<script|'\\s*or\\s|\\bunion\\s+select\\b|--|;\\s*drop\\b|\\$\\{|\\.\\./)");

    private VeterinarianNameMatcher() {
    }

    public static boolean matches(String enteredName, String officialName) {
        List<String> left = tokenizeCanonical(enteredName);
        List<String> right = tokenizeCanonical(officialName);
        if (left.isEmpty() || right.isEmpty()) {
            return false;
        }
        return left.equals(right);
    }

    public static boolean matches(String firstName, String lastName, String officialName) {
        return matches(joinName(firstName, lastName), officialName);
    }

    /**
     * Option A: returns {@code true} when both {@code firstName} and {@code lastName}
     * contain non-empty full tokens (length >= 2) that all exist as distinct exact tokens
     * in {@code officialName} (e.g. {@code Sumedh Niture} vs {@code NITURE SUMEDH SANJAY}).
     * Rejects initials, single-part names, and any unmatched token.
     */
    public static boolean matchesFirstAndLast(String firstName, String lastName, String officialName) {
        List<String> firstTokens = tokenizeCanonical(firstName);
        List<String> lastTokens = tokenizeCanonical(lastName);
        List<String> official = tokenizeCanonical(officialName);
        if (firstTokens.isEmpty() || lastTokens.isEmpty() || official.isEmpty()) {
            return false;
        }
        java.util.ArrayList<String> submitted = new java.util.ArrayList<>(firstTokens.size() + lastTokens.size());
        submitted.addAll(firstTokens);
        submitted.addAll(lastTokens);
        if (submitted.stream().anyMatch(t -> t.length() < 2)) {
            return false;
        }
        java.util.ArrayList<String> remaining = new java.util.ArrayList<>(official);
        for (String token : submitted) {
            int idx = remaining.indexOf(token);
            if (idx < 0) {
                return false;
            }
            remaining.remove(idx);
        }
        return true;
    }

    public static String joinName(String firstName, String lastName) {
        String first = firstName == null ? "" : firstName.trim();
        String last = lastName == null ? "" : lastName.trim();
        return (first + " " + last).trim().replaceAll("\\s+", " ");
    }

    /** Returns sorted canonical tokens (preserving duplicates) or an empty list if blank. */
    public static List<String> tokenizeCanonical(String raw) {
        if (raw == null) {
            return List.of();
        }
        String value = raw.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
        if (value.isEmpty()) {
            return List.of();
        }
        String prev;
        do {
            prev = value;
            value = LEADING_TITLE.matcher(value).replaceFirst("").trim();
        } while (!value.equals(prev));
        if (value.isEmpty()) {
            return List.of();
        }
        value = FORMATTING_PUNCT.matcher(value).replaceAll(" ").trim();
        if (value.isEmpty()) {
            return List.of();
        }
        return Arrays.stream(value.split("\\s+"))
                .filter(t -> !t.isEmpty())
                .sorted()
                .toList();
    }

    public static String canonicalSortedKey(String raw) {
        String joined = String.join(" ", tokenizeCanonical(raw));
        return joined.length() <= MAX_LENGTH ? joined : joined.substring(0, MAX_LENGTH);
    }

    public static boolean isJunkName(String raw) {
        if (raw == null || raw.isBlank()) {
            return true;
        }
        String trimmed = raw.trim();
        if (trimmed.length() > MAX_LENGTH || RegistrationNumberNormalizer.hasControlChars(trimmed)) {
            return true;
        }
        String upper = trimmed.toUpperCase(Locale.ROOT);
        if (upper.startsWith("ZZTEST")) {
            return true;
        }
        if (PROBE_PATTERN.matcher(trimmed).find()
                || trimmed.indexOf('<') >= 0
                || trimmed.indexOf('>') >= 0) {
            return true;
        }
        int alphaCount = 0;
        for (int i = 0; i < trimmed.length(); i++) {
            if (Character.isLetter(trimmed.charAt(i))) {
                alphaCount++;
                if (alphaCount >= 2) {
                    return false;
                }
            }
        }
        return true;
    }
}
