package com.naukri.updater.service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Derives one Naukri search URL per target title from a user's profile.json
 * fields, using the recipe pinned live by the Story 15 spike:
 * {@code https://www.naukri.com/<title-slug>-jobs[-in-<city-slug>]} with
 * {@code ?experience=<minimum years>} (seniority-mapped, loose Naukri
 * overlap: a card matches when its range-max >= N) and {@code ?jobAge=<days>}
 * freshness. Story 14 semantics carry over: every run searches ALL of a
 * user's target_titles. Pure and static so the derivation (slug rules,
 * filters) is unit-testable without a browser or Spring context.
 */
final class NaukriSearchUrlBuilder {

    private NaukriSearchUrlBuilder() {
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
                                 int jobAgeDays,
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
            urls.add(buildUrl(base, title, location, jobAgeDays, seniority));
        }

        return urls;
    }

    private static String buildUrl(String base, String title, String location, int jobAgeDays, String seniority) {

        StringBuilder url = new StringBuilder(stripTrailingSlash(base));

        url.append('/').append(slugify(title)).append("-jobs");

        if (location != null && !location.isBlank()) {
            url.append("-in-").append(slugify(location.trim()));
        }

        List<String> params = new ArrayList<>();

        Integer minYears = mapMinExperienceYears(seniority);

        if (minYears != null) {
            params.add("experience=" + minYears);
        }

        if (jobAgeDays > 0) {
            params.add("jobAge=" + jobAgeDays);
        }

        if (!params.isEmpty()) {
            url.append('?').append(String.join("&", params));
        }

        return url.toString();
    }

    /*
     * Naukri slug rules (Story 15): lowercase, punctuation dropped,
     * whitespace runs collapsed to a single hyphen, no leading/trailing
     * hyphen. "AI/ML Software Engineer" -> "aiml-software-engineer" (the
     * slash is punctuation, not a separator).
     */
    private static String slugify(String value) {

        String lowered = value.trim().toLowerCase(Locale.ROOT);

        StringBuilder slug = new StringBuilder();

        for (int i = 0; i < lowered.length(); i++) {

            char c = lowered.charAt(i);

            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) {
                slug.append(c);
            } else if (Character.isWhitespace(c)) {
                appendHyphen(slug);
            }
            // everything else is punctuation ( / & ( ) . ! dashes ... ) — dropped
        }

        int end = slug.length();

        while (end > 0 && slug.charAt(end - 1) == '-') {
            end--;
        }

        return slug.substring(0, end);
    }

    private static void appendHyphen(StringBuilder slug) {

        if (slug.length() > 0 && slug.charAt(slug.length() - 1) != '-') {
            slug.append('-');
        }
    }

    /*
     * Story 15 pinned experience=<int> as MINIMUM years (rail control "N 0
     * Yrs 30 Yrs"; loose overlap, comma bands not parsed). Seniority ->
     * min-years: mid -> 2 (spike allows 2 or 3; 2 casts the wider net and the
     * overlap rule already excludes pure-fresher bands), senior/lead/
     * principal/staff -> 5 (spike band 5-7, lower bound for the same
     * reason). Entry maps to Naukri's default rail position 0, which is no
     * filter at all, so it is omitted; unknown values omit rather than guess.
     */
    private static Integer mapMinExperienceYears(String seniority) {

        if (seniority == null || seniority.isBlank()) {
            return null;
        }

        return switch (seniority.trim().toLowerCase(Locale.ROOT)) {
            case "entry", "junior", "intern" -> null;
            case "mid", "middle" -> 2;
            case "senior", "lead", "principal", "staff" -> 5;
            default -> null;
        };
    }

    private static String stripTrailingSlash(String base) {

        String stripped = base.trim();

        while (stripped.endsWith("/")) {
            stripped = stripped.substring(0, stripped.length() - 1);
        }

        return stripped;
    }
}
