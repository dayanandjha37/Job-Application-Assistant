package com.naukri.updater.service;

import com.naukri.updater.util.AppLogger;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Best-effort commit + push of the scraped *.jsonl exports to the private
 * indeed-jobs data repo, right after each scrape run — source-neutral (Story
 * 20): staging walks the WHOLE clone recursively, so the root-level Indeed
 * per-user files and the naukri/ subdir land in the same commit. The export
 * dir IS a local clone of that repo (SSH remote, so no token or PAT is
 * involved), which is why scrape, commit and push all happen in place.
 * <p>
 * Never fatal by contract: a missing dir, a dir that is not a git clone, a
 * missing git binary, a failed commit/push or a timeout is logged and the
 * scrape run's outcome is unaffected. Idempotent: no changed *.jsonl means
 * no commit, and a push with nothing to send transfers nothing.
 */
@Service
@RequiredArgsConstructor
public class JobExportRepoPushService {

    private final AppLogger appLogger;

    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    @Value("${indeed.jobs.export.dir:}")
    private String exportDir;

    @Value("${indeed.repo.push.enabled:true}")
    private boolean pushEnabled;

    @Value("${indeed.repo.remote:origin}")
    private String remote;

    @Value("${indeed.repo.push.timeout.seconds:120}")
    private long timeoutSeconds;


    // ============================================================
    // ENTRY POINT (called from each scrape service after its run)
    // ============================================================

    public void commitAndPush() {

        if (!pushEnabled) {

            appLogger.log("Job export repo push is disabled.");

            return;
        }

        if (exportDir == null || exportDir.isBlank()) {

            appLogger.log("Job export dir not configured — skipping repo push.");

            return;
        }

        Path dir = Paths.get(exportDir);

        if (!Files.isDirectory(dir)) {

            appLogger.log("Job export dir not found — skipping repo push: " + exportDir);

            return;
        }

        if (!runGit(dir, "rev-parse", "--is-inside-work-tree").success()) {

            appLogger.log("Job export dir is not a git clone — skipping repo push: " + exportDir);

            return;
        }

        try {

            commitChangedExports(dir);

            pushHead(dir);

        } catch (Exception e) {

            appLogger.logError("Job export repo push failed — scrape result is unaffected.", e);
        }
    }


    // ============================================================
    // COMMIT
    // ============================================================

    private void commitChangedExports(Path dir) throws IOException {

        List<String> jsonlFiles = jsonlFileNames(dir);

        if (jsonlFiles.isEmpty()) {

            appLogger.log("No *.jsonl job exports to commit.");

            return;
        }

        // -A also stages deletions/renames; the explicit file list keeps
        // everything else in the clone (logs, .DS_Store, ...) untracked.
        List<String> addArgs = new ArrayList<>(List.of("add", "-A", "--"));

        addArgs.addAll(jsonlFiles);

        GitResult add = runGit(dir, addArgs);

        if (!add.success()) {

            appLogger.log("Unable to stage job exports — nothing committed this run. " + preview(add.output()));

            return;
        }

        if (runGit(dir, "diff", "--cached", "--quiet").success()) {

            appLogger.log("No job export changes to commit.");

            return;
        }

        GitResult staged = runGit(dir, "diff", "--cached", "--name-only");

        int fileCount = staged.success() ? (int) staged.output().lines().filter(line -> !line.isBlank()).count() : 0;

        GitResult commit = runGit(dir, "commit", "-m",
                "scrape export " + LocalDateTime.now().format(TIMESTAMP)
                        + " (" + fileCount + " file(s) changed)");

        if (!commit.success()) {

            appLogger.log("Job export commit failed — changes stay staged for the next run. " + preview(commit.output()));

            return;
        }

        appLogger.log("Committed job export changes: " + firstLine(commit.output()));
    }


    // ============================================================
    // PUSH
    // ============================================================

