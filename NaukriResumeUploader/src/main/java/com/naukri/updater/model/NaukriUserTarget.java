package com.naukri.updater.model;

import java.nio.file.Path;
import java.util.List;

/**
 * One user's Naukri scrape target, derived by JobhuntUserService from the
 * same PWP_jobhunt users/ scan that feeds Indeed — profile.json is the only
 * control surface.
 *
 * @param name        users/ directory name (dayanand, piyush, ...)
 * @param searchUrls  one derived Naukri search URL per target_titles entry
 *                    (Story 14 semantics: every run sweeps all of them),
 *                    each carrying the same location/jobAge/experience
 *                    filters (Story 15 recipe)
 * @param profileDir  dedicated logged-out Brave profile dir — a sibling of
 *                    the Naukri-Scrape-Automation dir, never the normal
 *                    Brave Default profile or an Indeed profile. Nobody
 *                    logs in for Naukri scraping, so unlike Indeed there is
 *                    no warm primary session — the flag only drives scan
 *                    order and which dir is the configured base.
 * @param exportFile  per-user JSONL the scraped NaukriJobs are appended to:
 *                    &lt;exportDir&gt;/naukri/&lt;user&gt;.jsonl — the same
 *                    private data repo as Indeed's files, under a naukri/
 *                    subdir (Story 16 decision)
 * @param primary     the configured primary user (runs first); carries no
 *                    login semantics on Naukri
 */
public record NaukriUserTarget(
        String name,
        List<String> searchUrls,
        Path profileDir,
        Path exportFile,
        boolean primary) {
}
