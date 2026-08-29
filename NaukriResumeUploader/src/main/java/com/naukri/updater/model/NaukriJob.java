package com.naukri.updater.model;

import java.time.LocalDateTime;

/**
 * One scraped Naukri job, exported to the shared JSONL files that
 * PWP_jobhunt reads as an additional job source.
 *
 * Field names are camelCase and mirror PWP_jobhunt's Job dataclass (the
 * exact same shape as IndeedJob), so the Python parser stays a thin field
 * mapper. jobId is the Naukri job id (the card's data-job-id / trailing URL
 * digits) prefixed with "naukri:" for global uniqueness across sources.
 *
 * company, salary and postedAt are nullable — Naukri markup uses hashed
 * class names and drifts, so a missing extra must never fail a scrape.
 * postedAt stays null initially (cards only show relative ages).
 */
public record NaukriJob(
        String jobId,
        String ats,
        String company,
        String title,
        String location,
        String url,
        String description,
        String salary,
        LocalDateTime postedAt,
        LocalDateTime scrapedAt) implements ScrapedJob {
}
