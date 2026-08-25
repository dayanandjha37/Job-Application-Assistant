package com.naukri.updater.service;

import com.microsoft.playwright.*;
import com.microsoft.playwright.options.LoadState;
import com.microsoft.playwright.options.WaitForSelectorState;
import com.naukri.updater.model.IndeedJob;
import com.naukri.updater.model.IndeedUserTarget;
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
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class IndeedService {

    private final AppLogger appLogger;

    private final IndeedJobExportService jobExportService;

    private final JobhuntUserService jobhuntUserService;

    private final IndeedRepoPushService repoPushService;

    // ============================================================
    // CONFIGURATION
    // ============================================================

    @Value("${brave.executable.path}")
    private String braveExecutablePath;

    @Value("${indeed.brave.user.data.dir}")
    private String indeedUserDataDir;

    // Legacy fallback: used only when no users dir is discovered (app runs
    // without the PWP_jobhunt checkout present).
    @Value("${indeed.jobs.url:https://in.indeed.com}")
    private String indeedJobsUrl;

    @Value("${indeed.jobs.export.file:./indeed-jobs/indeed-jobs.jsonl}")
    private String indeedExportFile;

    @Value("${indeed.max.jobs.per.run:10}")
    private int maxJobsPerRun;

    @Value("${indeed.verification.cooldown.minutes:60}")
    private long verificationCooldownMinutes;

    @Value("${indeed.manual.timeout.seconds:300}")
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

    // JobIds are globally unique on Indeed, so one in-memory set serves all users.
    private final Set<String> processedJobIds = new LinkedHashSet<>();


    // ============================================================
    // VERIFICATION STATE
    // ============================================================

    private volatile long verificationBlockedUntil = 0L;


    // ============================================================
    // INITIALIZATION
    // ============================================================

    /*
     * Validates the environment and starts Playwright only. Browser contexts
     * launch lazily per user in getContextFor — the multi-user run must not
     * pay to open every profile up front.
     */
    @PostConstruct
    public void init() {

        try {

            Path executable = Paths.get(braveExecutablePath);

            if (!Files.exists(executable)) {
                throw new IllegalStateException("Brave executable not found: " + braveExecutablePath);
            }

            Files.createDirectories(Paths.get(indeedUserDataDir));

            playwright = Playwright.create();

            appLogger.log("Indeed Playwright started (browsers launch per user on demand).");

        } catch (Exception e) {

            appLogger.logError("Failed to initialize Indeed browser.", e);

            throw new RuntimeException("Unable to initialize Indeed browser", e);
        }
    }


    // ============================================================
    // MAIN PROCESS
    // ============================================================

    public void processJobs() {

        if (isVerificationCooldownActive()) {

            logVerificationCooldown();

            return;
        }

        if (!processing.compareAndSet(false, true)) {

            appLogger.log("Indeed processing is already running. Skipping.");

            return;
        }

        try {

            List<IndeedUserTarget> targets = jobhuntUserService.discoverTargets();

            if (targets.isEmpty()) {

                appLogger.log("No Indeed users discovered — falling back to the legacy single target.");

                targets = List.of(legacyTarget());
            }

            appLogger.log("========================================");

            appLogger.log("Starting Indeed job processing for " + targets.size() + " user(s)...");

            for (IndeedUserTarget target : targets) {

                if (isVerificationCooldownActive()) {

                    appLogger.log("Stopping remaining Indeed users because verification was detected.");

                    break;
                }

                processUser(target);
            }

        } catch (Exception e) {

            appLogger.logError("Indeed processing failed.", e);

        } finally {

            // Push the run's exported *.jsonl to the private indeed-jobs repo.
            // Best effort by contract: failures are logged inside the service
            // and never propagate into the scrape run's outcome. Runs before
            // the flag clears so a concurrent trigger cannot interleave.
            repoPushService.commitAndPush();

            processing.set(false);

            appLogger.log("Indeed processing finished.");

            appLogger.log("========================================");
        }
    }

    /*
     * Single-user behavior from before multi-user support: the configured
     * landing URL, export file, and warm profile, with manual-login waits.
     */
    private IndeedUserTarget legacyTarget() {

        return new IndeedUserTarget(
                "default",
                List.of(indeedJobsUrl),
                Paths.get(indeedUserDataDir),
                Paths.get(indeedExportFile),
                true);
    }


    // ============================================================
    // PER-USER PROCESS
    // ============================================================

    private void processUser(IndeedUserTarget target) {

        appLogger.log("----------------------------------------");

        appLogger.log("Indeed user: " + target.name() + (target.primary() ? " (primary)" : " (logged out)"));

        try {

            // One lazy per-user context/page shared by every search in the sweep.
            Page page = getOrCreateIndeedPage(target);

            sweepSearches(target, searchUrl -> processSearch(page, target, searchUrl));

        } catch (Exception e) {

            appLogger.logError("Indeed processing failed for user: " + target.name(), e);
        }
    }


    // ============================================================
    // SEARCH SWEEP (Story 14: all target titles every run)
    // ============================================================

    /*
     * One search step of a user's sweep: navigate, scrape the visible cards.
     * Injected so the sweep order/stop semantics stay unit-testable without
     * a browser. Returns whether the user's remaining searches should run.
     */
    @FunctionalInterface
    interface SearchStep {

        boolean run(String searchUrl);
    }

    /*
     * Sweeps every derived search URL for one user. There is deliberately no
     * shared job budget here — indeed.max.jobs.per.run applies inside each
     * search, so an earlier title can never starve a later one. The sweep
     * stops when a search reports the user should not continue (login wall
     * skipped, unresolved verification, login timeout) or when the global
     * verification cooldown activates mid-sweep.
     */
    void sweepSearches(IndeedUserTarget target, SearchStep searchStep) {

        List<String> searchUrls = target.searchUrls();

        for (int i = 0; i < searchUrls.size(); i++) {

            if (isVerificationCooldownActive()) {

                appLogger.log("Stopping remaining Indeed searches for " + target.name()
                        + " because verification was detected.");

                return;
            }

            appLogger.log("Opening Indeed search (" + (i + 1) + "/" + searchUrls.size()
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
     * be skipped: unresolved verification (global cooldown activated), a
     * login wall on a logged-out user, or a primary-login timeout. A search
     * with no job cards (e.g. zero results for one title) or a failed
     * navigation returns true — later titles still get their turn.
     */
    private boolean processSearch(Page page, IndeedUserTarget target, String searchUrl) {

        try {

            page.navigate(searchUrl);

            page.waitForLoadState(LoadState.DOMCONTENTLOADED);

            page.waitForTimeout(2_000);


            // ========================================================
            // VERIFICATION
            // ========================================================

            if (isVerificationRequired(page)) {

                appLogger.log("Indeed/Cloudflare verification detected on jobs page.");

                if (!waitForManualVerification(page)) {

                    activateVerificationCooldown();

                    appLogger.log("Verification not resolved within timeout. Stopping this run.");

                    return false;
                }

                appLogger.log("Verification resolved. Reloading Indeed jobs page.");

                page.navigate(searchUrl);

                page.waitForLoadState(LoadState.DOMCONTENTLOADED);

                page.waitForTimeout(2_000);
            }


            // ========================================================
            // LOGIN
            // ========================================================

            if (isOnLoginPage(page)) {

                // Only the primary profile has a session worth logging into —
                // and only the owner can do it. A login wall on a logged-out
                // user's search means Indeed wants an account: skip, never block.
                if (!target.primary()) {

                    appLogger.log("Indeed login wall for logged-out user — skipping: " + target.name());

                    return false;
                }

                appLogger.log("Indeed session is not authenticated.");

                triggerManualAlert("Indeed login required — please log in " + "in the open browser window.");

                if (!waitForManualLogin(page)) {

                    appLogger.log("Timed out waiting for Indeed login. " + "Skipping user: " + target.name());

                    return false;
                }

                appLogger.log("Indeed login completed. Resuming automation.");

                page.navigate(searchUrl);

                page.waitForLoadState(LoadState.DOMCONTENTLOADED);

                page.waitForTimeout(1_500);
            }


            // ========================================================
            // JOB CARDS
            // ========================================================

            if (!waitForJobCards(page)) {

                // waitForJobCards activates the cooldown when verification
                // blocked the cards; otherwise this title simply had none.
                if (isVerificationCooldownActive()) {
                    return false;
                }

                appLogger.log("No Indeed job cards were found for search: " + searchUrl);

                return true;
            }


            processVisibleJobs(page, target);

            return true;

        } catch (Exception e) {

            appLogger.logError("Indeed search failed: " + searchUrl, e);

            return true;
        }
    }


    // ============================================================
    // PER-USER BROWSER CONTEXT
    // ============================================================

    private BrowserContext getContextFor(IndeedUserTarget target) {

        BrowserContext existing = contextsByUser.get(target.name());

        if (existing != null) {
            return existing;
        }

        try {

            Path userDataDirectory = target.profileDir();

            Files.createDirectories(userDataDirectory);

            appLogger.log("Launching dedicated Brave browser for Indeed user: " + target.name());

            BrowserContext context = playwright.chromium().launchPersistentContext(userDataDirectory, new BrowserType.LaunchPersistentContextOptions().setExecutablePath(Paths.get(braveExecutablePath)).setHeadless(false).setViewportSize(1440, 900).setArgs(java.util.List.of("--disable-blink-features=AutomationControlled", "--disable-features=IsolateOrigins,site-per-process", "--no-default-browser-check", "--no-first-run", "--disable-popup-blocking")));

            context.addInitScript("Object.defineProperty(navigator, 'webdriver', {get: () => undefined});");

            contextsByUser.put(target.name(), context);

            appLogger.log("Indeed Brave browser started for user: " + target.name());

            return context;

        } catch (Exception e) {

            throw new IllegalStateException("Unable to launch Indeed browser for user " + target.name(), e);
        }
    }


    // ============================================================
    // GET / CREATE INDEED PAGE
    // ============================================================

    private Page getOrCreateIndeedPage(IndeedUserTarget target) {

        BrowserContext context = getContextFor(target);

        for (Page page : context.pages()) {

            try {

                if (!page.isClosed()) {

                    String url = page.url();

                    if (url != null && url.toLowerCase().contains("indeed")) {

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

            if (url != null) {

                String lowerUrl = url.toLowerCase();

                if (lowerUrl.contains("/account/login") || lowerUrl.contains("/auth") || lowerUrl.contains("login")) {

                    return true;
                }
            }

            Locator password = page.locator("input[type='password']");

            return password.count() > 0 && password.first().isVisible();

        } catch (Exception e) {

            appLogger.logError("Unable to check Indeed login state.", e);

            return false;
        }
    }


    // ============================================================
    // WAIT FOR MANUAL LOGIN
    // ============================================================

    private boolean waitForManualLogin(Page page) {

        try {

            for (int i = 0; i < manualTimeoutSeconds / 5; i++) {

                if (!isOnLoginPage(page) && !isVerificationRequired(page)) {

                    appLogger.log("Login detected. Resuming flow. URL: " + page.url());

                    return true;
                }

                page.waitForTimeout(5_000);
            }

            return false;

        } catch (Exception e) {

            appLogger.logError("Error while waiting for manual login.", e);

            return false;
        }
    }


    // ============================================================
    // MANUAL ALERT
    // ============================================================

    private void triggerManualAlert(String message) {

        java.awt.Toolkit.getDefaultToolkit().beep();

        try {

            Runtime.getRuntime().exec(new String[]{"osascript", "-e", "display notification \"" + message.replace("\"", "\\\"") + "\" with title " + "\"Indeed Auto Apply\" " + "sound name \"Glass\""});

        } catch (Exception ignored) {
        }
    }


    // ============================================================
    // WAIT FOR VERIFICATION
    // ============================================================

    private boolean waitForManualVerification(Page page) {

        triggerManualAlert("Indeed verification detected — " + "please solve it in the browser window.");

        try {

            for (int i = 0; i < manualTimeoutSeconds / 5; i++) {

                if (!isVerificationRequired(page)) {

                    appLogger.log("Verification resolved by user. URL: " + page.url());

                    return true;
                }

                page.waitForTimeout(5_000);
            }

        } catch (Exception e) {

            appLogger.logError("Error while waiting for verification resolution.", e);
        }

        return false;
    }


    // ============================================================
    // VERIFICATION DETECTION
    // ============================================================

    private boolean isVerificationRequired(Page page) {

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

            Locator turnstile = page.locator("iframe[src*='challenges.cloudflare.com'], " + "iframe[src*='turnstile'], " + ".cf-turnstile, " + "#cf-challenge-running");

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

            return text.contains("additional verification required") || text.contains("verify you are human") || text.contains("security verification");

        } catch (Exception e) {

            appLogger.logError("Unable to check Indeed verification state.", e);

            return false;
        }
    }


    // ============================================================
    // VERIFICATION COOLDOWN
    // ============================================================

    private void activateVerificationCooldown() {

        verificationBlockedUntil = System.currentTimeMillis() + verificationCooldownMinutes * 60_000L;

        appLogger.log("Indeed automation paused for " + verificationCooldownMinutes + " minutes because verification was detected.");
    }

    private boolean isVerificationCooldownActive() {

        return System.currentTimeMillis() < verificationBlockedUntil;
    }

    private void logVerificationCooldown() {

        long remainingMillis = verificationBlockedUntil - System.currentTimeMillis();

        long remainingMinutes = Math.max(1, (remainingMillis + 59_999) / 60_000);

        appLogger.log("Indeed automation is currently paused.");

        appLogger.log("Verification cooldown remaining: " + remainingMinutes + " minute(s).");
    }


    // ============================================================
    // WAIT FOR JOB CARDS
    // ============================================================

    private boolean waitForJobCards(Page page) {

        Locator cards = page.locator("a.jcs-JobTitle");

        try {

            cards.first().waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE).setTimeout(30_000));

            appLogger.log("Indeed job cards loaded.");

            return true;

        } catch (Exception e) {

            if (isVerificationRequired(page)) {

                appLogger.log("Verification appeared while waiting for Indeed jobs.");

                if (waitForManualVerification(page)) {

                    cards.first().waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE).setTimeout(30_000));

                    appLogger.log("Indeed job cards loaded after verification.");

                    return true;
                }

                activateVerificationCooldown();

                return false;
            }

            appLogger.logError("Unable to load Indeed job cards.", e);

            return false;
        }
    }


    // ============================================================
    // PROCESS VISIBLE JOBS
    // ============================================================

    private void processVisibleJobs(Page page, IndeedUserTarget target) {

        Locator jobCards = page.locator("a.jcs-JobTitle");

        int totalJobs = jobCards.count();

        // Cap semantics (Story 14): the limit applies to THIS search, not to
        // the user's whole sweep — every target title gets its own full budget.
        int limit = Math.min(totalJobs, maxJobsPerRun);

        appLogger.log("Indeed jobs found: " + totalJobs);

        appLogger.log("Maximum jobs this search: " + limit);


        Set<String> jobIds = new LinkedHashSet<>();

        for (int i = 0; i < limit; i++) {

            try {

                Locator jobCard = jobCards.nth(i);

                String jobId = jobCard.getAttribute("data-jk");

                if (jobId != null && !jobId.isBlank()) {

                    jobIds.add(jobId.trim());
                }

            } catch (Exception e) {

                appLogger.log("Unable to read Indeed job card index " + i);
            }
        }


        appLogger.log("Unique Indeed jobs collected: " + jobIds.size());


        for (String jobId : jobIds) {

            if (isVerificationCooldownActive()) {

                appLogger.log("Stopping remaining Indeed jobs " + "because verification was detected.");

                break;
            }


            if (processedJobIds.contains(jobId)) {

                appLogger.log("Already processed Indeed job: " + jobId);

                continue;
            }


            if (jobExportService.isExported(target.exportFile(), "indeed:" + jobId)) {

                appLogger.log("Already exported Indeed job: " + jobId);

                continue;
            }


            try {

                boolean canContinue = processSingleJob(page, jobId, target);

                if (!canContinue) {
                    break;
                }

                processedJobIds.add(jobId);

            } catch (Exception e) {

                appLogger.logError("Indeed job failed: " + jobId, e);
            }
        }
    }


    // ============================================================
    // PROCESS SINGLE JOB
    // ============================================================

    private boolean processSingleJob(Page page, String jobId, IndeedUserTarget target) {

        appLogger.log("----------------------------------------");

        appLogger.log("Processing Indeed job: " + jobId);


        if (isVerificationRequired(page)) {

            activateVerificationCooldown();

            return false;
        }


        String jobUrl = "https://in.indeed.com/viewjob?jk=" + jobId;

        appLogger.log("Opening job: " + jobUrl);

        page.navigate(jobUrl);

        page.waitForLoadState(LoadState.DOMCONTENTLOADED);

        page.waitForTimeout(1_500);


        if (isVerificationRequired(page)) {

            appLogger.log("Indeed verification appeared after opening job " + jobId);

            activateVerificationCooldown();

            return false;
        }


        // ========================================================
        // JOB DESCRIPTION
        // ========================================================

        Locator description = page.locator("#jobDescriptionText");

        try {

            description.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE).setTimeout(20_000));

        } catch (Exception e) {

            if (isVerificationRequired(page)) {

                activateVerificationCooldown();

                return false;
            }

            appLogger.log("Job description not found. Skipping " + jobId);

            return true;
        }


        String jobDescription = description.innerText();

        if (jobDescription == null || jobDescription.isBlank()) {

            appLogger.log("Job description is empty. Skipping " + jobId);

            return true;
        }


        // ========================================================
        // JOB DETAILS (scrape record)
        // ========================================================

        IndeedJob job = extractJobDetails(page, jobId);

        logJobDetails(job);

        jobExportService.append(target.exportFile(), job);

        return true;
    }


    // ============================================================
    // EXTRACT JOB TITLE
    // ============================================================

    private String extractJobTitle(Page page) {

        String[] selectors = {

                "h1[data-testid='jobsearch-JobInfoHeader-title']",

                "h1.jobsearch-JobInfoHeader-title",

                "h1"};


        for (String selector : selectors) {

            try {

                Locator locator = page.locator(selector);

                if (locator.count() > 0 && locator.first().isVisible()) {

                    String title = locator.first().innerText();

                    if (title != null && !title.isBlank()) {

                        return title.trim();
                    }
                }

            } catch (Exception ignored) {
            }
        }

        return "Indeed Job";
    }


    // ============================================================
    // EXTRACT JOB DETAILS
    // ============================================================

    /*
     * Builds the full scrape record for the currently open job page.
     * company/location/salary are best-effort: Indeed markup varies and a
     * missing extra must degrade to null, never fail the job. Title comes
     * from extractJobTitle (defaults to "Indeed Job"), description from
     * #jobDescriptionText (already validated by the caller).
     */
    IndeedJob extractJobDetails(Page page, String jobId) {

        String company = firstLine(extractFirstVisibleText(page,
                "[data-testid='inlineHeader-companyName']",
                "[data-testid='companyName']",
                ".jobsearch-CompanyInfoProvider"));

        String location = firstLine(extractFirstVisibleText(page,
                "[data-testid='inlineHeader-companyLocation']",
                "[data-testid='locationName']",
                ".jobsearch-JobInfoHeader-subtitle"));

        return new IndeedJob(
                "indeed:" + jobId,
                "indeed",
                company,
                extractJobTitle(page),
                location,
                "https://in.indeed.com/viewjob?jk=" + jobId,
                safeInnerText(page, "#jobDescriptionText"),
                extractSalary(page),
                null,
                LocalDateTime.now());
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
     * Container selectors like .jobsearch-CompanyInfoProvider also carry
     * ratings/review lines; the first line is the value we want.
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
    // EXTRACT SALARY
    // ============================================================

    /*
     * Indeed India rarely exposes a dedicated salary node; the value shows up
     * as one of several metadata snippets. Match any snippet that looks like
     * a salary ("₹1,20,000 a month", "$30 - $40 an hour", "12 LPA", ...).
     */
    private static final Pattern SALARY_TEXT_PATTERN = Pattern.compile(
            "(?i)(₹|\\$|£|€|rs\\.?\\s|lpa|lakh|lac|crore|"
                    + "per\\s+(month|year|annum|hour)|"
                    + "an?\\s+(month|year|week|day|hour)\\b|"
                    + "/\\s*(month|year|hr|hour|mo|yr))");


    private String extractSalary(Page page) {

        String[] selectors = {

                "[data-testid='salaryInfoAndJobType']",

                ".jobsearch-JobMetadataHeader-item",

                ".jobsearch-JobMetadataHeader-itemContent"
        };


        for (String selector : selectors) {

            try {

                Locator candidates = page.locator(selector);

                for (int i = 0; i < candidates.count(); i++) {

                    Locator candidate = candidates.nth(i);

                    if (!candidate.isVisible()) {
                        continue;
                    }

                    String text = candidate.innerText();

                    if (text == null) {
                        continue;
                    }

                    String trimmed = text.trim();

                    if (!trimmed.isBlank() && SALARY_TEXT_PATTERN.matcher(trimmed).find()) {
                        return trimmed;
                    }
                }

            } catch (Exception ignored) {
            }
        }

        return null;
    }


    // ============================================================
    // LOG JOB DETAILS
    // ============================================================

    private void logJobDetails(IndeedJob job) {

        appLogger.log("Scraped Indeed job: " + job.jobId());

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
    // CLEANUP
    // ============================================================

    @PreDestroy
    public void cleanup() {

        appLogger.log("Closing Indeed browsers...");


        for (Map.Entry<String, BrowserContext> entry : contextsByUser.entrySet()) {

            try {

                entry.getValue().close();

            } catch (Exception e) {

                appLogger.logError("Error closing Indeed BrowserContext for user: " + entry.getKey(), e);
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


        appLogger.log("Indeed browsers closed.");
    }
}
