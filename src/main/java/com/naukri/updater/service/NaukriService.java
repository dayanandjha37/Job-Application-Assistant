package com.naukri.updater.service;

import com.microsoft.playwright.*;
import com.microsoft.playwright.options.WaitUntilState;
import com.microsoft.playwright.options.WaitForSelectorState;
import com.naukri.updater.util.AppLogger;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.nio.file.Paths;

@Service
@RequiredArgsConstructor
public class NaukriService {

    private final AppLogger appLogger;

    @Value("${brave.executable.path}")
    private String braveExecutablePath;

    @Value("${brave.user.data.dir}")
    private String braveUserDataDir;

    @Value("${resume.file.path}")
    private String resumeFilePath;

    @Value("${naukri.profile.url}")
    private String profileUrl;

    @Value("${naukri.manual.timeout.seconds:300}")
    private int manualTimeoutSeconds;

    private Playwright playwright;
    private BrowserContext context;

    @PostConstruct
    public void init() {
        try {
            Path executable = Paths.get(braveExecutablePath);
            Path userDataDir = Paths.get(braveUserDataDir);

            if (!java.nio.file.Files.exists(executable)) {
                throw new IllegalStateException("Brave executable not found at: " + braveExecutablePath);
            }
            if (!java.nio.file.Files.isDirectory(userDataDir)) {
                throw new IllegalStateException("Brave user data dir not found at: " + braveUserDataDir);
            }
            if (!java.nio.file.Files.exists(Paths.get(resumeFilePath))) {
                throw new IllegalStateException("Resume file not found at: " + resumeFilePath);
            }

            appLogger.log("Launching Brave browser with persistent context...");
            playwright = Playwright.create();

            context = playwright.chromium().launchPersistentContext(userDataDir, new BrowserType.LaunchPersistentContextOptions().setExecutablePath(executable).setHeadless(false) // Set to false to see what's happening and handle CAPTCHAs
            );

            appLogger.log("Browser context launched successfully.");
        } catch (Exception e) {
            appLogger.logError("Failed to initialize browser context", e);
            throw e;
        }
    }

    public void uploadResume() {
        Page page = null;
        try {
            appLogger.log("Starting resume upload process...");
            page = context.newPage();

            // Navigate to the profile update section of Naukri
            page.navigate(profileUrl, new Page.NavigateOptions().setWaitUntil(WaitUntilState.DOMCONTENTLOADED));

            appLogger.log("Navigated to profile page: " + page.url());

            // CAPTCHA Detection
            if (detectCaptcha(page)) {
                appLogger.log("CAPTCHA detected! System alert triggered. Please solve manually.");
                triggerCaptchaAlert("Naukri CAPTCHA detected — please solve it in the browser window.");
                // Wait for the user to solve the captcha and the page to transition
                // We poll until the captcha is gone or a timeout occurs
                waitForCaptchaResolution(page);
            }

            // If the session expired, Naukri redirects to the login page. Detect that
            // and wait for a manual login before continuing — the persistent profile
            // only stays logged in if the user has authenticated in this Brave profile
            // at least once.
            if (isOnLoginPage(page)) {
                appLogger.log("Not logged in — redirected to " + page.url() + ". Please log in manually in the open browser window.");
                triggerCaptchaAlert("Naukri session expired — please log in in the browser window.");
                waitForLoginResolution(page);
                // After a manual login Naukri lands the user on /mnjuser/homepage, not the
                // profile page. Re-navigate to the profile URL so the upload flow below
                // runs against the right page.
                appLogger.log("Re-navigating to profile page after login...");
                page.navigate(profileUrl, new Page.NavigateOptions().setWaitUntil(WaitUntilState.DOMCONTENTLOADED));
            }

            // A CAPTCHA can also appear on the post-login/profile page — re-check after
            // any navigation and wait for resolution before touching the page further.
            if (detectCaptcha(page)) {
                appLogger.log("CAPTCHA detected on profile page! Please solve manually.");
                triggerCaptchaAlert("Naukri CAPTCHA detected on profile page — please solve it.");
                waitForCaptchaResolution(page);
            }

            // 1. Click the "Update resume" button on the profile page to reveal
            // the file-upload control. The resume <input type="file"> only appears
            // after this click — on the homepage/profile it is not pre-attached.

            Locator updateResumeBtn = page.locator("input[type='button'][value='Update resume']");
            try {
                updateResumeBtn.first().click(new Locator.ClickOptions().setTimeout(15000));
                appLogger.log("Clicked 'Update resume' button.");
            } catch (PlaywrightException e) {
                appLogger.log("Could not click 'Update resume' button (it may already be open " + "or the UI changed). URL: " + page.url());
            }

            // 2. Locate the now-revealed file input. Wait briefly for it to attach.
//            Locator fileInput = page.locator("input[type='file']");
            Locator fileInput = page.locator("#attachCV");

            fileInput.setInputFiles(Paths.get(resumeFilePath));
            try {
                fileInput.first().waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED).setTimeout(15000));
            } catch (PlaywrightException e) {
                appLogger.log("Resume upload input not found on page after waiting. " + "The UI might have changed or login may still be pending. URL: " + page.url());
                return;
            }

            appLogger.log("Found upload input. Uploading file: " + resumeFilePath);
            fileInput.setInputFiles(Paths.get(resumeFilePath));

