package com.naukri.updater.model;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IndeedJobTest {

    // Jackson 3 (Spring Boot 4): java.time handled natively, ISO-8601 by default.
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static IndeedJob sampleJob() {

        return new IndeedJob(
                "indeed:abc123",
                "indeed",
                "Acme Corp",
                "Backend Engineer",
                "Bengaluru, Karnataka",
                "https://in.indeed.com/viewjob?jk=abc123",
                "Full JD text with responsibilities.",
                "₹12,00,000 - ₹18,00,000 a year",
                LocalDateTime.of(2026, 8, 16, 9, 0),
                LocalDateTime.of(2026, 8, 19, 10, 15));
    }

    @Test
    void serializationContainsEveryField() throws Exception {

        JsonNode json = JSON.readTree(JSON.writeValueAsString(sampleJob()));

        for (String field : new String[]{
                "jobId", "ats", "company", "title", "location",
                "url", "description", "salary", "postedAt", "scrapedAt"}) {

            assertTrue(json.has(field), "serialized JSON missing field: " + field);
        }

        assertEquals("indeed:abc123", json.get("jobId").asText());
        assertEquals("indeed", json.get("ats").asText());
        assertEquals("2026-08-19T10:15:00", json.get("scrapedAt").asText());
    }

    @Test
    void roundTripsThroughJackson() throws Exception {

        IndeedJob original = sampleJob();

        String json = JSON.writeValueAsString(original);

        IndeedJob parsed = JSON.readValue(json, IndeedJob.class);

        assertEquals(original, parsed);
    }

    @Test
    void nullableExtrasSurviveRoundTrip() throws Exception {

        IndeedJob original = new IndeedJob(
                "indeed:abc123",
                "indeed",
                null,
                "Backend Engineer",
                null,
                "https://in.indeed.com/viewjob?jk=abc123",
                "Full JD text.",
                null,
                null,
                LocalDateTime.of(2026, 8, 19, 10, 15));

        IndeedJob parsed = JSON.readValue(JSON.writeValueAsString(original), IndeedJob.class);

        assertEquals(original, parsed);
    }
}
