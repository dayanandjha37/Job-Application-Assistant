package com.naukri.updater.service;

import com.microsoft.playwright.*;
import com.microsoft.playwright.options.LoadState;
import com.microsoft.playwright.options.WaitForSelectorState;
import com.naukri.updater.util.AppLogger;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
@RequiredArgsConstructor
public class IndeedService {

    private final AppLogger appLogger;

    // ============================================================
    // CONFIGURATION
    // ============================================================

    @Value("${brave.executable.path}")
    private String braveExecutablePath;

    @Value("${indeed.brave.user.data.dir}")
    private String indeedUserDataDir;

    @Value("${indeed.profile.url:https://in.indeed.com/}")
    private String indeedHomeUrl;

    /*
     * The landing page (indeed.profile.url) is a marketing page with NO job
     * cards. Job cards (a.jcs-JobTitle) only appear on a search-results page,
     * so automation must navigate here. Defaults to a location results page
     * that is known to render job cards.
     */
    @Value("${indeed.jobs.url:https://in.indeed.com}")
    private String indeedJobsUrl;

    @Value("${indeed.cv.api.url:http://localhost:8080/api/resume/generate}")
    private String cvApiUrl;

    @Value("${indeed.phone.number}")
    private String phoneNumber;

    @Value("${indeed.max.jobs.per.run:10}")
    private int maxJobsPerRun;

    @Value("${indeed.auto.continue:true}")
    private boolean autoContinue;

    @Value("${indeed.verification.cooldown.minutes:60}")
    private long verificationCooldownMinutes;

    @Value("${indeed.manual.timeout.seconds:300}")
    private int manualTimeoutSeconds;

    /*
     * Directory ResumeTransformer writes generated PDFs into (see
     * resume.output.dir in ResumeTransformer). The applier triggers the
     * /api/resume/generate endpoint and then picks up the newest PDF that
     * appears here.
     */
    @Value("${indeed.resume.output.dir:../generated-resumes}")
    private String resumeOutputDir;

    @Value("${indeed.resume.generation.timeout.ms:120000}")
    private long resumeGenerationTimeoutMs;


    // ============================================================
    // PLAYWRIGHT
    // ============================================================

    private Playwright playwright;
    private BrowserContext context;


    // ============================================================
    // PROCESS STATE
    // ============================================================

    private final AtomicBoolean processing = new AtomicBoolean(false);

    /*
     * JVM-memory duplicate protection.
     *
     * Later this should be moved to a database.
     */
    private final Set<String> processedJobIds = new LinkedHashSet<>();


    // ============================================================
    // VERIFICATION STATE
    // ============================================================

    private volatile long verificationBlockedUntil = 0L;


    // ============================================================
    // INITIALIZATION
    // ============================================================

    @PostConstruct
    public void init() {

        try {

            Path executable = Paths.get(braveExecutablePath);

            Path userDataDirectory = Paths.get(indeedUserDataDir);

            if (!Files.exists(executable)) {

                throw new IllegalStateException("Brave executable not found: " + braveExecutablePath);
            }

            Files.createDirectories(userDataDirectory);

            appLogger.log("Launching dedicated Brave browser for Indeed...");

            playwright = Playwright.create();

            /*
             * Launch a real Brave with a dedicated persistent profile.
             *
             * The automation-extension args below reduce (not eliminate) the
             * signals Google/Indeed use to block "Sign in with Google" inside
             * Playwright-driven browsers. Combined with a persistent profile
             * and a one-time manual login, Google OAuth works because the
             * session looks like a normal returning user.
             */
            context = playwright.chromium().launchPersistentContext(userDataDirectory,

                    new BrowserType.LaunchPersistentContextOptions()

                            .setExecutablePath(executable)

                            .setHeadless(false)

                            .setViewportSize(1440, 900)

                            .setArgs(java.util.List.of("--disable-blink-features=AutomationControlled", "--disable-features=IsolateOrigins,site-per-process", "--no-default-browser-check", "--no-first-run", "--disable-popup-blocking")));

            // Remove the webdriver flag Playwright injects, so Google/Indeed
            // are less likely to treat the session as a bot.
            context.addInitScript("Object.defineProperty(navigator, 'webdriver', {get: () => undefined});");

            appLogger.log("Indeed Brave browser started successfully.");

        } catch (Exception e) {

            appLogger.logError("Failed to initialize Indeed browser.", e);

            throw new RuntimeException("Unable to initialize Indeed browser", e);
        }
    }