    /*
     * Pushes the current branch. If the remote moved ahead (another machine
     * or a manual edit), a best-effort rebase runs first; a failed rebase is
     * aborted so the clone is never left half-rebased, and the push attempt
     * still happens — its failure is just logged.
     */
    private void pushHead(Path dir) {

        String branch = currentBranch(dir);

        if (branch != null
                && runGit(dir, "rev-parse", "--verify", "--quiet",
                "refs/remotes/" + remote + "/" + branch).success()) {

            GitResult pull = runGit(dir, "pull", "--rebase", "--autostash", remote, branch);

            if (!pull.success()) {

                runGit(dir, "rebase", "--abort");

                appLogger.log("Job export repo pull --rebase failed — attempting push anyway. " + preview(pull.output()));
            }
        }

        GitResult push = runGit(dir, "push", remote, "HEAD");

        if (push.success()) {

            appLogger.log("Job export repo push completed: " + remote);

        } else {

            appLogger.log("Job export repo push failed — local commits will be retried on the next scrape run. "
                    + preview(push.output()));
        }
    }

    private String currentBranch(Path dir) {

        GitResult branch = runGit(dir, "symbolic-ref", "--short", "HEAD");

        return branch.success() ? firstLine(branch.output()) : null;
    }


    // ============================================================
    // FILE HELPERS
    // ============================================================

    /*
     * Every *.jsonl in the clone, RECURSIVELY (Story 20): root-level Indeed
     * per-user files plus the naukri/ subdir. .git is skipped; only *.jsonl
     * names are returned, so every other file in the clone stays untracked.
     */
    private List<String> jsonlFileNames(Path dir) throws IOException {

        try (Stream<Path> entries = Files.walk(dir)) {

            return entries
                    .filter(Files::isRegularFile)
                    .map(dir::relativize)
                    .filter(JobExportRepoPushService::outsideGitDir)
                    .map(Path::toString)
                    .filter(name -> name.endsWith(".jsonl"))
                    .sorted()
                    .toList();
        }
    }

    private static boolean outsideGitDir(Path relativePath) {

        return relativePath.getNameCount() > 0
                && !".".equals(relativePath.getName(0).toString())
                && !".git".equals(relativePath.getName(0).toString());
    }


    // ============================================================
    // GIT PROCESS RUNNER
    // ============================================================

    /*
     * Runs git in the export dir, draining combined output before waiting
     * (git outputs here are tiny — names, hashes — so a full pipe can never
     * deadlock). Interactive prompts are disabled: stdin is closed and
     * GIT_TERMINAL_PROMPT=0, so git fails fast instead of hanging the scrape
     * thread waiting for a human. A command exceeding the timeout is killed.
     */
    private GitResult runGit(Path dir, List<String> args) {

        List<String> command = prepend("git", args);

        try {

            ProcessBuilder builder = new ProcessBuilder(command)
                    .directory(dir.toFile())
                    .redirectErrorStream(true);

            builder.environment().put("GIT_TERMINAL_PROMPT", "0");

            Process process = builder.start();

            process.getOutputStream().close();

            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();

            if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {

                process.destroyForcibly();

                appLogger.log("Job export repo git command timed out and was killed: " + String.join(" ", args));

                return new GitResult(-1, "timed out after " + timeoutSeconds + "s");
            }

            return new GitResult(process.exitValue(), output);

        } catch (IOException e) {

            return new GitResult(-1, "unable to run git (" + e.getMessage() + ")");

        } catch (InterruptedException e) {

            Thread.currentThread().interrupt();

            return new GitResult(-1, "interrupted");
        }
    }

    private GitResult runGit(Path dir, String... args) {

        return runGit(dir, List.of(args));
    }

    private static List<String> prepend(String head, List<String> tail) {

        List<String> command = new ArrayList<>();

        command.add(head);

        command.addAll(tail);

        return command;
    }


    // ============================================================
    // OUTPUT HELPERS
    // ============================================================

    private static String firstLine(String output) {

        return output.lines().findFirst().orElse("");
    }

    private static String preview(String output) {

        String flat = output.replaceAll("\\s+", " ");

        return flat.substring(0, Math.min(300, flat.length()));
    }


    // ============================================================
    // RESULT
    // ============================================================

    private record GitResult(int exitCode, String output) {

        boolean success() {

            return exitCode == 0;
        }
    }
}
