package com.naukri.updater.service;

import com.microsoft.playwright.*;
import com.microsoft.playwright.options.LoadState;
import com.microsoft.playwright.options.WaitForSelectorState;
import com.naukri.updater.model.NaukriJob;
import com.naukri.updater.model.NaukriUserTarget;
import com.naukri.updater.util.AppLogger;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Naukri.com as a second scraped job source (Stories 18-19): per-user sweep
 * over the profile-derived search URLs, card harvest, then JD page
 * extraction into NaukriJob records exported per user via JobExportService.
 * Mirrors IndeedService's structure: lazy per-user persistent contexts in
 * dedicated logged-out sibling profile dirs, all target titles swept every
 * run, the card cap applied per search, one failed/empty search never
 * starves later titles. A Naukri block/CAPTCHA (NaukriService's markers +
 * the Indeed verification heuristics) triggers a manual alert + wait and,
 * when unresolved, a PER-SOURCE cooldown — Indeed's cooldown state is
 * untouched. Nobody logs in for Naukri scraping, so a login wall skips that
 * user and the run continues.
 */
@Service
@RequiredArgsConstructor
public class NaukriScrapeService {

    private final AppLogger appLogger;

    private final JobExportService jobExportService;

    private final JobhuntUserService jobhuntUserService;

    // Story 20: the shared, source-neutral repo push (recursive staging
    // covers the naukri/ subdir of the private indeed-jobs clone).
    private final JobExportRepoPushService repoPushService;


    // ============================================================
    // CONFIGURATION
    // ============================================================

    @Value("${brave.executable.path}")
    private String braveExecutablePath;

    // Dedicated logged-out scrape profile (never the Brave Default dir, an
    // Indeed dir, or the upload service's dir). Secondary users get sibling
    // dirs derived from this one.
    @Value("${naukri.scrape.brave.user.data.dir}")
    private String naukriScrapeUserDataDir;

    // Only used to normalize relative card hrefs ("/job-listings-...") into
    // absolute job URLs; the search URLs themselves come from the builder.
    @Value("${naukri.search.url.base:https://www.naukri.com}")
    private String naukriSearchUrlBase;

    // Card cap PER SEARCH (Story 14 semantics), not per user.
    @Value("${naukri.max.jobs.per.run:10}")
    private int maxJobsPerRun;

    // Per-source cooldown: a Naukri block pauses ONLY Naukri scraping.
    @Value("${naukri.scrape.cooldown.minutes:60}")
    private long scrapeCooldownMinutes;

    // Shared with the upload service — same site, same human resolving it.
    @Value("${naukri.manual.timeout.seconds:300}")
    private int manualTimeoutSeconds;


    // ============================================================
    // PLAYWRIGHT
    // ============================================================

    private Playwright playwright;

    // One persistent context per user, launched lazily on that user's first
    // scrape — a user with nothing to do never pays for a browser.
    private final Map<String, BrowserContext> contextsByUser = new LinkedHashMap<>();


    // ============================================================
    // PROCESS STATE
    // ============================================================

    private final AtomicBoolean processing = new AtomicBoolean(false);

    // Job ids already handled this app session (across searches and users):
    // a card surfaced by two titles has its JD page opened at most once.
    // File-level dedupe (isExported) additionally skips ids exported by any
    // earlier app session — both checks run BEFORE a page is opened.
    private final Set<String> harvestedJobIds = new LinkedHashSet<>();


    // ============================================================
    // BLOCK/COOLDOWN STATE (per-source, Indeed is unaffected)
    // ============================================================

    private volatile long blockedUntil = 0L;


    // Story 15 pinned selectors: the card wrapper is stable and carries the
    // canonical data-job-id; the title anchor's href ends in the same id.
    private static final String CARD_SELECTOR = "div.srp-jobtuple-wrapper";

    private static final String TITLE_LINK_SELECTOR = "a.title";

    private static final Pattern TRAILING_DIGITS = Pattern.compile("(\\d+)$");


