package com.naukri.updater.service;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NaukriSearchUrlBuilderTest {

    private static final String BASE = "https://www.naukri.com";

    // The primary user's real target_titles (users/dayanand/profile.json) —
    // 16 entries incl. the Story 17 slug edge cases.
    private static final List<String> PRIMARY_TARGET_TITLES = List.of(
            "Software Engineer",
            "Software Developer",
            "Backend Engineer",
            "Backend Software Engineer",
            "Java Developer",
            "Java Backend Engineer",
            "Software Development Engineer",
            "Software Development Engineer II (SDE II)",
            "AI Engineer",
            "AI Software Engineer",
            "GenAI Engineer",
            "Generative AI Engineer",
            "AI Application Engineer",
            "GenAI Application Engineer",
            "LLM Application Engineer",
            "AI/ML Software Engineer");


    @Test
    void buildsOneUrlPerTargetTitleInProfileOrder() {

        List<String> urls = NaukriSearchUrlBuilder.buildAll(
                BASE,
                List.of("Backend Engineer", "Data Engineer", "Platform Engineer"),
                null,
                "Bengaluru",
                7,
                "mid");

        assertEquals(List.of(
                BASE + "/backend-engineer-jobs-in-bengaluru?experience=2&jobAge=7",
                BASE + "/data-engineer-jobs-in-bengaluru?experience=2&jobAge=7",
                BASE + "/platform-engineer-jobs-in-bengaluru?experience=2&jobAge=7"),
                urls);
    }


    @Test
    void everySearchCarriesTheSameLocationAndFilters() {

        List<String> urls = NaukriSearchUrlBuilder.buildAll(
                BASE,
                List.of("Backend Engineer", "Data Engineer"),
                null,
                "Bengaluru",
                7,
                "mid");

        for (String url : urls) {

            assertTrue(url.contains("-in-bengaluru"));

            assertTrue(url.contains("experience=2"));

            assertTrue(url.contains("jobAge=7"));
        }
    }


    @Test
    void duplicateTitlesCollapseToOneSearch() {

        List<String> urls = NaukriSearchUrlBuilder.buildAll(
                BASE,
                List.of("Backend Engineer", " Backend Engineer ", "Data Engineer"),
                null,
                null,
                0,
                null);

        assertEquals(2, urls.size());

        assertTrue(urls.get(0).endsWith("/backend-engineer-jobs"));

        assertTrue(urls.get(1).endsWith("/data-engineer-jobs"));
    }


    @Test
    void slugifiesThePrimarysRealEdgeCaseTitles() {

        assertEquals(BASE + "/ai-application-engineer-jobs",
                NaukriSearchUrlBuilder.buildAll(
                        BASE, List.of("AI Application Engineer"), null, null, 0, null).get(0));

        // Parentheses dropped, no double hyphen where they stood.
        assertEquals(BASE + "/software-development-engineer-ii-sde-ii-jobs",
                NaukriSearchUrlBuilder.buildAll(
                        BASE, List.of("Software Development Engineer II (SDE II)"), null, null, 0, null).get(0));

        // Slash is punctuation (dropped), not a separator.
        assertEquals(BASE + "/aiml-software-engineer-jobs",
                NaukriSearchUrlBuilder.buildAll(
                        BASE, List.of("AI/ML Software Engineer"), null, null, 0, null).get(0));
    }


    @Test
    void slugDropsPunctuationAndCollapsesSeparators() {

        // En-dash and ampersand (piyush's real current_title shape): dropped,
        // surrounding whitespace collapses to one hyphen.
        assertEquals(BASE + "/head-talent-acquisition-people-strategy-jobs",
                NaukriSearchUrlBuilder.buildAll(
                        BASE, List.of("Head – Talent Acquisition & People Strategy"), null, null, 0, null).get(0));

        // Multi-word city slug + trailing punctuation never leaks a hyphen.
        List<String> urls = NaukriSearchUrlBuilder.buildAll(
                BASE, List.of("SDE - 2!"), null, "New Delhi", 0, null);

        assertEquals(BASE + "/sde-2-jobs-in-new-delhi", urls.get(0));
    }


    @Test
    void appendsCitySlugSuffixOnlyWhenLocationPresent() {

        String withCity = NaukriSearchUrlBuilder.buildAll(
                BASE, List.of("Software Engineer"), null, "Bangalore", 0, null).get(0);

        String withoutCity = NaukriSearchUrlBuilder.buildAll(
                BASE, List.of("Software Engineer"), null, " ", 0, null).get(0);

        assertEquals(BASE + "/software-engineer-jobs-in-bangalore", withCity);

        assertEquals(BASE + "/software-engineer-jobs", withoutCity);
    }


    @Test
    void fallsBackToCurrentTitleWhenTargetTitlesEmpty() {

        List<String> urls = NaukriSearchUrlBuilder.buildAll(
                BASE,
                List.of(),
                "QA Engineer",
                "Remote",
                7,
                "senior");

        assertEquals(List.of(BASE + "/qa-engineer-jobs-in-remote?experience=5&jobAge=7"), urls);
    }


    @Test
    void returnsEmptyListWhenNoTitleIsDerivable() {

        assertTrue(NaukriSearchUrlBuilder.buildAll(BASE, List.of(), null, "Bengaluru", 7, "mid").isEmpty());

        assertTrue(NaukriSearchUrlBuilder.buildAll(BASE, null, " ", "Bengaluru", 7, "mid").isEmpty());
    }


    @Test
    void mapsSeniorityToMinimumExperienceYears() {

        assertEquals("2", experienceParamFor("mid"));

        assertEquals("2", experienceParamFor("Middle"));

        assertEquals("5", experienceParamFor("senior"));

        assertEquals("5", experienceParamFor("lead"));
    }


    @Test
    void entryJuniorAndUnknownSeniorityOmitExperienceFilter() {

        String url = NaukriSearchUrlBuilder.buildAll(
                BASE, List.of("Backend Engineer"), null, null, 7, "entry").get(0);

        assertTrue(url.contains("jobAge=7"));

        assertFalse(url.contains("experience"));

        assertFalse(NaukriSearchUrlBuilder.buildAll(
                BASE, List.of("Backend Engineer"), null, null, 0, "junior").get(0).contains("experience"));

        assertFalse(NaukriSearchUrlBuilder.buildAll(
                BASE, List.of("Backend Engineer"), null, null, 0, "architect").get(0).contains("experience"));

        assertFalse(NaukriSearchUrlBuilder.buildAll(
                BASE, List.of("Backend Engineer"), null, null, 0, null).get(0).contains("experience"));
    }


    @Test
    void zeroJobAgeOmitsFreshnessFilter() {

        String url = NaukriSearchUrlBuilder.buildAll(
                BASE, List.of("Backend Engineer"), null, null, 0, null).get(0);

        assertFalse(url.contains("jobAge"));

        assertEquals(BASE + "/backend-engineer-jobs", url);
    }


    @Test
    void yieldsOneValidUrlPerPrimaryTargetTitle() {

        List<String> urls = NaukriSearchUrlBuilder.buildAll(
                BASE, PRIMARY_TARGET_TITLES, null, null, 7, "mid");

        assertEquals(16, urls.size());

        assertEquals(16, urls.stream().collect(Collectors.toSet()).size());

        for (String url : urls) {

            // Slug chars only, single hyphens, -jobs path, both filters.
            assertTrue(url.matches(BASE + "/[a-z0-9]+(-[a-z0-9]+)*-jobs\\?experience=2&jobAge=7"), url);
        }

        // Story 15 pinned these two shapes live (20-card SRP, no redirect).
        assertEquals(BASE + "/software-engineer-jobs?experience=2&jobAge=7", urls.get(0));

        assertEquals(BASE + "/software-development-engineer-ii-sde-ii-jobs?experience=2&jobAge=7", urls.get(7));

        assertEquals(BASE + "/aiml-software-engineer-jobs?experience=2&jobAge=7", urls.get(15));
    }


    private static String experienceParamFor(String seniority) {

        String url = NaukriSearchUrlBuilder.buildAll(
                BASE, List.of("Backend Engineer"), null, null, 0, seniority).get(0);

        return url.substring(url.indexOf("experience=") + "experience=".length());
    }
}
