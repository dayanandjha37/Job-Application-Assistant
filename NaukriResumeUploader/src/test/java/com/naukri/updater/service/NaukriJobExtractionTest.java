package com.naukri.updater.service;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.TimeoutError;
import com.naukri.updater.model.NaukriJob;
import com.naukri.updater.model.NaukriUserTarget;
import com.naukri.updater.util.AppLogger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/*
 * Pins the Story 19 JD-page contract of NaukriScrapeService: extraction
 * builds a complete NaukriJob from the Story 15 anchors, every extra degrades
 * to null instead of failing the job, a missing/empty description skips only
 * that job, and both dedupe layers (in-session harvest set + per-file export
 * check) run BEFORE a page is opened.
 *
 * Playwright's Page and Locator are interfaces, so the tests drive the real
 * service methods through tiny JDK-proxy fakes that answer the handful of
 * methods the scrape path calls — no browser, no network. The fake locator
 * throws Playwright's TimeoutError from waitFor() when its selector is
 * absent, mirroring the real wait that processSingleJob catches.
 */
class NaukriJobExtractionTest {

    // Story 15 selector literals, repeated verbatim so drift breaks loudly.
    private static final String SECTION = "section[class*='job-desc']";

    private static final String TITLE = "h1[title]";

    private static final String COMPANY = "div[class*='jd-header-comp-name'] a";

    private static final String LOCATION = "div[class*='jhc__loc'] span";

    private static final String SALARY = "div[class*='jhc__salary'] span";

    @TempDir
    Path tempDir;

    private AppLogger appLogger;

    private Path logFile;

    private Path exportFile;

    private JobExportService exportService;

    private NaukriScrapeService scrapeService;

    @BeforeEach
    void setUp() {

        appLogger = new AppLogger();

        logFile = tempDir.resolve("test-app.log");

        ReflectionTestUtils.setField(appLogger, "logFilePath", logFile.toString());

        exportFile = tempDir.resolve("indeed-jobs").resolve("naukri").resolve("dayanand.jsonl");

        exportService = new JobExportService(appLogger);

        scrapeService = new NaukriScrapeService(
                appLogger,
                exportService,
                new JobhuntUserService(appLogger),
                new JobExportRepoPushService(appLogger));
    }

    private NaukriUserTarget target() {

        return new NaukriUserTarget(
                "dayanand",
                List.of("https://www.naukri.com/backend-engineer-jobs"),
                Path.of("naukri-profile"),
                exportFile,
                true);
    }

    private static Map<String, String> harvest(String... idUrlPairs) {

        Map<String, String> jobs = new LinkedHashMap<>();

        for (int i = 0; i < idUrlPairs.length; i += 2) {
            jobs.put(idUrlPairs[i], idUrlPairs[i + 1]);
        }

        return jobs;
    }

    private static NaukriJob naukriJob(String id, String title) {

        return new NaukriJob(
                "naukri:" + id,
                "naukri",
                "Acme Corp",
                title,
                "Bengaluru",
                "https://www.naukri.com/job-listings-x-" + id,
                "Full JD text.",
                null,
                null,
                LocalDateTime.of(2026, 8, 30, 1, 0));
    }

    private static Page completeJdPage() {

        return fakePage(
                Map.of(
                        SECTION, "Job description\nOwn the payments platform end to end.\nMentor junior engineers.",
                        COMPANY, "Acme Corp\n4.2",
                        LOCATION, "Bengaluru",
                        SALARY, "₹ 6-11 LPA"),
                Map.of(TITLE + "|title", "Backend Engineer III"));
    }


    // ============================================================
    // RECORD SHAPE (extraction — Story 15 anchors)
    // ============================================================