    // ============================================================
    // JD PAGE ANCHORS (Story 15 spike — hashed-class rule)
    // ============================================================

    /*
     * Naukri classes are styles_<semantic-segment>__<hash>: the semantic
     * segment is stable, so ONLY substring [class*='<semantic-segment>']
     * selectors are used below — never a full hashed class. Selector drift
     * degrades to null (extras) or a skipped job (description), never a
     * crashed run. If the job-desc segment ever drifts, the durable recipe
     * from Story 15 is the structural walk: the class-less h2 whose text
     * starts "Job description" -> its parent section holds the full JD.
     */
    private static final String DESCRIPTION_SECTION_SELECTOR = "section[class*='job-desc']";

    private static final String TITLE_SELECTOR = "h1[title]";

    private static final String COMPANY_SELECTOR = "div[class*='jd-header-comp-name'] a";

    private static final String LOCATION_SELECTOR = "div[class*='jhc__loc'] span";

    private static final String SALARY_SELECTOR = "div[class*='jhc__salary'] span";

    private static final String DEFAULT_TITLE = "Naukri Job";

    /*
     * The Indeed salary text pattern, reused verbatim (Story 19): Naukri's
     * jhc__salary span also renders "Not Disclosed", which fails the pattern
     * and degrades to null like any other non-salary text.
     */
    private static final Pattern SALARY_TEXT_PATTERN = Pattern.compile(
            "(?i)(₹|\\$|£|€|rs\\.?\\s|lpa|lakh|lac|crore|"
                    + "per\\s+(month|year|annum|hour)|"
                    + "an?\\s+(month|year|week|day|hour)\\b|"
                    + "/\\s*(month|year|hr|hour|mo|yr))");


    // ============================================================
    // INITIALIZATION
    // ============================================================

    /*
     * Validates the environment and starts Playwright only. Browser
     * contexts launch lazily per user in getContextFor — the multi-user run
     * must not pay to open every profile up front.
     */
    @PostConstruct
    public void init() {

        try {

            Path executable = Paths.get(braveExecutablePath);

            if (!Files.exists(executable)) {
                throw new IllegalStateException("Brave executable not found: " + braveExecutablePath);
            }

            Files.createDirectories(Paths.get(naukriScrapeUserDataDir));

            playwright = Playwright.create();

            appLogger.log("Naukri scrape Playwright started (browsers launch per user on demand).");

        } catch (Exception e) {

            appLogger.logError("Failed to initialize Naukri scrape browser.", e);

            throw new RuntimeException("Unable to initialize Naukri scrape browser", e);
        }
    }


    // ============================================================
    // MAIN PROCESS
    // ============================================================

    public void processJobs() {

        if (isBlockedCooldownActive()) {

            logBlockedCooldown();

            return;
        }

        if (!processing.compareAndSet(false, true)) {

            appLogger.log("Naukri scrape is already running. Skipping.");

            return;
        }

        try {

            List<NaukriUserTarget> targets = jobhuntUserService.discoverNaukriTargets();

            if (targets.isEmpty()) {

                appLogger.log("No Naukri users discovered — nothing to scrape.");

                return;
            }

            appLogger.log("========================================");

            appLogger.log("Starting Naukri scrape for " + targets.size() + " user(s)...");

            for (NaukriUserTarget target : targets) {

                if (isBlockedCooldownActive()) {

                    appLogger.log("Stopping remaining Naukri users because a block was detected.");

                    break;
                }

                processUser(target);
            }

        } catch (Exception e) {

            appLogger.logError("Naukri scrape failed.", e);

        } finally {

            // Push the run's exported naukri/*.jsonl to the private
            // indeed-jobs repo (Story 20). Best effort by contract: failures
            // are logged inside the service and never propagate into the
            // scrape run's outcome. Runs before the flag clears so a
            // concurrent trigger cannot interleave.
            repoPushService.commitAndPush();

            processing.set(false);

            appLogger.log("Naukri scrape finished.");

            appLogger.log("========================================");
        }
    }


