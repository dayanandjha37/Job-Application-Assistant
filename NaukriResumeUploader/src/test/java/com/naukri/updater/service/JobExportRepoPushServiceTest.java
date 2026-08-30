package com.naukri.updater.service;

import com.naukri.updater.util.AppLogger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/*
 * The push step runs against a real local git clone whose origin is a bare
 * repository in the temp dir — that exercises the exact commit + push path
 * the live clone uses, without any network. The never-fatal contract is
 * pinned by a broken remote: the commit stays local, the push failure is
 * logged, and commitAndPush() returns normally.
 * <p>
 * Story 20: staging is recursive, so root-level Indeed *.jsonl and the
 * naukri/ subdir are covered — proven by a mixed root + subdir commit/push,
 * and by source-isolated runs committing only their own changed files.
 */
class JobExportRepoPushServiceTest {

    @TempDir
    Path tempDir;

    private AppLogger appLogger;

    private Path logFile;

    private Path repoDir;

    private Path bareRemote;

    private JobExportRepoPushService pushService;

    @BeforeEach
    void setUp() throws IOException {

        appLogger = new AppLogger();

        logFile = tempDir.resolve("test-app.log");

        ReflectionTestUtils.setField(appLogger, "logFilePath", logFile.toString());

        repoDir = tempDir.resolve("indeed-jobs");

        bareRemote = tempDir.resolve("indeed-jobs-remote.git");

        Files.createDirectories(repoDir);

        pushService = new JobExportRepoPushService(appLogger);

        ReflectionTestUtils.setField(pushService, "exportDir", repoDir.toString());
        ReflectionTestUtils.setField(pushService, "pushEnabled", true);
        ReflectionTestUtils.setField(pushService, "remote", "origin");
        ReflectionTestUtils.setField(pushService, "timeoutSeconds", 60L);
    }


    // ============================================================
    // HELPERS
    // ============================================================

    private void initBareRemote() throws Exception {

        Files.createDirectories(bareRemote);

        runIn(bareRemote, "git", "init", "--bare", "-b", "main");
    }

    private void initCloneWithRemote() throws Exception {

        runIn(repoDir, "git", "init", "-b", "main");

        runIn(repoDir, "git", "config", "user.name", "Job Export Push Test");

        runIn(repoDir, "git", "config", "user.email", "job-export-push-test@example.com");

        runIn(repoDir, "git", "remote", "add", "origin", bareRemote.toString());
    }

    // relativeName may be a root-level file or a subdir path like
    // "naukri/<user>.jsonl" — the parent dir is created on demand.
    private void writeExport(String relativeName, String jobId) throws IOException {

        Path file = repoDir.resolve(relativeName);

        Files.createDirectories(file.getParent());

        Files.writeString(file,
                "{\"jobId\": \"" + jobId + "\", \"title\": \"Backend Engineer\"}\n",
                StandardCharsets.UTF_8);
    }

    private String runIn(Path dir, String... command) throws Exception {

        List<String> full = new ArrayList<>(List.of(command));

        Process process = new ProcessBuilder(full)
                .directory(dir.toFile())
                .redirectErrorStream(true)
                .start();

        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();

        assertEquals(0, process.waitFor(), "command failed: " + String.join(" ", full) + "\n" + output);

        return output;
    }

    private String localHead() throws Exception {

        return runIn(repoDir, "git", "rev-parse", "HEAD");
    }

    private String remoteHead() throws Exception {

        return runIn(bareRemote, "git", "rev-parse", "HEAD");
    }

    private long localCommitCount() throws Exception {

        return Long.parseLong(runIn(repoDir, "git", "rev-list", "--count", "HEAD"));
    }

    private String lastCommitChangedFiles() throws Exception {

        return runIn(repoDir, "git", "diff-tree", "--no-commit-id", "--name-only", "-r", "HEAD");
    }

    private String logFileContents() throws IOException {

        return Files.readString(logFile);
    }


    // ============================================================
    // COMMIT + PUSH
    // ============================================================

    @Test
    void changedJsonlFilesAreCommittedAndPushed() throws Exception {

        initBareRemote();

        initCloneWithRemote();

        writeExport("dayanand.jsonl", "indeed:jk1");
        writeExport("piyush.jsonl", "indeed:jk2");

        pushService.commitAndPush();

        assertEquals(1, localCommitCount());

        assertEquals(localHead(), remoteHead(), "the bare remote must hold the pushed commit");

        assertEquals("dayanand.jsonl\npiyush.jsonl",
                runIn(bareRemote, "git", "ls-tree", "--name-only", "HEAD"));

        String log = logFileContents();

        assertTrue(log.contains("Committed job export changes"));

        assertTrue(log.contains("Job export repo push completed: origin"));
    }

