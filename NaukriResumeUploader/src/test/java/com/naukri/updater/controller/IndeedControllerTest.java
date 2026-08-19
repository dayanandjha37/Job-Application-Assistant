package com.naukri.updater.controller;

import com.naukri.updater.model.IndeedJob;
import com.naukri.updater.service.IndeedJobExportService;
import com.naukri.updater.service.IndeedService;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class IndeedControllerTest {

    @TempDir
    Path tempDir;

    private IndeedJobExportService exportService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {

        AppLogger appLogger = new AppLogger();

        ReflectionTestUtils.setField(appLogger, "logFilePath",
                tempDir.resolve("test-app.log").toString());

        exportService = new IndeedJobExportService(appLogger);

        ReflectionTestUtils.setField(exportService, "exportFilePath",
                tempDir.resolve("indeed-jobs").resolve("indeed-jobs.jsonl").toString());

        mockMvc = MockMvcBuilders
                .standaloneSetup(new IndeedController(mock(IndeedService.class), exportService))
                .build();
    }

    private static IndeedJob job(String jk, LocalDateTime scrapedAt) {

        return new IndeedJob(
                "indeed:" + jk,
                "indeed",
                "Acme Corp",
                "Backend Engineer",
                "Bengaluru, Karnataka",
                "https://in.indeed.com/viewjob?jk=" + jk,
                "Full JD text.",
                null,
                null,
                scrapedAt);
    }

    @Test
    void jobsEndpointReturnsJsonArrayMatchingFileLines() throws Exception {

        exportService.append(job("jk1", LocalDateTime.of(2026, 8, 19, 10, 15)));
        exportService.append(job("jk2", LocalDateTime.of(2026, 8, 19, 11, 0)));

        mockMvc.perform(get("/api/indeed/jobs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].jobId").value("indeed:jk1"))
                .andExpect(jsonPath("$[0].ats").value("indeed"))
                .andExpect(jsonPath("$[1].jobId").value("indeed:jk2"));
    }

    @Test
    void jobsEndpointWithoutFileReturnsEmptyArray() throws Exception {

        mockMvc.perform(get("/api/indeed/jobs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void jobsEndpointAppliesSinceFilter() throws Exception {

        exportService.append(job("jkOld", LocalDateTime.of(2026, 8, 18, 9, 0)));
        exportService.append(job("jkNew", LocalDateTime.of(2026, 8, 19, 10, 15)));

        mockMvc.perform(get("/api/indeed/jobs")
                        .param("since", "2026-08-19T00:00:00"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].jobId").value("indeed:jkNew"));
    }
}
