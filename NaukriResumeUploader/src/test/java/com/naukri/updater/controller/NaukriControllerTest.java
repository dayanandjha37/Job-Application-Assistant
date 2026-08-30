package com.naukri.updater.controller;

import com.naukri.updater.model.NaukriJob;
import com.naukri.updater.service.JobExportService;
import com.naukri.updater.service.NaukriScrapeService;
import com.naukri.updater.util.AppLogger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.nio.file.Path;
import java.time.LocalDateTime;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/*
 * Story 21: NaukriController must behave exactly like its Indeed
 * counterpart — a 202-accepted async process trigger and a JSONL read-back
 * endpoint. Standalone MockMvc, IndeedControllerTest pattern; the scrape
 * service is a mock so no browser is ever launched. The read-back is
 * backed by the real JobExportService pointed at a temp export dir, with
 * Naukri files at <exportDir>/naukri/<user>.jsonl.
 */
class NaukriControllerTest {

    @TempDir
    Path tempDir;

    private Path naukriDir;

    private JobExportService exportService;

    private NaukriScrapeService scrapeService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {

        AppLogger appLogger = new AppLogger();

        ReflectionTestUtils.setField(appLogger, "logFilePath",
                tempDir.resolve("test-app.log").toString());

        exportService = new JobExportService(appLogger);

        ReflectionTestUtils.setField(exportService, "exportFilePath",
                tempDir.resolve("indeed-jobs").resolve("indeed-jobs.jsonl").toString());

        ReflectionTestUtils.setField(exportService, "exportDirPath",
                tempDir.resolve("indeed-jobs").toString());

        naukriDir = tempDir.resolve("indeed-jobs").resolve("naukri");

        scrapeService = mock(NaukriScrapeService.class);

        mockMvc = MockMvcBuilders
                .standaloneSetup(new NaukriController(scrapeService, exportService))
                .build();
    }

    private static NaukriJob job(String id, LocalDateTime scrapedAt) {

        return new NaukriJob(
                "naukri:" + id,
                "naukri",
                "Acme Corp",
                "Backend Engineer",
                "Bengaluru",
                "https://www.naukri.com/job-listings-backend-engineer-acme-corp-bengalore-2-to-4-years-" + id,
                "Full JD text.",
                null,
                null,
                scrapedAt);
    }

    @Test
    void processEndpointStartsTheScrapeAsynchronously() throws Exception {

        mockMvc.perform(post("/api/naukri/process"))
                .andExpect(status().isAccepted())
                .andExpect(content().string("Naukri job processing started."));

        // CompletableFuture.runAsync — eventually, not synchronously.
        verify(scrapeService, timeout(2_000)).processJobs();
    }

    @Test
    void jobsEndpointReturnsJsonArrayMatchingFileLines() throws Exception {

        exportService.append(naukriDir.resolve("dayanand.jsonl"),
                job("248010900001", LocalDateTime.of(2026, 8, 29, 10, 15)));

        exportService.append(naukriDir.resolve("piyush.jsonl"),
                job("248010900002", LocalDateTime.of(2026, 8, 29, 11, 0)));

        mockMvc.perform(get("/api/naukri/jobs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].jobId").value("naukri:248010900001"))
                .andExpect(jsonPath("$[0].ats").value("naukri"))
                .andExpect(jsonPath("$[1].jobId").value("naukri:248010900002"));
    }

    @Test
    void jobsEndpointWithoutFilesReturnsEmptyArray() throws Exception {

        mockMvc.perform(get("/api/naukri/jobs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void jobsEndpointAppliesSinceFilter() throws Exception {

        exportService.append(naukriDir.resolve("dayanand.jsonl"),
                job("248010900001", LocalDateTime.of(2026, 8, 28, 9, 0)));

        exportService.append(naukriDir.resolve("dayanand.jsonl"),
                job("248010900002", LocalDateTime.of(2026, 8, 29, 10, 15)));

        mockMvc.perform(get("/api/naukri/jobs")
                        .param("since", "2026-08-29T00:00:00"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].jobId").value("naukri:248010900002"));
    }
}
