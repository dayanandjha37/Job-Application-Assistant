package com.naukri.updater.service;

import com.naukri.updater.model.IndeedUserTarget;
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

        List<IndeedUserTarget> targets = userService.discoverTargets(0);

        assertEquals(2, targets.size());

        assertEquals("dayanand", targets.get(0).name());
        assertTrue(targets.get(0).primary());

        assertEquals("piyush", targets.get(1).name());
        assertTrue(!targets.get(1).primary());
    }

    @Test
    void derivesSearchUrlExportFileAndProfileDirFromProfile() throws IOException {

        createUser("dayanand", profile("Software Developer", "Bengaluru", "mid"));
        createUser("piyush", profile("Data Analyst", "Pune", "entry"));

        List<IndeedUserTarget> targets = userService.discoverTargets(0);

        IndeedUserTarget primary = targets.get(0);

        assertEquals("https://in.indeed.com/jobs?q=Software+Developer&l=Bengaluru&fromage=7&explvl=mid_level",
                primary.searchUrl());

        assertEquals(primaryProfileDir, primary.profileDir());

        assertEquals(exportDir.resolve("dayanand.jsonl"), primary.exportFile());


        IndeedUserTarget secondary = targets.get(1);

        assertTrue(secondary.searchUrl().contains("q=Data+Analyst"));
        assertTrue(secondary.searchUrl().contains("explvl=entry_level"));

        // Logged-out users get a sibling cookie jar, never the primary profile.
        assertEquals(
                primaryProfileDir.resolveSibling("Indeed-Automation-piyush"),
                secondary.profileDir());

        assertEquals(exportDir.resolve("piyush.jsonl"), secondary.exportFile());
    }

    @Test
    void skipsUserWithoutReadableProfileJson() throws IOException {

        createUser("dayanand", profile("Software Developer", "Bengaluru", "mid"));

        Files.createDirectories(usersDir.resolve("emptyuser"));

        Path broken = Files.createDirectories(usersDir.resolve("brokenuser"));
        Files.writeString(broken.resolve("profile.json"), "{not json");

        List<IndeedUserTarget> targets = userService.discoverTargets(0);

        assertEquals(1, targets.size());

        assertEquals("dayanand", targets.get(0).name());
    }

    @Test
    void skipsUserWhoseProfileYieldsNoSearchTitle() throws IOException {

        createUser("dayanand", profile("Software Developer", "Bengaluru", "mid"));

        // No target_titles and no current_title -> nothing to search for.
        createUser("titleless", "{ \"name\": \"No Title\" }");

        List<IndeedUserTarget> targets = userService.discoverTargets(0);

        assertEquals(1, targets.size());

        assertEquals("dayanand", targets.get(0).name());
    }

    @Test
    void missingUsersDirFallsBackToEmptyForLegacyBehavior() throws IOException {

        ReflectionTestUtils.setField(userService, "usersDir",
                tempDir.resolve("does-not-exist").toString());

        assertTrue(userService.discoverTargets(0).isEmpty());
    }

    @Test
    void blankUsersDirOrExportDirDisablesDiscovery() {

        ReflectionTestUtils.setField(userService, "usersDir", "");

        assertTrue(userService.discoverTargets(0).isEmpty());

        ReflectionTestUtils.setField(userService, "usersDir", usersDir.toString());
        ReflectionTestUtils.setField(userService, "exportDir", "");

        assertTrue(userService.discoverTargets(0).isEmpty());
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
