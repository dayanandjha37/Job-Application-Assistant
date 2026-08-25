package com.naukri.updater.model;

import java.nio.file.Path;
import java.util.List;

/**
 * One user's scrape target, derived by JobhuntUserService from the
 * PWP_jobhunt users/ directory and that user's profile.json.
 *
 * @param name        users/ directory name (dayanand, piyush, ...)
 * @param searchUrls  one derived Indeed search URL per target_titles entry
 *                    (Story 14: every run sweeps all of them), each carrying
 *                    the same location/freshness/experience filters
 * @param profileDir  dedicated Brave profile dir — an isolated cookie jar, never
 *                    the normal Brave Default profile
 * @param exportFile  per-user JSONL the scraped jobs are appended to
 * @param primary     the machine owner's profile: keeps the existing warm session
 *                    and the manual-login wait when that session expires
 */
public record IndeedUserTarget(
        String name,
        List<String> searchUrls,
        Path profileDir,
        Path exportFile,
        boolean primary) {
}