    // ============================================================
    // PER-USER PROCESS
    // ============================================================

    private void processUser(NaukriUserTarget target) {

        appLogger.log("----------------------------------------");

        appLogger.log("Naukri user: " + target.name() + (target.primary() ? " (primary)" : " (logged out)"));

        try {

            // One lazy per-user context/page shared by every search in the sweep.
            Page page = getOrCreateNaukriPage(target);

            sweepSearches(target, searchUrl -> processSearch(page, target, searchUrl));

        } catch (Exception e) {

            appLogger.logError("Naukri scrape failed for user: " + target.name(), e);
        }
    }


    // ============================================================
    // SEARCH SWEEP (all target titles every run — Story 14 semantics)
    // ============================================================

    /*
     * One search step of a user's sweep: navigate, harvest the visible
     * cards. Injected so the sweep order/stop semantics stay unit-testable
     * without a browser. Returns whether the user's remaining searches
     * should run.
     */
    @FunctionalInterface
    interface SearchStep {

        boolean run(String searchUrl);
    }

    /*
     * Sweeps every derived search URL for one user. There is deliberately no
     * shared card budget here — naukri.max.jobs.per.run applies inside each
     * search, so an earlier title can never starve a later one. The sweep
     * stops when a search reports the user should not continue (login wall,
     * unresolved block) or when the per-source cooldown activates mid-sweep.
     */
    void sweepSearches(NaukriUserTarget target, SearchStep searchStep) {

        List<String> searchUrls = target.searchUrls();

        for (int i = 0; i < searchUrls.size(); i++) {

            if (isBlockedCooldownActive()) {

                appLogger.log("Stopping remaining Naukri searches for " + target.name()
                        + " because a block was detected.");

                return;
            }

            appLogger.log("Opening Naukri search (" + (i + 1) + "/" + searchUrls.size()
                    + ") for " + target.name() + ": " + searchUrls.get(i));

            if (!searchStep.run(searchUrls.get(i))) {

                return;
            }
        }
    }


    // ============================================================
    // PER-SEARCH PROCESS
    // ============================================================

    /*
     * One search URL. Returns false when this user's remaining searches must
     * be skipped: an unresolved block/CAPTCHA (per-source cooldown activated)
     * or a login wall (nobody logs in for Naukri). A search with no job
     * cards (e.g. zero results for one title) or a failed navigation returns
     * true — later titles still get their turn.
     */
    private boolean processSearch(Page page, NaukriUserTarget target, String searchUrl) {

        try {

            page.navigate(searchUrl);

            page.waitForLoadState(LoadState.DOMCONTENTLOADED);

            page.waitForTimeout(2_000);


            // ========================================================
            // BLOCK / CAPTCHA
            // ========================================================

            if (isBlocked(page)) {

                appLogger.log("Naukri block/CAPTCHA detected on the search page.");

                if (!waitForManualResolution(page)) {

                    activateBlockCooldown();

                    appLogger.log("Block not resolved within timeout. Stopping this run.");

                    return false;
                }

                appLogger.log("Block resolved. Reloading Naukri search page.");

                page.navigate(searchUrl);

                page.waitForLoadState(LoadState.DOMCONTENTLOADED);

                page.waitForTimeout(2_000);
            }


            // ========================================================
            // LOGIN (nobody logs in for Naukri — skip the user)
            // ========================================================

            if (isOnLoginPage(page)) {

                appLogger.log("Naukri login wall — skipping user: " + target.name());

                return false;
            }


            // ========================================================
            // JOB CARDS
            // ========================================================

            if (!waitForJobCards(page)) {

                // waitForJobCards activates the cooldown when a block
                // stopped the cards; otherwise this title simply had none.
                if (isBlockedCooldownActive()) {
                    return false;
                }

                appLogger.log("No Naukri job cards were found for search: " + searchUrl);

                return true;
            }


            Map<String, String> jobUrlsById = harvestCards(page);

            processHarvestedJobs(target, jobUrlsById,
                    (jobId, jobUrl) -> processSingleJob(page, target, jobId, jobUrl));

            return true;

        } catch (Exception e) {

            appLogger.logError("Naukri search failed: " + searchUrl, e);

            return true;
        }
    }