    @Test
    void buildsACompleteRecordFromTheStory15Anchors() {

        NaukriJob job = scrapeService.extractNaukriJob(
                completeJdPage(),
                "248010900001",
                "https://www.naukri.com/job-listings-backend-engineer-acme-bengaluru-248010900001");

        assertEquals("naukri:248010900001", job.jobId());

        assertEquals("naukri", job.ats());

        // h1[title] attribute is the pinned title anchor.
        assertEquals("Backend Engineer III", job.title());

        // The company anchor can carry a rating line; only the first line is
        // the company name (Indeed precedent).
        assertEquals("Acme Corp", job.company());

        assertEquals("Bengaluru", job.location());

        assertEquals("₹ 6-11 LPA", job.salary());

        // The leading "Job description" heading line is stripped; the body
        // keeps its own line structure.
        assertEquals("Own the payments platform end to end.\nMentor junior engineers.", job.description());

        // Cards show relative ages only, so postedAt starts null.
        assertNull(job.postedAt());

        assertNotNull(job.scrapedAt());
    }

    @Test
    void extrasDegradeToNullAndNeverFailTheJob() {

        // Only the JD section exists — no header anchors at all.
        Page page = fakePage(Map.of(SECTION, "Job description\nBuild backend services."), Map.of());

        NaukriJob job = scrapeService.extractNaukriJob(page, "248010900002", "https://www.naukri.com/job-2");

        // Title defaults rather than failing the job.
        assertEquals("Naukri Job", job.title());

        assertNull(job.company());

        assertNull(job.location());

        assertNull(job.salary());

        assertEquals("Build backend services.", job.description());
    }

    @Test
    void notDisclosedSalaryDegradesToNull() {

        Page page = fakePage(
                Map.of(SECTION, "Job description\nBody.", SALARY, "Not Disclosed"),
                Map.of(TITLE + "|title", "Backend Engineer"));

        assertNull(scrapeService.extractNaukriJob(page, "248010900003", "https://www.naukri.com/job-3").salary());
    }

    @Test
    void headingOnlyDescriptionIsTreatedAsMissing() {

        Page page = fakePage(Map.of(SECTION, "Job description"), Map.of());

        assertNull(scrapeService.extractNaukriJob(page, "248010900004", "https://www.naukri.com/job-4").description());
    }


    // ============================================================
    // SKIP + DEDUPE SEMANTICS (processSingleJob / processHarvestedJobs)
    // ============================================================

    @Test
    void missingDescriptionSkipsOnlyThatJobAndLaterJobsAreUnaffected() throws IOException {

        Page noDescription = fakePage(Map.of(), Map.of());

        Page goodPage = completeJdPage();

        List<String> visited = new ArrayList<>();

        scrapeService.processHarvestedJobs(
                target(),
                harvest(
                        "111", "https://www.naukri.com/job-111",
                        "222", "https://www.naukri.com/job-222"),
                (jobId, jobUrl) -> {

                    visited.add(jobId);

                    return scrapeService.processSingleJob(
                            "111".equals(jobId) ? noDescription : goodPage,
                            target(),
                            jobId,
                            jobUrl);
                });

        // The skip returned "continue": the next job of the search ran.
        assertEquals(List.of("111", "222"), visited);

        // Only the job with a description was exported.
        List<String> lines = Files.readAllLines(exportFile);

        assertEquals(1, lines.size());

        assertTrue(lines.get(0).contains("naukri:222"));

        String log = Files.readString(logFile);

        assertTrue(log.contains("Naukri job description not found. Skipping 111"));

        assertTrue(log.contains("Exported job to " + exportFile + ": naukri:222"));
    }

    @Test
    void alreadyExportedJobIdsAreSkippedBeforeThePageIsOpened() throws IOException {

        exportService.append(exportFile, naukriJob("248010900009", "Already There"));

        List<String> opened = new ArrayList<>();

        scrapeService.processHarvestedJobs(
                target(),
                harvest(
                        "248010900009", "https://www.naukri.com/job-9",
                        "248010900010", "https://www.naukri.com/job-10"),
                (jobId, jobUrl) -> {

                    // The page-open step: an already-exported id must never
                    // reach it.
                    opened.add(jobId);

                    return true;
                });

        assertEquals(List.of("248010900010"), opened);

        assertTrue(Files.readString(logFile).contains("Already exported Naukri job: 248010900009"));

        assertEquals(1, Files.readAllLines(exportFile).size());
    }

