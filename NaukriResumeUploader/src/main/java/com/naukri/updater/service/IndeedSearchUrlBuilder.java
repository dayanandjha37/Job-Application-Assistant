package com.naukri.updater.service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Derives one Indeed search URL per target title from a user's profile.json
 * fields. Story 14: every run searches ALL of a user's target_titles — the
 * old day-of-year rotation was deleted outright (same no-dead-code rule as
 * Story 3). Pure and static so the derivation (title list, filters,
 * encoding) is unit-testable without a browser or Spring context.
 */
final class IndeedSearchUrlBuilder {

    private IndeedSearchUrlBuilder() {
    }

    /*
     * One URL per target_titles entry, in profile order, each carrying the
     * same location/freshness/experience filters. Falls back to a single
     * current_title URL when the list yields no usable title. An empty
     * return value means no search title can be derived — the caller skips
     * that user instead of scraping an untargeted feed.
     */
    static List<String> buildAll(String base,
                                 List<String> targetTitles,
                                 String currentTitle,
                                 String location,
                                 int fromageDays,
                                 String seniority) {

        Set<String> titles = new LinkedHashSet<>();

        if (targetTitles != null) {

            for (String title : targetTitles) {

                if (title != null && !title.isBlank()) {
                    titles.add(title.trim());
                }
            }
        }

        if (titles.isEmpty() && currentTitle != null && !currentTitle.isBlank()) {
            titles.add(currentTitle.trim());
        }

        List<String> urls = new ArrayList<>();

        for (String title : titles) {
            urls.add(buildUrl(base, title, location, fromageDays, seniority));
        }

        return urls;
    }

    private static String buildUrl(String base, String title, String location, int fromageDays, String seniority) {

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
