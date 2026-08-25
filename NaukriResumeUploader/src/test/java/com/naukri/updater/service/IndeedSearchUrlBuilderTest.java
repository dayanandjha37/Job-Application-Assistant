package com.naukri.updater.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IndeedSearchUrlBuilderTest {

    private static final String BASE = "https://in.indeed.com/jobs";


    @Test
    void buildsOneUrlPerTargetTitleInProfileOrder() {

        List<String> urls = IndeedSearchUrlBuilder.buildAll(
                BASE,
                List.of("Backend Engineer", "Data Engineer", "Platform Engineer"),
                null,
                "Bengaluru",
                7,
                "mid");

        assertEquals(List.of(
                BASE + "?q=Backend+Engineer&l=Bengaluru&fromage=7&explvl=mid_level",
                BASE + "?q=Data+Engineer&l=Bengaluru&fromage=7&explvl=mid_level",
                BASE + "?q=Platform+Engineer&l=Bengaluru&fromage=7&explvl=mid_level"),
                urls);
    }


    @Test
    void everySearchCarriesTheSameLocationAndFilters() {

        List<String> urls = IndeedSearchUrlBuilder.buildAll(
                BASE,
                List.of("Backend Engineer", "Data Engineer"),
                null,
                "Bengaluru",
                7,
                "mid");

        for (String url : urls) {

            assertTrue(url.contains("l=Bengaluru"));

            assertTrue(url.contains("fromage=7"));

            assertTrue(url.contains("explvl=mid_level"));
        }
    }


    @Test
    void duplicateTitlesCollapseToOneSearch() {

        List<String> urls = IndeedSearchUrlBuilder.buildAll(
                BASE,
                List.of("Backend Engineer", " Backend Engineer ", "Data Engineer"),
                null,
                null,
                0,
                null);

        assertEquals(2, urls.size());

        assertTrue(urls.get(0).contains("q=Backend+Engineer"));

        assertTrue(urls.get(1).contains("q=Data+Engineer"));
    }


    @Test
    void fallsBackToCurrentTitleWhenTargetTitlesEmpty() {

        List<String> urls = IndeedSearchUrlBuilder.buildAll(
                BASE,
                List.of(),
                "QA Engineer",
                "Remote",
                7,
                null);

        assertEquals(List.of(BASE + "?q=QA+Engineer&l=Remote&fromage=7"), urls);
    }


    @Test
    void returnsEmptyListWhenNoTitleIsDerivable() {

        assertTrue(IndeedSearchUrlBuilder.buildAll(BASE, List.of(), null, "Bengaluru", 7, "mid").isEmpty());

        assertTrue(IndeedSearchUrlBuilder.buildAll(BASE, null, " ", "Bengaluru", 7, "mid").isEmpty());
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

        String url = IndeedSearchUrlBuilder.buildAll(
                BASE, List.of("Backend Engineer"), null, null, 7, "architect").get(0);

        assertTrue(url.contains("q=Backend+Engineer"));
        assertTrue(!url.contains("explvl"));

        assertTrue(!IndeedSearchUrlBuilder.buildAll(
                BASE, List.of("Backend Engineer"), null, null, 7, null).get(0).contains("explvl"));
    }


    @Test
    void zeroFromageOmitsFreshnessFilter() {

        String url = IndeedSearchUrlBuilder.buildAll(
                BASE, List.of("Backend Engineer"), null, null, 0, null).get(0);

        assertTrue(!url.contains("fromage"));
    }


    @Test
    void locationAndTitleAreUrlEncoded() {

        String url = IndeedSearchUrlBuilder.buildAll(
                BASE, List.of("Software Engineer, Backend"), null, "New Delhi, Delhi", 7, null).get(0);

        assertTrue(url.contains("q=Software+Engineer%2C+Backend"));
        assertTrue(url.contains("l=New+Delhi%2C+Delhi"));
    }


    private static String explvlFor(String seniority) {

        String url = IndeedSearchUrlBuilder.buildAll(BASE, List.of("Backend Engineer"), null, null, 7, seniority).get(0);

        return url.substring(url.indexOf("explvl=") + "explvl=".length());
    }
}