    @Test
    void runWithoutChangesCommitsAndPushesNothing() throws Exception {

        initBareRemote();

        initCloneWithRemote();

        writeExport("dayanand.jsonl", "indeed:jk1");

        pushService.commitAndPush();

        String headAfterFirstRun = localHead();

        pushService.commitAndPush();

        assertEquals(1, localCommitCount(), "a no-op run must not create a second commit");

        assertEquals(headAfterFirstRun, localHead());

        assertEquals(headAfterFirstRun, remoteHead(), "a no-op run must not move the remote");

        String log = logFileContents();

        assertTrue(log.contains("No job export changes to commit."));

        assertFalse(log.contains("Job export repo push failed"));
    }

    @Test
    void subdirJsonlFilesAreCommittedAndPushedWithRootFiles() throws Exception {

        initBareRemote();

        initCloneWithRemote();

        writeExport("dayanand.jsonl", "indeed:jk1");
        writeExport("naukri/dayanand.jsonl", "naukri:n1");
        writeExport("naukri/piyush.jsonl", "naukri:n2");

        pushService.commitAndPush();

        assertEquals(1, localCommitCount(), "root + subdir files must land in ONE commit");

        assertEquals(localHead(), remoteHead(), "the bare remote must hold the pushed commit");

        assertEquals("dayanand.jsonl\nnaukri/dayanand.jsonl\nnaukri/piyush.jsonl",
                runIn(bareRemote, "git", "ls-tree", "-r", "--name-only", "HEAD"),
                "the recursive walk must stage root AND naukri/ files");

        String log = logFileContents();

        assertTrue(log.contains("Committed job export changes"));

        assertTrue(log.contains("Job export repo push completed: origin"));
    }

    @Test
    void indeedOnlyChangesCommitNoNaukriFileAndViceVersa() throws Exception {

        initBareRemote();

        initCloneWithRemote();

        writeExport("dayanand.jsonl", "indeed:jk1");
        writeExport("naukri/dayanand.jsonl", "naukri:n1");

        pushService.commitAndPush();

        // Indeed-only change: the new commit must touch no naukri/ file.
        writeExport("dayanand.jsonl", "indeed:jk2");

        pushService.commitAndPush();

        assertEquals(2, localCommitCount());

        assertEquals("dayanand.jsonl", lastCommitChangedFiles(),
                "an Indeed-only change must not stage naukri/ files");

        // Naukri-only change: the new commit must touch no root-level file.
        writeExport("naukri/dayanand.jsonl", "naukri:n2");

        pushService.commitAndPush();

        assertEquals(3, localCommitCount());

        assertEquals("naukri/dayanand.jsonl", lastCommitChangedFiles(),
                "a Naukri-only change must not stage root-level files");

        assertEquals(localHead(), remoteHead());
    }

    @Test
    void exportDirWithoutGitCloneIsSkippedQuietly() throws Exception {

        writeExport("dayanand.jsonl", "indeed:jk1");

        pushService.commitAndPush();

        assertFalse(Files.exists(repoDir.resolve(".git")), "no repository must be created implicitly");

        assertTrue(logFileContents().contains("is not a git clone — skipping repo push"));
    }

    @Test
    void pushFailureIsLoggedAndNeverFatal() throws Exception {

        // Clone whose origin points nowhere: the commit must still happen
        // locally, the push must fail into the log, and the call must return.
        Files.createDirectories(bareRemote);

        initCloneWithRemote();

        writeExport("dayanand.jsonl", "indeed:jk1");

        pushService.commitAndPush();

        assertEquals(1, localCommitCount(), "the local commit must survive the failed push");

        String log = logFileContents();

        assertTrue(log.contains("Job export repo push failed"), "push failure must be logged");

        assertTrue(log.contains("Committed job export changes"));
    }

    @Test
    void disabledPushTouchesNoRepository() throws Exception {

        initCloneWithRemote();

        writeExport("dayanand.jsonl", "indeed:jk1");

        ReflectionTestUtils.setField(pushService, "pushEnabled", false);

        pushService.commitAndPush();

        assertEquals("0", runIn(repoDir, "git", "rev-list", "--all", "--count"),
                "no commit may exist while disabled");

        assertTrue(logFileContents().contains("Job export repo push is disabled."));
    }

    @Test
    void pushedCommitsAreRecoveredOnTheNextRunAfterAFailure() throws Exception {

        initBareRemote();

        initCloneWithRemote();

        // First run pushes against a broken (empty, non-bare) remote.
        Files.createDirectories(tempDir.resolve("not-a-bare-remote"));

        runIn(repoDir, "git", "remote", "set-url", "origin", tempDir.resolve("not-a-bare-remote").toString());

        writeExport("dayanand.jsonl", "indeed:jk1");

        pushService.commitAndPush();

        assertTrue(logFileContents().contains("Job export repo push failed"));

        // Remote gets fixed between runs; nothing new to commit, but the
        // stranded local commit must still reach it.
        runIn(repoDir, "git", "remote", "set-url", "origin", bareRemote.toString());

        pushService.commitAndPush();

        assertEquals(localHead(), remoteHead(), "an unchanged run must still deliver an unpushed commit");
    }
}