    // ============================================================
    // HARVESTED JOBS (Story 19 — dedupe, then open + extract + export)
    // ============================================================

    /*
     * One job step of a search's harvest: open the JD page, extract the
     * NaukriJob, export it. Injected so the dedupe/stop semantics stay
     * unit-testable without a browser (same seam idea as SearchStep).
     * Returns whether this search's remaining jobs should run.
     */
    @FunctionalInterface
    interface JobStep {

        boolean run(String jobId, String jobUrl);
    }

    /*
     * Walks one search's harvested jobs. BOTH dedupe layers run BEFORE a
     * page is opened: the in-session harvested set (a card surfaced by two
     * titles is opened once) and the per-file export check (naukri:<id>
     * against <exportDir>/naukri/<user>.jsonl — jobs exported by earlier app
     * sessions are never reopened). A step that skips one job (e.g. missing
     * description) returns true and the next job is processed; a step that
     * reports a stop (unresolved block) ends this search's loop.
     */
    void processHarvestedJobs(NaukriUserTarget target, Map<String, String> jobUrlsById, JobStep jobStep) {

        for (Map.Entry<String, String> job : jobUrlsById.entrySet()) {

            if (isBlockedCooldownActive()) {

                appLogger.log("Stopping remaining Naukri jobs because a block was detected.");

                return;
            }

            String jobId = job.getKey();

            if (harvestedJobIds.contains(jobId)) {

                appLogger.log("Already harvested Naukri job: " + jobId);

                continue;
            }

            if (jobExportService.isExported(target.exportFile(), "naukri:" + jobId)) {

                appLogger.log("Already exported Naukri job: " + jobId);

                continue;
            }

            if (job.getValue() == null || job.getValue().isBlank()) {

                appLogger.log("No URL for Naukri job — skipping: " + jobId);

                harvestedJobIds.add(jobId);

                continue;
            }

            try {

                if (jobStep.run(jobId, job.getValue())) {

                    harvestedJobIds.add(jobId);

                } else {

                    return;
                }

            } catch (Exception e) {

                appLogger.logError("Naukri job failed: " + jobId, e);
            }
        }
    }


    // ============================================================
    // PROCESS SINGLE JOB (open the JD page)
    // ============================================================

