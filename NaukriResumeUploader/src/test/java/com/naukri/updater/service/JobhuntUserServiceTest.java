package com.naukri.updater.service;

import com.naukri.updater.model.IndeedUserTarget;
import com.naukri.updater.model.NaukriUserTarget;
import com.naukri.updater.util.AppLogger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JobhuntUserServiceTest {

    @TempDir
    Path tempDir;

    private Path usersDir;

    private Path exportDir;

    private Path primaryProfileDir;

    private JobhuntUserService userService;

    @BeforeEach
    void setUp() throws IOException {

        AppLogger appLogger = new AppLogger();

        ReflectionTestUtils.setField(appLogger, "logFilePath",
                tempDir.resolve("test-app.log").toString());

        usersDir = Files.createDirectories(tempDir.resolve("users"));

        exportDir = tempDir.resolve("indeed-jobs");

        primaryProfileDir = tempDir.resolve("Indeed-Automation");

        userService = new JobhuntUserService(appLogger);

        ReflectionTestUtils.setField(userService, "usersDir", usersDir.toString());
        ReflectionTestUtils.setField(userService, "primaryUser", "dayanand");
        ReflectionTestUtils.setField(userService, "searchUrlBase", "https://in.indeed.com/jobs");
        ReflectionTestUtils.setField(userService, "fromageDays", 7);
        ReflectionTestUtils.setField(userService, "exportDir", exportDir.toString());
        ReflectionTestUtils.setField(userService, "primaryProfileDir", primaryProfileDir.toString());
    }

    private void createUser(String name, String profileJson) throws IOException {

        Path userDir = usersDir.resolve(name);

        Files.createDirectories(userDir);

        Files.writeString(userDir.resolve("profile.json"), profileJson);
    }

    @Test
    void discoversUsersPrimaryFirstSkippingSampleAndPaused() throws IOException {

        createUser("dayanand", profile("Software Developer", "Bengaluru", "mid"));
        createUser("piyush", profile("Data Analyst", "Pune", "entry"));
        createUser("sample", profile("Sample Role", "Nowhere", "mid"));

        Path paused = Files.createDirectories(usersDir.resolve("pauseduser"));
        Files.writeString(paused.resolve("profile.json"), profile("Old Role", "Remote", "senior"));
        Files.createFile(paused.resolve(".paused"));

        List<IndeedUserTarget> targets = userService.discoverTargets();

        assertEquals(2, targets.size());

        assertEquals("dayanand", targets.get(0).name());
        assertTrue(targets.get(0).primary());

        assertEquals("piyush", targets.get(1).name());
        assertTrue(!targets.get(1).primary());
    }

    @Test
    void derivesSearchUrlsExportFileAndProfileDirFromProfile() throws IOException {

        createUser("dayanand", profile("Software Developer", "Bengaluru", "mid"));
        createUser("piyush", profile("Data Analyst", "Pune", "entry"));

        List<IndeedUserTarget> targets = userService.discoverTargets();

        IndeedUserTarget primary = targets.get(0);

        assertEquals(List.of("https://in.indeed.com/jobs?q=Software+Developer&l=Bengaluru&fromage=7&explvl=mid_level"),
                primary.searchUrls());

        assertEquals(primaryProfileDir, primary.profileDir());

        assertEquals(exportDir.resolve("dayanand.jsonl"), primary.exportFile());


        IndeedUserTarget secondary = targets.get(1);

        assertTrue(secondary.searchUrls().get(0).contains("q=Data+Analyst"));
        assertTrue(secondary.searchUrls().get(0).contains("explvl=entry_level"));

        // Logged-out users get a sibling cookie jar, never the primary profile.
        assertEquals(
                primaryProfileDir.resolveSibling("Indeed-Automation-piyush"),
                secondary.profileDir());

        assertEquals(exportDir.resolve("piyush.jsonl"), secondary.exportFile());
    }

    @Test
    void derivesOneSearchPerTargetTitleSoEveryRunSweepsThemAll() throws IOException {

        createUser("dayanand", """
                {
                  "current_title": "Software Developer",
                  "target_titles": ["AI Application Engineer", "Backend Engineer", "Data Engineer"],
                  "locations": ["Bengaluru"],
                  "seniority": "mid"
                }
                """);

        List<IndeedUserTarget> targets = userService.discoverTargets();

        assertEquals(1, targets.size());

        List<String> searchUrls = targets.get(0).searchUrls();

        assertEquals(3, searchUrls.size());

        assertTrue(searchUrls.get(0).contains("q=AI+Application+Engineer"));
        assertTrue(searchUrls.get(1).contains("q=Backend+Engineer"));
        assertTrue(searchUrls.get(2).contains("q=Data+Engineer"));

        // Every search keeps the same location/freshness/level filters.
        for (String url : searchUrls) {
            assertTrue(url.contains("l=Bengaluru"));
            assertTrue(url.contains("fromage=7"));
            assertTrue(url.contains("explvl=mid_level"));
        }
    }

    @Test
    void skipsUserWithoutReadableProfileJson() throws IOException {

        createUser("dayanand", profile("Software Developer", "Bengaluru", "mid"));

        Files.createDirectories(usersDir.resolve("emptyuser"));

        Path broken = Files.createDirectories(usersDir.resolve("brokenuser"));
        Files.writeString(broken.resolve("profile.json"), "{not json");

        List<IndeedUserTarget> targets = userService.discoverTargets();

        assertEquals(1, targets.size());

        assertEquals("dayanand", targets.get(0).name());
    }

    @Test
    void skipsUserWhoseProfileYieldsNoSearchTitle() throws IOException {

        createUser("dayanand", profile("Software Developer", "Bengaluru", "mid"));

        // No target_titles and no current_title -> nothing to search for.
        createUser("titleless", "{ \"name\": \"No Title\" }");

        List<IndeedUserTarget> targets = userService.discoverTargets();

        assertEquals(1, targets.size());

        assertEquals("dayanand", targets.get(0).name());
    }

    @Test
    void missingUsersDirFallsBackToEmptyForLegacyBehavior() throws IOException {

        ReflectionTestUtils.setField(userService, "usersDir",
                tempDir.resolve("does-not-exist").toString());

        assertTrue(userService.discoverTargets().isEmpty());
    }

    @Test
    void blankUsersDirOrExportDirDisablesDiscovery() {

        ReflectionTestUtils.setField(userService, "usersDir", "");

        assertTrue(userService.discoverTargets().isEmpty());

        ReflectionTestUtils.setField(userService, "usersDir", usersDir.toString());
        ReflectionTestUtils.setField(userService, "exportDir", "");

        assertTrue(userService.discoverTargets().isEmpty());
    }


    // ============================================================
    // NAUKRI DISCOVERY (Story 18 — same users/ scan, other recipe)
    // ============================================================

    private Path naukriProfileDir;

    private void enableNaukriDiscovery() {

        naukriProfileDir = tempDir.resolve("Naukri-Scrape-Automation");

        ReflectionTestUtils.setField(userService, "naukriSearchUrlBase", "https://www.naukri.com");

        ReflectionTestUtils.setField(userService, "naukriJobAgeDays", 7);

        ReflectionTestUtils.setField(userService, "naukriScrapeProfileDir", naukriProfileDir.toString());
    }

    @Test
    void discoversNaukriTargetsFromTheSameUsersScanPrimaryFirst() throws IOException {

        enableNaukriDiscovery();

        createUser("dayanand", profile("Software Developer", "Bengaluru", "mid"));
        createUser("piyush", profile("Data Analyst", "Pune", "senior"));
        createUser("sample", profile("Sample Role", "Nowhere", "mid"));

        Path paused = Files.createDirectories(usersDir.resolve("pauseduser"));
        Files.writeString(paused.resolve("profile.json"), profile("Old Role", "Remote", "senior"));
        Files.createFile(paused.resolve(".paused"));

        List<NaukriUserTarget> targets = userService.discoverNaukriTargets();

        assertEquals(2, targets.size());

        NaukriUserTarget primary = targets.get(0);

        assertEquals("dayanand", primary.name());

        assertTrue(primary.primary());

        // Naukri recipe (NaukriSearchUrlBuilder), not the Indeed one.
        assertEquals(List.of("https://www.naukri.com/software-developer-jobs-in-bengaluru?experience=2&jobAge=7"),
                primary.searchUrls());

        // The primary keeps the configured dedicated scrape profile.
        assertEquals(naukriProfileDir, primary.profileDir());

        // Story 19: per-user export file inside the shared private data
        // repo, under the naukri/ subdir (same dir for every user).
        assertEquals(exportDir.resolve("naukri").resolve("dayanand.jsonl"), primary.exportFile());

        NaukriUserTarget secondary = targets.get(1);

        assertEquals("piyush", secondary.name());

        assertTrue(secondary.searchUrls().get(0).contains("/data-analyst-jobs-in-pune?"));

        assertTrue(secondary.searchUrls().get(0).contains("experience=5"));

        // Logged-out users get a sibling cookie jar, never the base profile.
        assertEquals(
                naukriProfileDir.resolveSibling("Naukri-Scrape-Automation-piyush"),
                secondary.profileDir());

        assertEquals(exportDir.resolve("naukri").resolve("piyush.jsonl"), secondary.exportFile());
    }

    @Test
    void skipsNaukriUserWhoseProfileYieldsNoSearchTitle() throws IOException {

        enableNaukriDiscovery();

        createUser("dayanand", profile("Software Developer", "Bengaluru", "mid"));

        // No target_titles and no current_title -> nothing to search for.
        createUser("titleless", "{ \"name\": \"No Title\" }");

        List<NaukriUserTarget> targets = userService.discoverNaukriTargets();

        assertEquals(1, targets.size());

        assertEquals("dayanand", targets.get(0).name());
    }

    @Test
    void blankNaukriProfileDirDisablesNaukriDiscoveryButNotIndeed() throws IOException {

        createUser("dayanand", profile("Software Developer", "Bengaluru", "mid"));

        ReflectionTestUtils.setField(userService, "naukriScrapeProfileDir", "");

        assertTrue(userService.discoverNaukriTargets().isEmpty());

        // Indeed discovery does not depend on the Naukri scrape profile.
        assertEquals(1, userService.discoverTargets().size());
    }

    @Test
    void blankExportDirDisablesNaukriDiscoveryToo() throws IOException {

        enableNaukriDiscovery();

        createUser("dayanand", profile("Software Developer", "Bengaluru", "mid"));

        // Naukri export files derive from the shared export dir (Story 19),
        // so a blank dir means there is nowhere to export — nothing to scrape.
        ReflectionTestUtils.setField(userService, "exportDir", "");

        assertTrue(userService.discoverNaukriTargets().isEmpty());

        // Restored, the same profile.json yields a target again.
        ReflectionTestUtils.setField(userService, "exportDir", exportDir.toString());

        assertEquals(1, userService.discoverNaukriTargets().size());
    }


    private static String profile(String title, String location, String seniority) {

        return """
                {
                  "current_title": "%s",
                  "target_titles": ["%s"],
                  "locations": ["%s"],
                  "seniority": "%s"
                }
                """.formatted(title, title, location, seniority);
    }
}
