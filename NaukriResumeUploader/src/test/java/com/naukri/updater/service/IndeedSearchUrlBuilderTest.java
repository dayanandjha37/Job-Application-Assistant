package com.naukri.updater.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IndeedSearchUrlBuilderTest {

    private static final String BASE = "https://in.indeed.com/jobs";


    @Test
    void buildsFullUrlWithEncodedTitleLocationAndFilters() {

        String url = IndeedSearchUrlBuilder.build(
                BASE,
                List.of("Software Developer"),
                null,
                "Bengaluru",
                7,
                "mid",
                0);

        assertEquals(BASE + "?q=Software+Developer&l=Bengaluru&fromage=7&explvl=mid_level", url);
    }

    @Test
    void rotatesThroughTargetTitlesBySeed() {

        List<String> titles = List.of("Backend Engineer", "Data Engineer", "Platform Engineer");

        String first = IndeedSearchUrlBuilder.build(BASE, titles, null, null, 0, null, 0);
        String second = IndeedSearchUrlBuilder.build(BASE, titles, null, null, 0, null, 1);
        String wraps = IndeedSearchUrlBuilder.build(BASE, titles, null, null, 0, null, 3);

        assertTrue(first.contains("q=Backend+Engineer"));
        assertTrue(second.contains("q=Data+Engineer"));
        assertTrue(wraps.contains("q=Backend+Engineer"));
    }

    @Test
    void negativeSeedWrapsLikePositiveSeed() {

        List<String> titles = List.of("Backend Engineer", "Data Engineer");

        String url = IndeedSearchUrlBuilder.build(BASE, titles, null, null, 0, null, -1);

        assertTrue(url.contains("q=Data+Engineer"));
    }

    @Test
    void fallsBackToCurrentTitleWhenTargetTitlesEmpty() {

        String url = IndeedSearchUrlBuilder.build(
                BASE,
                List.of(),
                "QA Engineer",
                "Remote",
                7,
                null,
                5);

        assertTrue(url.contains("q=QA+Engineer"));
    }

    @Test
    void returnsNullWhenNoTitleIsDerivable() {

        assertNull(IndeedSearchUrlBuilder.build(BASE, List.of(), null, "Bengaluru", 7, "mid", 0));

        assertNull(IndeedSearchUrlBuilder.build(BASE, null, " ", "Bengaluru", 7, "mid", 0));
    }

    @Test
    void mapsSeniorityToIndeedExperienceLevels() {

        assertEquals("entry_level", explvlFor("entry"));
        assertEquals("entry_level", explvlFor("Junior"));
        assertEquals("mid_level", explvlFor("mid"));
        assertEquals("senior_level", explvlFor("senior"));
        assertEquals("senior_level", explvlFor("lead"));
    }

    @Test
    void unknownOrMissingSeniorityOmitsExplvl() {

        String url = IndeedSearchUrlBuilder.build(
                BASE, List.of("Backend Engineer"), null, null, 7, "architect", 0);

        assertTrue(url.contains("q=Backend+Engineer"));
        assertTrue(!url.contains("explvl"));

        assertTrue(!IndeedSearchUrlBuilder.build(
                BASE, List.of("Backend Engineer"), null, null, 7, null, 0).contains("explvl"));
    }

    @Test
    void zeroFromageOmitsFreshnessFilter() {

        String url = IndeedSearchUrlBuilder.build(
                BASE, List.of("Backend Engineer"), null, null, 0, null, 0);

        assertTrue(!url.contains("fromage"));
    }

    @Test
    void locationAndTitleAreUrlEncoded() {

        String url = IndeedSearchUrlBuilder.build(
                BASE, List.of("Software Engineer, Backend"), null, "New Delhi, Delhi", 7, null, 0);

        assertTrue(url.contains("q=Software+Engineer%2C+Backend"));
        assertTrue(url.contains("l=New+Delhi%2C+Delhi"));
    }


    private static String explvlFor(String seniority) {

        String url = IndeedSearchUrlBuilder.build(BASE, List.of("Backend Engineer"), null, null, 7, seniority, 0);

        return url.substring(url.indexOf("explvl=") + "explvl=".length());
    }
}
