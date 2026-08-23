package com.naukri.updater.service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

/**
 * Derives an Indeed search URL from one user's profile.json fields. Pure and
 * static so the derivation (rotation, filters, encoding) is unit-testable
 * without a browser or Spring context.
 */
final class IndeedSearchUrlBuilder {

    private IndeedSearchUrlBuilder() {
    }

    /*
     * Returns null when no search title can be derived — the caller skips
     * that user instead of scraping an untargeted feed.
     */
    static String build(String base,
                        List<String> targetTitles,
                        String currentTitle,
                        String location,
                        int fromageDays,
                        String seniority,
                        int rotationSeed) {

        String title = pickTitle(targetTitles, currentTitle, rotationSeed);

        if (title == null) {
            return null;
        }

        StringBuilder url = new StringBuilder(base);

        url.append("?q=").append(encode(title));

        if (location != null && !location.isBlank()) {
            url.append("&l=").append(encode(location.trim()));
        }

        if (fromageDays > 0) {
            url.append("&fromage=").append(fromageDays);
        }

        String experienceLevel = mapExperienceLevel(seniority);

        if (experienceLevel != null) {
            url.append("&explvl=").append(experienceLevel);
        }

        return url.toString();
    }

    /*
     * Rotates through target_titles statelessly: the seed (day-of-year) modulo
     * the list size, so consecutive days search different titles without any
     * persisted state. Falls back to current_title when the list is empty.
     */
    private static String pickTitle(List<String> targetTitles, String currentTitle, int rotationSeed) {

        if (targetTitles != null && !targetTitles.isEmpty()) {

            int index = Math.floorMod(rotationSeed, targetTitles.size());

            String rotated = targetTitles.get(index);

            if (rotated != null && !rotated.isBlank()) {
                return rotated.trim();
            }
        }

        if (currentTitle != null && !currentTitle.isBlank()) {
            return currentTitle.trim();
        }

        return null;
    }

    /*
     * Indeed's explvl values are coarser than profile seniority; unknown
     * values omit the filter rather than guess.
     */
    private static String mapExperienceLevel(String seniority) {

        if (seniority == null || seniority.isBlank()) {
            return null;
        }

        return switch (seniority.trim().toLowerCase(Locale.ROOT)) {
            case "entry", "junior", "intern" -> "entry_level";
            case "mid", "middle" -> "mid_level";
            case "senior", "lead", "principal", "staff" -> "senior_level";
            default -> null;
        };
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