    // ============================================================
    // MAIN PROCESS
    // ============================================================

    public void processJobs() {

        /*
         * If Cloudflare challenged us recently,
         * don't keep hitting Indeed.
         */
        if (isVerificationCooldownActive()) {

            logVerificationCooldown();

            return;
        }


        /*
         * Prevent scheduler/controller from running
         * simultaneously.
         */
        if (!processing.compareAndSet(false, true)) {

            appLogger.log("Indeed processing is already running. Skipping.");

            return;
        }


        try {

            appLogger.log("========================================");

            appLogger.log("Starting Indeed job processing...");

            Page page = getOrCreateIndeedPage();


            // ----------------------------------------------------
            // OPEN INDEED
            // ----------------------------------------------------

            appLogger.log("Opening Indeed: " + indeedJobsUrl);

            page.navigate(indeedJobsUrl);

            page.waitForLoadState(LoadState.DOMCONTENTLOADED);

            page.waitForTimeout(2_000);


            // ----------------------------------------------------
            // LOGIN / VERIFICATION CHECK
            // ----------------------------------------------------
            // A fresh profile (or an expired session) lands on the
            // login page. Google blocks OAuth inside automated
            // browsers, so we pause and let the user log in manually
            // once. After that the persistent profile stays logged in.
            // ----------------------------------------------------

            if (isVerificationRequired(page)) {

                appLogger.log("Indeed/Cloudflare verification detected on jobs page.");

                if (!waitForManualVerification(page)) {

                    // Still challenged after the manual timeout — back off so
                    // we don't hammer Indeed with an unsolvable challenge.
                    activateVerificationCooldown();

                    appLogger.log("Verification not resolved within timeout. Stopping this run.");

                    return;
                }

                appLogger.log("Verification resolved. Reloading Indeed jobs page.");

                page.navigate(indeedJobsUrl);

                page.waitForLoadState(LoadState.DOMCONTENTLOADED);

                page.waitForTimeout(2_000);
            }

            if (isOnLoginPage(page)) {

                appLogger.log("Indeed session is not authenticated.");

                triggerManualAlert("Indeed login required — please log in (Sign in with Google) in the open browser window.");

                if (!waitForManualLogin(page)) {

                    appLogger.log("Timed out waiting for Indeed login. Aborting run.");

                    return;
                }

                appLogger.log("Indeed login completed. Resuming automation.");

                page.navigate(indeedJobsUrl);

                page.waitForLoadState(LoadState.DOMCONTENTLOADED);

                page.waitForTimeout(1_500);
            }


            // ----------------------------------------------------
            // WAIT FOR JOBS
            // ----------------------------------------------------

            if (!waitForJobCards(page)) {

                appLogger.log("No Indeed job cards were found.");

                return;
            }


            // ----------------------------------------------------
            // PROCESS
            // ----------------------------------------------------

            processVisibleJobs(page);


        } catch (Exception e) {

            appLogger.logError("Indeed processing failed.", e);

        } finally {

            processing.set(false);

            appLogger.log("Indeed processing finished.");

            appLogger.log("========================================");
        }
    }


    // ============================================================
    // GET / CREATE PAGE
    // ============================================================

    private Page getOrCreateIndeedPage() {

        if (context == null) {

            throw new IllegalStateException("Indeed BrowserContext has not been initialized.");
        }

        for (Page page : context.pages()) {

            try {

                if (!page.isClosed()) {

                    String url = page.url();

                    if (url != null && url.contains("indeed")) {

                        return page;
                    }
                }

            } catch (Exception ignored) {
            }
        }

        return context.newPage();
    }


    // ============================================================
    // LOGIN DETECTION & HANDLING
    // ============================================================