    @Test
    void inSessionHarvestedJobsAreNotReopenedByALaterSearch() throws IOException {

        Map<String, String> jobs = harvest("248010900011", "https://www.naukri.com/job-11");

        List<String> opened = new ArrayList<>();

        scrapeService.processHarvestedJobs(target(), jobs, (jobId, jobUrl) -> {
            opened.add(jobId);
            return true;
        });

        // Second search surfacing the same card: nothing is reopened.
        scrapeService.processHarvestedJobs(target(), jobs, (jobId, jobUrl) -> {
            opened.add(jobId);
            return true;
        });

        assertEquals(List.of("248010900011"), opened);

        assertTrue(Files.readString(logFile).contains("Already harvested Naukri job: 248010900011"));
    }

    @Test
    void blockCooldownStopsTheRemainingJobsOfTheSearch() throws IOException {

        List<String> opened = new ArrayList<>();

        scrapeService.processHarvestedJobs(
                target(),
                harvest(
                        "248010900011", "https://www.naukri.com/job-11",
                        "248010900012", "https://www.naukri.com/job-12"),
                (jobId, jobUrl) -> {

                    opened.add(jobId);

                    if (opened.size() == 1) {
                        // Simulates activateBlockCooldown() firing while the
                        // first JD page was open.
                        ReflectionTestUtils.setField(scrapeService, "blockedUntil",
                                System.currentTimeMillis() + 60_000L);
                    }

                    return true;
                });

        assertEquals(List.of("248010900011"), opened);

        assertTrue(Files.readString(logFile).contains(
                "Stopping remaining Naukri jobs because a block was detected."));
    }


    // ============================================================
    // JDK-PROXY FAKES (no browser, no network)
    // ============================================================

    private static Page fakePage(Map<String, String> innerTextBySelector, Map<String, String> attributeBySelector) {

        return (Page) Proxy.newProxyInstance(Page.class.getClassLoader(), new Class<?>[]{Page.class},
                (proxy, method, args) -> {

                    switch (method.getName()) {

                        case "locator":
                            return fakeLocator((String) args[0], innerTextBySelector, attributeBySelector);

                        case "url":
                            return "https://www.naukri.com/job-listings-backend-engineer-acme-bengaluru-248010900001";

                        case "isClosed":
                            return false;

                        default:
                            // navigate/waitForLoadState/waitForTimeout and
                            // anything else the scrape path calls without
                            // using the result.
                            return null;
                    }
                });
    }

    private static Locator fakeLocator(
            String selector,
            Map<String, String> innerTextBySelector,
            Map<String, String> attributeBySelector) {

        boolean present = innerTextBySelector.containsKey(selector)
                || attributeBySelector.keySet().stream().anyMatch(key -> key.startsWith(selector + "|"));

        return (Locator) Proxy.newProxyInstance(Locator.class.getClassLoader(), new Class<?>[]{Locator.class},
                (proxy, method, args) -> {

                    switch (method.getName()) {

                        case "count":
                            return present ? 1 : 0;

                        case "first":
                        case "nth":
                            return proxy;

                        case "isVisible":
                            return true;

                        case "innerText":
                            return innerTextBySelector.getOrDefault(selector, "");

                        case "getAttribute":
                            return attributeBySelector.get(selector + "|" + args[0]);

                        case "waitFor":
                            if (!present) {
                                throw new TimeoutError("Timeout 20000ms exceeded.");
                            }
                            return null;

                        case "hashCode":
                            return System.identityHashCode(proxy);

                        case "equals":
                            return proxy == args[0];

                        case "toString":
                            return "fake(" + selector + ")";

                        default:
                            return null;
                    }
                });
    }
}
