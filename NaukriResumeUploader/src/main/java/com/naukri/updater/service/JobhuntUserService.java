package com.naukri.updater.service;

import com.naukri.updater.model.IndeedUserTarget;
import com.naukri.updater.util.AppLogger;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Discovers who gets scraped from the PWP_jobhunt users/ directory and derives
 * each user's Indeed search URL from their profile.json. Mirrors the Python
 * side's user semantics (_user_dirs() in jobhunt/cli.py): sample is scaffold,
 * a .paused marker opts a user out, only dirs with a readable profile.json
 * participate. The primary user (machine owner, warm logged-in profile) runs
 * first; everyone else is scraped logged out.
 */
@Service
@RequiredArgsConstructor
public class JobhuntUserService {

    private final AppLogger appLogger;

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Value("${indeed.users.dir:}")
    private String usersDir;

    @Value("${indeed.primary.user:}")
    private String primaryUser;

    @Value("${indeed.search.url.base:https://in.indeed.com/jobs}")
    private String searchUrlBase;

    @Value("${indeed.search.fromage.days:7}")
    private int fromageDays;

    @Value("${indeed.jobs.export.dir:}")
    private String exportDir;

    @Value("${indeed.brave.user.data.dir}")
    private String primaryProfileDir;


    // ============================================================
    // TARGET DISCOVERY
    // ============================================================

    /**
     * Users to scrape this run, primary first. Empty when the users dir is
     * not configured, missing, or yields no valid users — the caller then
     * falls back to the legacy single target so the app still runs without
     * the Python repo present.
     */
    public List<IndeedUserTarget> discoverTargets() {

        return discoverTargets(LocalDate.now().getDayOfYear());
    }

    /*
     * rotationSeed picks which target_title is searched today (day-of-year by
     * default); package-private overload keeps the rotation testable.
     */
    List<IndeedUserTarget> discoverTargets(int rotationSeed) {

        if (usersDir == null || usersDir.isBlank() || exportDir == null || exportDir.isBlank()) {
            return List.of();
        }

        Path dir = Paths.get(usersDir);

        if (!Files.isDirectory(dir)) {

            appLogger.log("Indeed users dir not found: " + usersDir);

            return List.of();
        }

        List<IndeedUserTarget> targets = new ArrayList<>();

        try (var userDirs = Files.list(dir)) {

            for (Path userDir : userDirs.filter(Files::isDirectory).sorted().toList()) {

                IndeedUserTarget target = buildTarget(userDir, rotationSeed);

                if (target != null) {
                    targets.add(target);
                }
            }

        } catch (IOException | UncheckedIOException e) {

            appLogger.logError("Unable to scan Indeed users dir: " + usersDir, e);

            return List.of();
        }

        if (targets.isEmpty()) {

            appLogger.log("No Indeed scrape targets discovered in " + usersDir);

            return List.of();
        }

        // Primary first so the warm, logged-in profile runs before any
        // logged-out cookie jar.
        targets.sort((a, b) -> Boolean.compare(b.primary(), a.primary()));

        appLogger.log("Indeed scrape targets: "
                + targets.stream().map(IndeedUserTarget::name).toList());

        return targets;
    }


    // ============================================================
    // PER-USER TARGET
    // ============================================================

    private IndeedUserTarget buildTarget(Path userDir, int rotationSeed) {

        String name = userDir.getFileName().toString();

        if ("sample".equals(name) || Files.exists(userDir.resolve(".paused"))) {
            return null; // scaffold / opted out — same semantics as the Python sweep
        }

        Path profileFile = userDir.resolve("profile.json");

        if (!Files.isReadable(profileFile)) {

            appLogger.log("No readable profile.json — skipping Indeed user: " + name);

            return null;
        }

        try {

            JsonNode profile = JSON.readTree(Files.readString(profileFile));

            String searchUrl = IndeedSearchUrlBuilder.build(
                    searchUrlBase,
                    readStringList(profile.get("target_titles")),
                    readText(profile.get("current_title")),
                    firstLocation(profile.get("locations")),
                    fromageDays,
                    readText(profile.get("seniority")),
                    rotationSeed);

            if (searchUrl == null) {

                appLogger.log("No search title derivable from profile.json — skipping Indeed user: " + name);

                return null;
            }

            boolean primary = name.equals(primaryUser);

            return new IndeedUserTarget(name, searchUrl, profileDirFor(name, primary), exportFileFor(name), primary);

        } catch (Exception e) {

            appLogger.logError("Unreadable profile.json — skipping Indeed user: " + name, e);

            return null;
        }
    }

    /*
     * The primary keeps the configured warm profile; everyone else gets a
     * sibling cookie jar so searches never contaminate each other.
     */
    private Path profileDirFor(String name, boolean primary) {

        if (primary) {
            return Paths.get(primaryProfileDir);
        }

        return Paths.get(primaryProfileDir).resolveSibling("Indeed-Automation-" + name);
    }

    private Path exportFileFor(String name) {

        return Paths.get(exportDir).resolve(name + ".jsonl");
    }


    // ============================================================
    // PROFILE.JSON HELPERS
    // ============================================================

    private static List<String> readStringList(JsonNode node) {

        if (node == null || !node.isArray()) {
            return List.of();
        }

        List<String> values = new ArrayList<>();

        for (JsonNode item : node) {

            if (item != null && item.isTextual()) {

                String text = item.asText();

                if (text != null && !text.isBlank()) {
                    values.add(text.trim());
                }
            }
        }

        return values;
    }

    private static String firstLocation(JsonNode node) {

        if (node == null || !node.isArray()) {
            return null;
        }

        for (JsonNode item : node) {

            if (item != null && item.isTextual()) {

                String text = item.asText();

                if (text != null && !text.isBlank()) {
                    return text.trim();
                }
            }
        }

        return null;
    }

    private static String readText(JsonNode node) {

        return node != null && node.isTextual() ? node.asText() : null;
    }
}
