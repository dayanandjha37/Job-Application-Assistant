package com.naukri.updater.service;

import com.naukri.updater.model.IndeedUserTarget;
import com.naukri.updater.model.NaukriUserTarget;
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
import java.util.ArrayList;
import java.util.List;

/**
 * Discovers who gets scraped from the PWP_jobhunt users/ directory and derives
 * each user's search URLs from their profile.json — one per target_titles
 * entry (Story 14: all titles every run). Mirrors the Python side's user
 * semantics (_user_dirs() in jobhunt/cli.py): sample is scaffold, a .paused
 * marker opts a user out, only dirs with a readable profile.json participate.
 * The primary user (machine owner) runs first. Two sources share this scan:
 * Indeed (warm primary profile, everyone else logged out) and Naukri (all
 * profiles dedicated and logged out, Story 18).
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

    // Naukri scrape discovery (Story 18): same users/ scan and profile.json
    // fields, different URL recipe (NaukriSearchUrlBuilder) and its own
    // dedicated logged-out profile dirs.
    @Value("${naukri.search.url.base:https://www.naukri.com}")
    private String naukriSearchUrlBase;

    @Value("${naukri.search.jobage.days:7}")
    private int naukriJobAgeDays;

    @Value("${naukri.scrape.brave.user.data.dir:}")
    private String naukriScrapeProfileDir;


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

        if (usersDir == null || usersDir.isBlank() || exportDir == null || exportDir.isBlank()) {
            return List.of();
        }

        List<Path> userDirs = listUserDirs("Indeed");

        if (userDirs == null) {
            return List.of();
        }

        List<IndeedUserTarget> targets = new ArrayList<>();

        for (Path userDir : userDirs) {

            IndeedUserTarget target = buildTarget(userDir);

            if (target != null) {
                targets.add(target);
            }
        }

        if (targets.isEmpty()) {

            appLogger.log("No Indeed scrape targets discovered in " + usersDir);

            return List.of();
        }

        // Primary first so the warm, logged-in profile runs before any
        // logged-out cookie jar.
        targets.sort((a, b) -> Boolean.compare(b.primary(), a.primary()));

        appLogger.log("Indeed scrape targets (searches): "
                + targets.stream().map(t -> t.name() + "=" + t.searchUrls().size()).toList());

        return targets;
    }

    /**
     * Naukri counterpart of {@link #discoverTargets()} (Story 18): the same
     * users/ scan and profile.json fields, but the Naukri URL recipe
     * (NaukriSearchUrlBuilder) and dedicated logged-out scrape profiles.
     * Empty when the users dir is not configured/missing, yields no valid
     * users, the Naukri scrape profile dir is not configured, or the export
     * dir is blank (Naukri exports derive from it, Story 19) — the caller
     * then has nothing to scrape (no legacy fallback exists for Naukri).
     */
    public List<NaukriUserTarget> discoverNaukriTargets() {

        if (usersDir == null || usersDir.isBlank()
                || naukriScrapeProfileDir == null || naukriScrapeProfileDir.isBlank()
                || exportDir == null || exportDir.isBlank()) {
            return List.of();
        }

        List<Path> userDirs = listUserDirs("Naukri");

        if (userDirs == null) {
            return List.of();
        }

        List<NaukriUserTarget> targets = new ArrayList<>();

        for (Path userDir : userDirs) {

            NaukriUserTarget target = buildNaukriTarget(userDir);

            if (target != null) {
                targets.add(target);
            }
        }

        if (targets.isEmpty()) {

            appLogger.log("No Naukri scrape targets discovered in " + usersDir);

            return List.of();
        }

        // Same order as Indeed: primary first.
        targets.sort((a, b) -> Boolean.compare(b.primary(), a.primary()));

        appLogger.log("Naukri scrape targets (searches): "
                + targets.stream().map(t -> t.name() + "=" + t.searchUrls().size()).toList());

        return targets;
    }


    // ============================================================
    // PER-USER TARGET
    // ============================================================

    private IndeedUserTarget buildTarget(Path userDir) {

        String name = userDir.getFileName().toString();

        JsonNode profile = readProfileJson(userDir, "Indeed");

        if (profile == null) {
            return null;
        }

        try {

            List<String> searchUrls = IndeedSearchUrlBuilder.buildAll(
                    searchUrlBase,
                    readStringList(profile.get("target_titles")),
                    readText(profile.get("current_title")),
                    firstLocation(profile.get("locations")),
                    fromageDays,
                    readText(profile.get("seniority")));

            if (searchUrls.isEmpty()) {

                appLogger.log("No search title derivable from profile.json — skipping Indeed user: " + name);

                return null;
            }

            boolean primary = name.equals(primaryUser);

            return new IndeedUserTarget(name, searchUrls, profileDirFor(name, primary), exportFileFor(name), primary);

        } catch (Exception e) {

            appLogger.logError("Unreadable profile.json — skipping Indeed user: " + name, e);

            return null;
        }
    }


    // ============================================================
    // PER-USER TARGET (NAUKRI)
    // ============================================================

    private NaukriUserTarget buildNaukriTarget(Path userDir) {

        String name = userDir.getFileName().toString();

        JsonNode profile = readProfileJson(userDir, "Naukri");

        if (profile == null) {
            return null;
        }

        try {

            List<String> searchUrls = NaukriSearchUrlBuilder.buildAll(
                    naukriSearchUrlBase,
                    readStringList(profile.get("target_titles")),
                    readText(profile.get("current_title")),
                    firstLocation(profile.get("locations")),
                    naukriJobAgeDays,
                    readText(profile.get("seniority")));

            if (searchUrls.isEmpty()) {

                appLogger.log("No search title derivable from profile.json — skipping Naukri user: " + name);

                return null;
            }

            boolean primary = name.equals(primaryUser);

            return new NaukriUserTarget(name, searchUrls, naukriProfileDirFor(name, primary), naukriExportFileFor(name), primary);

        } catch (Exception e) {

            appLogger.logError("Unreadable profile.json — skipping Naukri user: " + name, e);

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

    /*
     * Naukri scrape profiles are dedicated logged-out cookie jars: the
     * primary keeps the configured Naukri-Scrape-Automation dir, everyone
     * else gets a sibling dir — never the Brave Default profile, an Indeed
     * profile, or the upload service's profile (NaukriService holds the
     * Default dir open for the app's whole lifetime).
     */
    private Path naukriProfileDirFor(String name, boolean primary) {

        Path base = Paths.get(naukriScrapeProfileDir);

        if (primary) {
            return base;
        }

        return base.resolveSibling(base.getFileName() + "-" + name);
    }

    /*
     * Naukri exports live in the SAME private data repo as Indeed's, under a
     * naukri/ subdir (Story 16 decision): <exportDir>/naukri/<user>.jsonl.
     * The dir is created on demand by the export service.
     */
    private Path naukriExportFileFor(String name) {

        return Paths.get(exportDir).resolve("naukri").resolve(name + ".jsonl");
    }


    // ============================================================
    // SHARED USERS/ SCAN + PROFILE.JSON READER
    // ============================================================

    /*
     * The users/ scan shared by every scrape source: one directory per
     * user, sorted by name for stable order. Null means the dir is missing
     * or the scan failed (already logged) — the caller returns no targets
     * without further logging; an empty list means the dir exists but holds
     * no users.
     */
    private List<Path> listUserDirs(String sourceLabel) {

        Path dir = Paths.get(usersDir);

        if (!Files.isDirectory(dir)) {

            appLogger.log(sourceLabel + " users dir not found: " + usersDir);

            return null;
        }

        try (var userDirs = Files.list(dir)) {

            return userDirs.filter(Files::isDirectory).sorted().toList();

        } catch (IOException | UncheckedIOException e) {

            appLogger.logError("Unable to scan " + sourceLabel + " users dir: " + usersDir, e);

            return null;
        }
    }

    /*
     * The shared profile.json reader behind both sources' discovery:
     * applies the Python-side user gating (sample is scaffold, .paused opts
     * a user out — expected states, skipped silently) and parses the
     * profile. Null = skip this user (reason logged for real problems).
     */
    private JsonNode readProfileJson(Path userDir, String sourceLabel) {

        String name = userDir.getFileName().toString();

        if ("sample".equals(name) || Files.exists(userDir.resolve(".paused"))) {
            return null;
        }

        Path profileFile = userDir.resolve("profile.json");

        if (!Files.isReadable(profileFile)) {

            appLogger.log("No readable profile.json — skipping " + sourceLabel + " user: " + name);

            return null;
        }

        try {

            return JSON.readTree(Files.readString(profileFile));

        } catch (Exception e) {

            appLogger.logError("Unreadable profile.json — skipping " + sourceLabel + " user: " + name, e);

            return null;
        }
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