    /*
     * Opens one harvested job URL and extracts + exports the NaukriJob.
     * Returns false when this search's remaining jobs must be skipped
     * (unresolved block/CAPTCHA -> per-source cooldown). A missing/empty
     * description skips ONLY this job — the return stays true so later jobs
     * are unaffected. Company/location/salary degrade to null inside the
     * extractor and never fail the job.
     */
    boolean processSingleJob(Page page, NaukriUserTarget target, String jobId, String jobUrl) {

        appLogger.log("----------------------------------------");

        appLogger.log("Processing Naukri job: " + jobId);

        appLogger.log("Opening Naukri job: " + jobUrl);

        try {

            page.navigate(jobUrl);

            page.waitForLoadState(LoadState.DOMCONTENTLOADED);

            page.waitForTimeout(1_500);


            // ========================================================
            // BLOCK / CAPTCHA
            // ========================================================

            if (isBlocked(page)) {

                appLogger.log("Naukri block/CAPTCHA detected on the job page.");

                if (!waitForManualResolution(page)) {

                    activateBlockCooldown();

                    appLogger.log("Block not resolved within timeout. Stopping this run.");

                    return false;
                }
            }


            // ========================================================
            // JOB DESCRIPTION (required — missing means skip this job)
            // ========================================================

            Locator descriptionSection = page.locator(DESCRIPTION_SECTION_SELECTOR);

            try {

                descriptionSection.first().waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE).setTimeout(20_000));

            } catch (Exception e) {

                if (isBlocked(page)) {

                    appLogger.log("Block/CAPTCHA appeared while waiting for the Naukri job description.");

                    if (waitForManualResolution(page)) {

                        descriptionSection.first().waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE).setTimeout(20_000));

                    } else {

                        activateBlockCooldown();

                        return false;
                    }

                } else {

                    appLogger.log("Naukri job description not found. Skipping " + jobId);

                    return true;
                }
            }


            NaukriJob job = extractNaukriJob(page, jobId, jobUrl);

            if (job.description() == null || job.description().isBlank()) {

                appLogger.log("Naukri job description is empty. Skipping " + jobId);

                return true;
            }

            logJobDetails(job);

            jobExportService.append(target.exportFile(), job);

            return true;

        } catch (Exception e) {

            appLogger.logError("Naukri job page failed: " + jobId, e);

            return true;
        }
    }


    // ============================================================
    // JD EXTRACTION (Story 15 anchors)
    // ============================================================

    /*
     * Builds the full scrape record for the currently open job page
     * (mirrors IndeedService.extractJobDetails). description comes from the
     * Story 15 JD section with its leading heading line stripped; title from
     * the h1[title] attribute (defaulting rather than failing);
     * company/location/salary are best-effort — a missing extra degrades to
     * null, never fails the job. postedAt stays null (cards show only
     * relative ages).
     */
    NaukriJob extractNaukriJob(Page page, String jobId, String jobUrl) {

        return new NaukriJob(
                "naukri:" + jobId,
                "naukri",
                firstLine(extractFirstVisibleText(page, COMPANY_SELECTOR)),
                extractJobTitle(page),
                extractFirstVisibleText(page, LOCATION_SELECTOR),
                jobUrl,
                readDescription(page),
                extractSalary(page),
                null,
                LocalDateTime.now());
    }

    /*
     * The JD section's innerText starts with the "Job description" heading
     * line (Story 15) — drop it. Heading-only text means there is no actual
     * JD, so it degrades to null and the caller skips the job.
     */
    private String readDescription(Page page) {

        String text = safeInnerText(page, DESCRIPTION_SECTION_SELECTOR);

        if (text == null) {
            return null;
        }

        String trimmed = text.strip();

        if (trimmed.isBlank()) {
            return null;
        }

        if (trimmed.toLowerCase(java.util.Locale.ROOT).startsWith("job description")) {

            int newline = trimmed.indexOf('\n');

            if (newline < 0) {
                return null;
            }

            String body = trimmed.substring(newline + 1).strip();

            return body.isBlank() ? null : body;
        }

        return trimmed;
    }

    /*
     * h1[title] is the pinned anchor (Story 15): the title attribute first,
     * then the h1's own text. Any failure defaults the title instead of
     * failing the job.
     */
    private String extractJobTitle(Page page) {

        try {

            Locator heading = page.locator(TITLE_SELECTOR);

            if (heading.count() > 0 && heading.first().isVisible()) {

                String title = heading.first().getAttribute("title");

                if (title == null || title.isBlank()) {
                    title = heading.first().innerText();
                }

                if (title != null && !title.isBlank()) {
                    return title.trim();
                }
            }

        } catch (Exception ignored) {
        }

        try {

            Locator heading = page.locator("h1");

            if (heading.count() > 0) {

                String title = heading.first().innerText();

                if (title != null && !title.isBlank()) {
                    return title.trim();
                }
            }

        } catch (Exception ignored) {
        }

        return DEFAULT_TITLE;
    }

    /*
     * JD header salary span (Story 15). "Not Disclosed" and any other
     * non-salary text fail the salary pattern and degrade to null.
     */
    private String extractSalary(Page page) {

        String text = extractFirstVisibleText(page, SALARY_SELECTOR);

        if (text == null) {
            return null;
        }

        return SALARY_TEXT_PATTERN.matcher(text).find() ? text : null;
    }

    private String extractFirstVisibleText(Page page, String... selectors) {

        for (String selector : selectors) {

            try {

                Locator locator = page.locator(selector);

                if (locator.count() > 0 && locator.first().isVisible()) {

                    String text = locator.first().innerText();

                    if (text != null && !text.isBlank()) {
                        return text.trim();
                    }
                }

            } catch (Exception ignored) {
            }
        }

        return null;
    }

    private String safeInnerText(Page page, String selector) {

        try {

            Locator locator = page.locator(selector);

            if (locator.count() > 0) {

                String text = locator.first().innerText();

                if (text != null && !text.isBlank()) {
                    return text.trim();
                }
            }

        } catch (Exception ignored) {
        }

        return null;
    }

    /*
     * Container nodes like the company anchor can carry extra lines (rating,
     * reviews); the first line is the value we want (Indeed precedent).
     */
    private String firstLine(String value) {

        if (value == null) {
            return null;
        }

        String[] lines = value.split("\\R");

        String first = lines.length > 0 ? lines[0].trim() : "";

        return first.isBlank() ? null : first;
    }


    // ============================================================
    // LOG JOB DETAILS
    // ============================================================

    private void logJobDetails(NaukriJob job) {

        appLogger.log("Scraped Naukri job: " + job.jobId());

        appLogger.log("Title: " + job.title());

        appLogger.log("Company: " + job.company());

        appLogger.log("Location: " + job.location());

        appLogger.log("Salary: " + job.salary());

        appLogger.log("URL: " + job.url());

        String description = job.description() == null ? "" : job.description();

        appLogger.log("Description length: " + description.length());

        appLogger.log("Description preview: "
                + description.substring(0, Math.min(300, description.length())).replaceAll("\\s+", " "));
    }


    // ============================================================
    // CARD HARVEST (Story 18 — collect ids + URLs, cap per search)
    // ============================================================

    /*
     * Collects job ids and URLs from the visible cards of ONE search. Cap
     * semantics mirror Indeed: naukri.max.jobs.per.run applies to THIS
     * search, not to the user's whole sweep — every target title gets its
     * own full budget. Id = the card's canonical data-job-id, falling back
     * to the title href's trailing digits (Story 15 proved both carry the
     * same 12-digit id); URL = the title href, normalized absolute. The map
     * (insertion-ordered, duplicates within one search collapsed) feeds
     * processHarvestedJobs, which dedupes and opens each JD page (Story 19).
     */
    private Map<String, String> harvestCards(Page page) {

        Locator jobCards = page.locator(CARD_SELECTOR);

        int totalCards = jobCards.count();

        int limit = Math.min(totalCards, maxJobsPerRun);

        appLogger.log("Naukri job cards found: " + totalCards);

        appLogger.log("Maximum cards this search: " + limit);

        Map<String, String> jobUrlsById = new LinkedHashMap<>();

        for (int i = 0; i < limit; i++) {

            try {

                Locator card = jobCards.nth(i);

                String jobId = readJobId(card);

                if (jobId == null || jobId.isBlank()) {
                    continue;
                }

                String url = absoluteUrl(readJobUrl(card));

                jobUrlsById.putIfAbsent(jobId, url);

            } catch (Exception e) {

                appLogger.log("Unable to read Naukri job card index " + i);
            }
        }

        appLogger.log("Unique Naukri jobs harvested: " + jobUrlsById.size());

        return jobUrlsById;
    }

    private String readJobId(Locator card) {

        try {

            String jobId = card.getAttribute("data-job-id");

            if (jobId != null && !jobId.isBlank()) {
                return jobId.trim();
            }

        } catch (Exception ignored) {
        }

        // Fallback (Story 15): the canonical job URL ends in the same id.
        Matcher trailing = TRAILING_DIGITS.matcher(readJobUrl(card));

        return trailing.find() ? trailing.group(1) : null;
    }

    private String readJobUrl(Locator card) {

        try {

            Locator title = card.locator(TITLE_LINK_SELECTOR);

            if (title.count() > 0) {

                String href = title.first().getAttribute("href");

                if (href != null && !href.isBlank()) {
                    return href.trim();
                }
            }

        } catch (Exception ignored) {
        }

        return null;
    }

    private String absoluteUrl(String href) {

        if (href == null) {
            return null;
        }

        if (href.startsWith("http")) {
            return href;
        }

        String base = naukriSearchUrlBase == null ? "" : naukriSearchUrlBase.trim();

        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }

        return href.startsWith("/") ? base + href : base + "/" + href;
    }


    // ============================================================
    // PER-USER BROWSER CONTEXT
    // ============================================================

    private BrowserContext getContextFor(NaukriUserTarget target) {

        BrowserContext existing = contextsByUser.get(target.name());

        if (existing != null) {
            return existing;
        }

        try {

            Path userDataDirectory = target.profileDir();

            Files.createDirectories(userDataDirectory);

            appLogger.log("Launching dedicated Brave browser for Naukri user: " + target.name());

            BrowserContext context = playwright.chromium().launchPersistentContext(userDataDirectory, new BrowserType.LaunchPersistentContextOptions().setExecutablePath(Paths.get(braveExecutablePath)).setHeadless(false).setViewportSize(1440, 900).setArgs(List.of("--disable-blink-features=AutomationControlled", "--disable-features=IsolateOrigins,site-per-process", "--no-default-browser-check", "--no-first-run", "--disable-popup-blocking")));

            context.addInitScript("Object.defineProperty(navigator, 'webdriver', {get: () => undefined});");

            contextsByUser.put(target.name(), context);

            appLogger.log("Naukri Brave browser started for user: " + target.name());

            return context;

        } catch (Exception e) {

            throw new IllegalStateException("Unable to launch Naukri browser for user " + target.name(), e);
        }
    }


    // ============================================================
    // GET / CREATE NAUKRI PAGE
    // ============================================================

    private Page getOrCreateNaukriPage(NaukriUserTarget target) {

        BrowserContext context = getContextFor(target);

        for (Page page : context.pages()) {

            try {

                if (!page.isClosed()) {

                    String url = page.url();

                    if (url != null && url.toLowerCase().contains("naukri")) {

                        return page;
                    }
                }

            } catch (Exception ignored) {
            }
        }

        return context.newPage();
    }


    // ============================================================
    // LOGIN DETECTION
    // ============================================================

    private boolean isOnLoginPage(Page page) {

        try {

            if (page == null || page.isClosed()) {
                return false;
            }

            String url = page.url();

            if (url != null && (url.contains("/nlogin/login") || url.contains("/login"))) {
                return true;
            }

            Locator password = page.locator("input[type='password']");

            return password.count() > 0 && password.first().isVisible();

        } catch (Exception e) {

            appLogger.logError("Unable to check Naukri login state.", e);

            return false;
        }
    }


    // ============================================================
    // BLOCK / CAPTCHA DETECTION
    // ============================================================

    /*
     * NaukriService's CAPTCHA markers (the upload flow's proven set) plus
     * the Indeed verification heuristics (challenge/turnstile URLs,
     * Cloudflare frames, body-text markers). The Story 15 spike observed
     * zero anti-bot from a logged-out profile, so this is precautionary —
     * a false negative only means a noisy search, never a crash.
     */
    private boolean isBlocked(Page page) {

        try {

            if (page == null || page.isClosed()) {
                return false;
            }

            String url = page.url();

            if (url != null) {

                String lowerUrl = url.toLowerCase();

                if (lowerUrl.contains("/challenge") || lowerUrl.contains("turnstile.") || lowerUrl.contains("captcha")) {

                    return true;
                }
            }

            if (isVisible(page, "text=Verify you are human")
                    || isVisible(page, "iframe[src*='captcha']")
                    || isVisible(page, ".captcha-container")) {

                return true;
            }

            Locator turnstile = page.locator("iframe[src*='challenges.cloudflare.com'], "
                    + "iframe[src*='turnstile'], "
                    + ".cf-turnstile, "
                    + "#cf-challenge-running");

            if (turnstile.count() > 0) {

                return true;
            }

            Locator body = page.locator("body");

            if (body.count() == 0) {

                return false;
            }

            String bodyText = body.innerText();

            if (bodyText == null) {

                return false;
            }

            String text = bodyText.toLowerCase();

            return text.contains("additional verification required")
                    || text.contains("verify you are human")
                    || text.contains("security verification");

        } catch (Exception e) {

            appLogger.logError("Unable to check Naukri block state.", e);

            return false;
        }
    }

    private boolean isVisible(Page page, String selector) {

        Locator locator = page.locator(selector);

        return locator.count() > 0 && locator.first().isVisible();
    }


    // ============================================================
    // MANUAL ALERT + WAIT
    // ============================================================

    private void triggerManualAlert(String message) {

        java.awt.Toolkit.getDefaultToolkit().beep();

        try {

            Runtime.getRuntime().exec(new String[]{"osascript", "-e", "display notification \"" + message.replace("\"", "\\\"") + "\" with title " + "\"Naukri Scrape Automation\" " + "sound name \"Glass\""});

        } catch (Exception ignored) {
        }
    }

    private boolean waitForManualResolution(Page page) {

        triggerManualAlert("Naukri block/CAPTCHA detected — please solve it in the browser window.");

        try {

            for (int i = 0; i < manualTimeoutSeconds / 5; i++) {

                if (!isBlocked(page)) {

                    appLogger.log("Block resolved by user. URL: " + page.url());

                    return true;
                }

                page.waitForTimeout(5_000);
            }

        } catch (Exception e) {

            appLogger.logError("Error while waiting for block resolution.", e);
        }

        return false;
    }


    // ============================================================
    // PER-SOURCE COOLDOWN
    // ============================================================

    private void activateBlockCooldown() {

        blockedUntil = System.currentTimeMillis() + scrapeCooldownMinutes * 60_000L;

        appLogger.log("Naukri automation paused for " + scrapeCooldownMinutes
                + " minutes because a block/CAPTCHA was detected. Indeed automation is unaffected.");
    }

    private boolean isBlockedCooldownActive() {

        return System.currentTimeMillis() < blockedUntil;
    }

    private void logBlockedCooldown() {

        long remainingMillis = blockedUntil - System.currentTimeMillis();

        long remainingMinutes = Math.max(1, (remainingMillis + 59_999) / 60_000);

        appLogger.log("Naukri automation is currently paused.");

        appLogger.log("Cooldown remaining: " + remainingMinutes + " minute(s).");
    }


    // ============================================================
    // WAIT FOR JOB CARDS
    // ============================================================

    private boolean waitForJobCards(Page page) {

        Locator cards = page.locator(CARD_SELECTOR);

        try {

            cards.first().waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE).setTimeout(30_000));

            appLogger.log("Naukri job cards loaded.");

            return true;

        } catch (Exception e) {

            if (isBlocked(page)) {

                appLogger.log("Block/CAPTCHA appeared while waiting for Naukri job cards.");

                if (waitForManualResolution(page)) {

                    cards.first().waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE).setTimeout(30_000));

                    appLogger.log("Naukri job cards loaded after block resolution.");

                    return true;
                }

                activateBlockCooldown();

                return false;
            }

            appLogger.logError("Unable to load Naukri job cards.", e);

            return false;
        }
    }


    // ============================================================
    // CLEANUP
    // ============================================================

    @PreDestroy
    public void cleanup() {

        appLogger.log("Closing Naukri scrape browsers...");


        for (Map.Entry<String, BrowserContext> entry : contextsByUser.entrySet()) {

            try {

                entry.getValue().close();

            } catch (Exception e) {

                appLogger.logError("Error closing Naukri BrowserContext for user: " + entry.getKey(), e);
            }
        }

        contextsByUser.clear();


        try {

            if (playwright != null) {
                playwright.close();
            }

        } catch (Exception e) {

            appLogger.logError("Error closing Playwright.", e);
        }


        appLogger.log("Naukri scrape browsers closed.");
    }
}