    private boolean isOnLoginPage(Page page) {

        try {

            if (page == null || page.isClosed()) {

                return false;
            }

            String url = page.url();

            if (url != null) {

                String lowerUrl = url.toLowerCase();

                if (lowerUrl.contains("/account/login")

                        || lowerUrl.contains("/auth")

                        || lowerUrl.contains("login")) {

                    return true;
                }
            }

            // Visible password field is a strong login signal regardless of URL.
            Locator password = page.locator("input[type='password']");

            return password.count() > 0 && password.first().isVisible();

        } catch (Exception e) {

            appLogger.logError("Unable to check Indeed login state.", e);

            return false;
        }
    }

    /*
     * Blocks until the user finishes logging in manually (Google OAuth or
     * email/password) and is redirected off the login page. Returns false on
     * timeout.
     */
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

    private void triggerManualAlert(String message) {

        java.awt.Toolkit.getDefaultToolkit().beep();

        try {

            Runtime.getRuntime().exec(new String[]{"osascript", "-e",

                    "display notification \"" + message.replace("\"", "\\\"") + "\" "

                            + "with title \"Indeed Auto Apply\" sound name \"Glass\""});

        } catch (Exception e) {

            // Notification is best-effort; the beep already fired.
        }
    }


    // ============================================================
    // MANUAL VERIFICATION RESOLUTION
    // ============================================================

