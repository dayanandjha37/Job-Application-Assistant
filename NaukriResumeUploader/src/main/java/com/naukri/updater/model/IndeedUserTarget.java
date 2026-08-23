package com.naukri.updater.model;

import java.nio.file.Path;

/**
 * One user's scrape target, derived by JobhuntUserService from the
 * PWP_jobhunt users/ directory and that user's profile.json.
 *
 * @param name       users/ directory name (dayanand, piyush, ...)
 * @param searchUrl  derived Indeed search URL (rotated target title, location, filters)
 * @param profileDir dedicated Brave profile dir — an isolated cookie jar, never
 *                   the normal Brave Default profile
 * @param exportFile per-user JSONL the scraped jobs are appended to
 * @param primary    the machine owner's profile: keeps the existing warm session
 *                   and the manual-login wait when that session expires
 */
public record IndeedUserTarget(
        String name,
        String searchUrl,
        Path profileDir,
        Path exportFile,
        boolean primary) {
}
