package com.naukri.updater.model;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NaukriJobTest {

    // Jackson 3 (Spring Boot 4): java.time handled natively, ISO-8601 by default.
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static NaukriJob sampleJob() {

        return new NaukriJob(
                "naukri:248010900001",
                "naukri",
                "Acme Corp",
                "Backend Engineer",
                "Bengaluru, Karnataka",
                "https://www.naukri.com/job-listings-backend-engineer-acme-corp-bengalore-2-to-4-years-248010900001",
                "Full JD text with responsibilities.",
                "12 - 18 LPA",
                null,
                LocalDateTime.of(2026, 8, 29, 10, 15));
    }

    @Test
    void serializationContainsEveryField() throws Exception {

        JsonNode json = JSON.readTree(JSON.writeValueAsString(sampleJob()));

        for (String field : new String[]{
                "jobId", "ats", "company", "title", "location",
                "url", "description", "salary", "postedAt", "scrapedAt"}) {

            assertTrue(json.has(field), "serialized JSON missing field: " + field);
        }

        assertEquals("naukri:248010900001", json.get("jobId").asText());
        assertEquals("naukri", json.get("ats").asText());
        assertEquals("2026-08-29T10:15:00", json.get("scrapedAt").asText());
        assertTrue(json.get("postedAt").isNull());
    }

    @Test
    void roundTripsThroughJackson() throws Exception {

        NaukriJob original = sampleJob();

        String json = JSON.writeValueAsString(original);

        NaukriJob parsed = JSON.readValue(json, NaukriJob.class);

        assertEquals(original, parsed);
    }

    @Test
    void nullableExtrasSurviveRoundTrip() throws Exception {

        NaukriJob original = new NaukriJob(
                "naukri:248010900001",
                "naukri",
                null,
                "Backend Engineer",
                null,
                "https://www.naukri.com/job-listings-backend-engineer-acme-corp-bengalore-2-to-4-years-248010900001",
                "Full JD text.",
                null,
                null,
                LocalDateTime.of(2026, 8, 29, 10, 15));

        NaukriJob parsed = JSON.readValue(JSON.writeValueAsString(original), NaukriJob.class);

        assertEquals(original, parsed);
    }
}