    /*
     * Cloudflare/captcha challenges can't be solved programmatically. When one
     * appears, alert the user and poll until they solve it in the open browser
     * window (the persistent profile lets the cleared challenge stick). Returns
     * true once the challenge is gone, false on timeout.
     */
    private boolean waitForManualVerification(Page page) {

        triggerManualAlert("Indeed verification (Cloudflare/captcha) detected — please solve it in the browser window.");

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


            // ----------------------------------------------------
            // URL CHECK
            // ----------------------------------------------------

            String url = page.url();

            if (url != null) {

                String lowerUrl = url.toLowerCase();

                // Match actual challenge/captcha URL paths, not the substring
                // "challenge" appearing anywhere (e.g. a query param).
                if (lowerUrl.contains("/challenge")

                        || lowerUrl.contains("turnstile.")

                        || lowerUrl.contains("captcha")) {

                    return true;
                }
            }


            // ----------------------------------------------------
            // CLOUDFLARE WIDGET / CAPTCHA ELEMENT CHECK
            // ----------------------------------------------------
            // The Turnstile iframe is the real challenge widget. Checking for
            // the bare word "cloudflare" in body text false-positives because
            // Indeed's footer references Cloudflare on every normal page.
            // ----------------------------------------------------

            Locator turnstile = page.locator("iframe[src*='challenges.cloudflare.com'], "

                    + "iframe[src*='turnstile'], .cf-turnstile, #cf-challenge-running");

            if (turnstile.count() > 0) {

                return true;
            }


            // ----------------------------------------------------
            // PAGE TEXT CHECK
            // ----------------------------------------------------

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

            appLogger.logError("Unable to check Indeed verification state.", e);

            return false;
        }
    }


    // ============================================================
    // VERIFICATION COOLDOWN
    // ============================================================

    private void activateVerificationCooldown() {

        verificationBlockedUntil = System.currentTimeMillis() + verificationCooldownMinutes * 60_000L;

        appLogger.log("Indeed automation paused for " + verificationCooldownMinutes + " minutes because verification " + "was detected.");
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

            cards.first().waitFor(

                    new Locator.WaitForOptions()

                            .setState(WaitForSelectorState.VISIBLE)

                            .setTimeout(30_000));

            appLogger.log("Indeed job cards loaded.");

            return true;

        } catch (Exception e) {

            if (isVerificationRequired(page)) {

                appLogger.log("Verification appeared while waiting " + "for Indeed jobs.");

                if (waitForManualVerification(page)) {

                    // Retry the wait once after the user clears the challenge.
                    cards.first().waitFor(

                            new Locator.WaitForOptions()

                                    .setState(WaitForSelectorState.VISIBLE)

                                    .setTimeout(30_000));

                    appLogger.log("Indeed job cards loaded after verification.");

                    return true;
                }

                activateVerificationCooldown();

                appLogger.log("Verification not resolved while waiting for jobs.");

                return false;
            }

            appLogger.logError("Unable to load Indeed job cards.", e);

            return false;
        }
    }


    // ============================================================
    // PROCESS VISIBLE JOBS
    // ============================================================

    private void processVisibleJobs(Page page) {

        Locator jobCards = page.locator("a.jcs-JobTitle");

        int totalJobs = jobCards.count();

        int limit = Math.min(totalJobs, maxJobsPerRun);

        appLogger.log("Indeed jobs found: " + totalJobs);

        appLogger.log("Maximum jobs this run: " + limit);


        // --------------------------------------------------------
        // COLLECT JOB IDs FIRST
        // --------------------------------------------------------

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


        // --------------------------------------------------------
        // PROCESS EACH JOB
        // --------------------------------------------------------

        for (String jobId : jobIds) {


            // ----------------------------------------------------
            // STOP IF VERIFICATION WAS DETECTED
            // ----------------------------------------------------

            if (isVerificationCooldownActive()) {

                appLogger.log("Stopping remaining Indeed jobs " + "because verification was detected.");

                break;
            }


            // ----------------------------------------------------
            // DUPLICATE CHECK
            // ----------------------------------------------------

            if (processedJobIds.contains(jobId)) {

                appLogger.log("Already processed Indeed job: " + jobId);

                continue;
            }


            try {

                boolean canContinue = processSingleJob(page, jobId);

                /*
                 * false means we should stop the whole run,
                 * normally because verification appeared.
                 */
                if (!canContinue) {

                    break;
                }


                /*
                 * Only mark after successful processing.
                 */
                processedJobIds.add(jobId);


            } catch (Exception e) {

                appLogger.logError("Indeed job failed: " + jobId, e);
            }
        }
    }


    // ============================================================
    // PROCESS SINGLE JOB
    // ============================================================

    private boolean processSingleJob(Page page, String jobId) {

        appLogger.log("----------------------------------------");

        appLogger.log("Processing Indeed job: " + jobId);


        // --------------------------------------------------------
        // PRE-CHECK
        // --------------------------------------------------------

        if (isVerificationRequired(page)) {

            activateVerificationCooldown();

            return false;
        }


        // --------------------------------------------------------
        // OPEN JOB
        // --------------------------------------------------------

        String jobUrl = "https://in.indeed.com/viewjob?jk=" + jobId;

        appLogger.log("Opening job: " + jobUrl);

        page.navigate(jobUrl);

        page.waitForLoadState(LoadState.DOMCONTENTLOADED);

        page.waitForTimeout(1_500);


        // --------------------------------------------------------
        // VERIFICATION CHECK
        // --------------------------------------------------------

        if (isVerificationRequired(page)) {

            appLogger.log("Indeed verification appeared " + "after opening job " + jobId);

            activateVerificationCooldown();

            return false;
        }


        // --------------------------------------------------------
        // JOB DESCRIPTION
        // --------------------------------------------------------

        Locator description = page.locator("#jobDescriptionText");

        try {

            description.waitFor(

                    new Locator.WaitForOptions()

                            .setState(WaitForSelectorState.VISIBLE)

                            .setTimeout(20_000));

        } catch (Exception e) {

            if (isVerificationRequired(page)) {

                activateVerificationCooldown();

                return false;
            }

            appLogger.log("Job description not found. " + "Skipping " + jobId);

            return true;
        }


        String jobDescription = description.innerText();

        if (jobDescription == null || jobDescription.isBlank()) {

            appLogger.log("Job description is empty. " + "Skipping " + jobId);

            return true;
        }


        // --------------------------------------------------------
        // JOB TITLE
        // --------------------------------------------------------

        String jobTitle = extractJobTitle(page);

        appLogger.log("Job title: " + jobTitle);


        // --------------------------------------------------------
        // APPLY WITH INDEED BUTTON
        // --------------------------------------------------------

        Locator applyButtons = page.locator("#indeedApplyButton, " + "[data-testid='indeedApplyButton-test']");

        Locator applyButton;

        try {

            applyButton = applyButtons.first();

            applyButton.waitFor(

                    new Locator.WaitForOptions()

                            .setState(WaitForSelectorState.VISIBLE)

                            .setTimeout(10_000));

        } catch (Exception e) {

            if (isVerificationRequired(page)) {

                activateVerificationCooldown();

                return false;
            }

            appLogger.log("Apply with Indeed is not available. " + "Skipping " + jobId);

            return true;
        }


        // --------------------------------------------------------
        // GENERATE CUSTOMIZED RESUME
        // --------------------------------------------------------

        Path resumePath = generateResume(jobDescription, jobId, jobTitle);

        if (resumePath == null) {

            appLogger.log("Resume generation failed. " + "Skipping job.");

            return true;
        }


        if (!Files.exists(resumePath)) {

            appLogger.log("Generated resume file does not exist: " + resumePath);

            return true;
        }


        // --------------------------------------------------------
        // FINAL VERIFICATION CHECK BEFORE APPLY
        // --------------------------------------------------------

        if (isVerificationRequired(page)) {

            activateVerificationCooldown();

            return false;
        }


        // --------------------------------------------------------
        // APPLY
        // --------------------------------------------------------

        ApplyResult result = applyToJob(page, applyButton, resumePath);


        if (result == ApplyResult.VERIFICATION_REQUIRED) {

            activateVerificationCooldown();

            return false;
        }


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
    // GENERATE RESUME
    // ============================================================

    private Path generateResume(String jobDescription, String jobId, String jobTitle) {

        try {

            appLogger.log("Generating customized resume...");


            // ----------------------------------------------------
            // REMEMBER EXISTING FILES
            // ----------------------------------------------------
            // The ResumeTransformer writes a new resume-<timestamp>.pdf
            // into the configured output dir. We snapshot the files that
            // exist BEFORE the call so we can detect the freshly written
            // one without relying on the HTTP response body (the API
            // returns a status string, not the PDF bytes).
            // ----------------------------------------------------

            Path outputDirectory = Paths.get(resumeOutputDir);

            Files.createDirectories(outputDirectory);

            java.util.Set<String> before = new java.util.HashSet<>();

            for (Path existing : Files.list(outputDirectory).toArray(Path[]::new)) {

                before.add(existing.toAbsolutePath().toString());
            }


            // ----------------------------------------------------
            // TRIGGER RESUME API
            // ----------------------------------------------------

            URI baseUri = URI.create(cvApiUrl);

            RestClient restClient = RestClient.create();

            String response = restClient.post()

                    .uri(uriBuilder -> {

                        uriBuilder.scheme(baseUri.getScheme())

                                .host(baseUri.getHost());

                        if (baseUri.getPort() != -1) {

                            uriBuilder.port(baseUri.getPort());
                        }

                        return uriBuilder

                                .path(baseUri.getPath())

                                .queryParam("phoneNumber", phoneNumber)

                                .queryParam("description", jobDescription)

                                .build();
                    })

                    .retrieve()

                    .body(String.class);

            appLogger.log("Resume API response: " + response);


            // ----------------------------------------------------
            // WAIT FOR THE NEW PDF TO APPEAR
            // ----------------------------------------------------

            Path generated = waitForNewResume(outputDirectory, before);

            if (generated == null) {

                appLogger.log("Resume API did not produce a PDF within the timeout.");

                return null;
            }


            // ----------------------------------------------------
            // RENAME TO A STABLE, IDENTIFIABLE NAME
            // ----------------------------------------------------

            String safeTitle = sanitizeFileName(jobTitle);

            Path renamed = outputDirectory.resolve("dayanand_jha_" + safeTitle + ".pdf");

            // If a previous file with the same name exists (re-run of the
            // same job), replace it.
            Files.deleteIfExists(renamed);

            Files.move(generated, renamed);

            Path absolutePath = renamed.toAbsolutePath().normalize();

            appLogger.log("Customized resume generated: " + absolutePath);

            return absolutePath;


        } catch (Exception e) {

            appLogger.logError("Resume generation failed.", e);

            return null;
        }
    }

    /*
     * Polls the output directory until a PDF that did not exist in `before`
     * appears, or the generation timeout elapses.
     */
    private Path waitForNewResume(Path outputDirectory, java.util.Set<String> before) {

        long deadline = System.currentTimeMillis() + resumeGenerationTimeoutMs;

        try {

            while (System.currentTimeMillis() < deadline) {

                for (Path candidate : Files.list(outputDirectory).toArray(Path[]::new)) {

                    String abs = candidate.toAbsolutePath().toString();

                    if (!before.contains(abs) && abs.endsWith(".pdf")) {

                        return candidate;
                    }
                }

                Thread.sleep(2_000);
            }

        } catch (Exception e) {

            appLogger.logError("Error while waiting for generated resume.", e);
        }

        return null;
    }


    // ============================================================
    // SANITIZE FILE NAME
    // ============================================================

    private String sanitizeFileName(String value) {

        if (value == null || value.isBlank()) {

            return "Indeed_Job";
        }


        String sanitized = value.replaceAll("[^a-zA-Z0-9-_]", "_")

                .replaceAll("_+", "_");


        if (sanitized.length() > 60) {

            sanitized = sanitized.substring(0, 60);
        }


        return sanitized;
    }


    // ============================================================
    // APPLY TO JOB
    // ============================================================

    private ApplyResult applyToJob(Page jobPage, Locator applyButton, Path resumePath) {

        Page applyPage = null;


        try {

            // ----------------------------------------------------
            // VERIFICATION CHECK
            // ----------------------------------------------------

            if (isVerificationRequired(jobPage)) {

                return ApplyResult.VERIFICATION_REQUIRED;
            }


            appLogger.log("Clicking Apply with Indeed...");


            // ----------------------------------------------------
            // CAPTURE NEW TAB
            // ----------------------------------------------------

            applyPage = jobPage.waitForPopup(

                    () -> applyButton.click(

                            new Locator.ClickOptions()

                                    .setTimeout(15_000)));

            applyPage.waitForLoadState(LoadState.DOMCONTENTLOADED);


            appLogger.log("Indeed Smart Apply opened: " + applyPage.url());


            applyPage.waitForTimeout(1_500);


            // ----------------------------------------------------
            // SMART APPLY MAY REQUIRE LOGIN TOO
            // ----------------------------------------------------
            // The apply flow can bounce to a sign-in screen even if
            // the search session was logged in. Pause for manual
            // sign-in if that happens.
            // ----------------------------------------------------

            if (isOnLoginPage(applyPage)) {

                appLogger.log("Smart Apply requires sign-in. " + "Please complete it in the browser window.");

                triggerManualAlert("Indeed Smart Apply sign-in required — please log in in the browser window.");

                waitForManualLogin(applyPage);

                applyPage.waitForLoadState(LoadState.DOMCONTENTLOADED);

                applyPage.waitForTimeout(1_500);
            }


            // ----------------------------------------------------
            // VERIFICATION CHECK IN APPLY TAB
            // ----------------------------------------------------

            if (isVerificationRequired(applyPage)) {

                appLogger.log("Verification detected in " + "Indeed Smart Apply.");

                return ApplyResult.VERIFICATION_REQUIRED;
            }


            // ----------------------------------------------------
            // RESUME STEP
            // ----------------------------------------------------

            ApplyResult result = handleResumeStep(applyPage, resumePath);


            return result;


        } catch (PlaywrightException e) {

            appLogger.logError("Unable to open Indeed Smart Apply.", e);

            return ApplyResult.FAILED;

        } catch (Exception e) {

            appLogger.logError("Indeed application failed.", e);

            return ApplyResult.FAILED;
        }
    }


    // ============================================================
    // SMART APPLY - RESUME STEP
    // ============================================================

    private ApplyResult handleResumeStep(Page applyPage, Path resumePath) {

        try {

            // ----------------------------------------------------
            // VERIFICATION CHECK
            // ----------------------------------------------------

            if (isVerificationRequired(applyPage)) {

                return ApplyResult.VERIFICATION_REQUIRED;
            }


            appLogger.log("Waiting for Indeed resume selection page...");


            // ----------------------------------------------------
            // RESUME FILE INPUT
            // ----------------------------------------------------

            Locator fileInput = applyPage.locator("[data-testid='resume-selection-file-resume-radio-card-file-input']");


            try {

                fileInput.waitFor(

                        new Locator.WaitForOptions()

                                .setState(WaitForSelectorState.ATTACHED)

                                .setTimeout(30_000));

            } catch (Exception e) {

                if (isVerificationRequired(applyPage)) {

                    return ApplyResult.VERIFICATION_REQUIRED;
                }

                appLogger.logError("Resume upload control was not found.", e);

                return ApplyResult.FAILED;
            }


            // ----------------------------------------------------
            // UPLOAD CUSTOMIZED RESUME
            // ----------------------------------------------------

            appLogger.log("Uploading customized resume...");


            fileInput.setInputFiles(resumePath);


            appLogger.log("Resume uploaded: " + resumePath);


            // ----------------------------------------------------
            // WAIT FOR PDF PREVIEW
            // ----------------------------------------------------

            Locator resumePreview = applyPage.locator("[data-testid='resume-selection-file-resume-pdf-preview']");


            try {

                resumePreview.waitFor(

                        new Locator.WaitForOptions()

                                .setState(WaitForSelectorState.VISIBLE)

                                .setTimeout(30_000));

            } catch (Exception e) {

                if (isVerificationRequired(applyPage)) {

                    return ApplyResult.VERIFICATION_REQUIRED;
                }

                appLogger.logError("Indeed did not show the resume preview.", e);

                return ApplyResult.FAILED;
            }


            appLogger.log("Indeed successfully processed the resume.");


            // ----------------------------------------------------
            // AUTO CONTINUE CONFIG
            // ----------------------------------------------------

            if (!autoContinue) {

                appLogger.log("Indeed auto-continue is disabled.");

                return ApplyResult.MANUAL_ACTION_REQUIRED;
            }


            // ----------------------------------------------------
            // VERIFICATION BEFORE CONTINUE
            // ----------------------------------------------------

            if (isVerificationRequired(applyPage)) {

                return ApplyResult.VERIFICATION_REQUIRED;
            }


            // ----------------------------------------------------
            // CONTINUE BUTTON
            // ----------------------------------------------------

            Locator continueButton = applyPage.locator("[data-testid='continue-button']");


            continueButton.waitFor(

                    new Locator.WaitForOptions()

                            .setState(WaitForSelectorState.VISIBLE)

                            .setTimeout(20_000));


            if (!continueButton.isEnabled()) {

                appLogger.log("Indeed Continue button is disabled.");

                return ApplyResult.MANUAL_ACTION_REQUIRED;
            }


            continueButton.click();


            appLogger.log("Clicked Continue after resume selection.");


            // ----------------------------------------------------
            // WAIT FOR NEXT SCREEN
            // ----------------------------------------------------

            applyPage.waitForTimeout(2_000);


            // ----------------------------------------------------
            // CHECK VERIFICATION AGAIN
            // ----------------------------------------------------

            if (isVerificationRequired(applyPage)) {

                return ApplyResult.VERIFICATION_REQUIRED;
            }


            appLogger.log("Resume step completed.");


            appLogger.log("Current Smart Apply URL: " + applyPage.url());


            appLogger.log("Current Smart Apply title: " + applyPage.title());


            /*
             * STOP HERE.
             *
             * We currently have confirmed selectors for:
             *
             * 1. Apply with Indeed
             * 2. New Smart Apply tab
             * 3. Resume upload
             * 4. Resume PDF preview
             * 5. Continue
             *
             * We do NOT blindly click through subsequent
             * employer questions or final Submit.
             */

            appLogger.log("Reached the next Indeed application step. " + "Further action requires the mapped " + "application screen.");


            return ApplyResult.MANUAL_ACTION_REQUIRED;


        } catch (Exception e) {

            if (isVerificationRequired(applyPage)) {

                return ApplyResult.VERIFICATION_REQUIRED;
            }


            appLogger.logError("Indeed resume application step failed.", e);


            return ApplyResult.FAILED;
        }
    }


    // ============================================================
    // RESULT
    // ============================================================

    private enum ApplyResult {

        SUCCESS,

        MANUAL_ACTION_REQUIRED,

        VERIFICATION_REQUIRED,

        FAILED
    }


    // ============================================================
    // CLEANUP
    // ============================================================

    @PreDestroy
    public void cleanup() {

        appLogger.log("Closing Indeed browser...");


        try {

            if (context != null) {

                context.close();
            }

        } catch (Exception e) {

            appLogger.logError("Error closing Indeed BrowserContext.", e);
        }


        try {

            if (playwright != null) {

                playwright.close();
            }

        } catch (Exception e) {

            appLogger.logError("Error closing Playwright.", e);
        }


        appLogger.log("Indeed browser closed.");
    }
}