            // 2. Wait for the upload to process. Naukri updates the resume in place and
            // surfaces a toast/inline confirmation; wait for the success marker, falling
            // back to a fixed wait so verification sees the settled DOM, not the mid-upload state.
            boolean uploadConfirmed = waitForUploadConfirmation(page);
            if (!uploadConfirmed) {
                page.waitForTimeout(5000);
            }

            // 3. Verify upload
            if (verifyUpload(page)) {
                appLogger.log("Resume successfully updated on Naukri.");
            } else {
                appLogger.log("Resume upload verification failed.");
            }

        } catch (Exception e) {
            appLogger.logError("An error occurred during resume upload", e);
        } finally {
            if (page != null) {
                page.close();
            }
        }
    }

    private boolean detectCaptcha(Page page) {
        try {
            // Detect common CAPTCHA indicators on Naukri.
            // Guard each locator with count()>0 so isVisible() never throws on an
            // empty match.
            return isVisibleSafe(page, "text=Verify you are human") || isVisibleSafe(page, "iframe[src*='captcha']") || isVisibleSafe(page, ".captcha-container");
        } catch (Exception e) {
            appLogger.logError("Error while detecting captcha", e);
            return false;
        }
    }

    private boolean isVisibleSafe(Page page, String selector) {
        Locator locator = page.locator(selector);
        return locator.count() > 0 && locator.first().isVisible();
    }

    private void triggerCaptchaAlert() {
        triggerCaptchaAlert("Naukri requires manual attention — please check the browser window.");
    }

    private void triggerCaptchaAlert(String message) {
        // Audible alert + a desktop notification so the user notices even if the
        // browser window is in the background.
        java.awt.Toolkit.getDefaultToolkit().beep();
        try {
            Runtime.getRuntime().exec(new String[]{"osascript", "-e", "display notification \"" + message.replace("\"", "\\\"") + "\" " + "with title \"Naukri Resume Updater\" sound name \"Glass\""});
        } catch (Exception e) {
            // Notification is best-effort; the beep already fired.
        }
    }

    private void waitForCaptchaResolution(Page page) {
        try {
            // Poll every 5 seconds for the configured manual timeout
            for (int i = 0; i < manualTimeoutSeconds / 5; i++) {
                if (!detectCaptcha(page)) {
                    appLogger.log("CAPTCHA resolved by user.");
                    return;
                }
                page.waitForTimeout(5000);
            }
            appLogger.log("Timed out waiting for CAPTCHA resolution.");
        } catch (Exception e) {
            appLogger.logError("Error while waiting for captcha resolution", e);
        }
    }

    private boolean isOnLoginPage(Page page) {
        try {
            String url = page.url();
            return url.contains("/nlogin/login") || url.contains("/login") || isVisibleSafe(page, "input[type='password']");
        } catch (Exception e) {
            appLogger.logError("Error while detecting login page", e);
            return false;
        }
    }

    private void waitForLoginResolution(Page page) {
        try {
            // Poll until the user logs in and is redirected off the login page.
            for (int i = 0; i < manualTimeoutSeconds / 5; i++) {
                if (!isOnLoginPage(page)) {
                    appLogger.log("Login completed. Resuming upload flow. URL: " + page.url());
                    return;
                }
                page.waitForTimeout(5000);
            }
            appLogger.log("Timed out waiting for manual login.");
        } catch (Exception e) {
            appLogger.logError("Error while waiting for login resolution", e);
        }
    }

    private boolean verifyUpload(Page page) {
        try {
            // Verification logic: the most reliable signal is that the uploaded file
            // name is now reflected on the profile. We also accept the explicit
            // success toasts/messages Naukri renders after a successful update.
            String content = page.content();
            String uploadedName = Paths.get(resumeFilePath).getFileName().toString();

            if (content.contains(uploadedName)) {
                appLogger.log("Verification: uploaded file name '" + uploadedName + "' is present on the page.");
                return true;
            }
            if (content.contains("Resume updated") || content.contains("Successfully uploaded") || content.contains("has been updated") || content.contains("Resume uploaded")) {
                appLogger.log("Verification: success message detected on the page.");
                return true;
            }
            appLogger.log("Verification: no upload confirmation found on the page. URL: " + page.url());
            return false;
        } catch (Exception e) {
            appLogger.logError("Error while verifying upload", e);
            return false;
        }
    }

    /**
     * Waits for an inline/toast confirmation that the resume upload has been accepted.
     * Returns {@code true} if a confirmation was detected within the window, {@code false}
     * if it timed out (in which case the caller falls back to a fixed wait).
     */
    private boolean waitForUploadConfirmation(Page page) {
        try {
            String uploadedName = Paths.get(resumeFilePath).getFileName().toString();
            Locator confirmation = page.locator("text=/" + java.util.regex.Pattern.quote(uploadedName) + "|Resume updated|Successfully uploaded|has been updated|Resume uploaded/i");
            confirmation.first().waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE).setTimeout(20000));
            appLogger.log("Upload confirmation detected on the page.");
            return true;
        } catch (Exception e) {
            appLogger.log("No explicit upload confirmation within the wait window; will verify via page content.");
            return false;
        }
    }

    public Page createPage() {
        if (context == null) {
            throw new IllegalStateException("Browser context not initialized");
        }
        return context.newPage();
    }

    @PreDestroy
    public void cleanup() {
        if (context != null) {
            context.close();
        }
        if (playwright != null) {
            playwright.close();
        }
        appLogger.log("Browser resources cleaned up.");
    }
}
