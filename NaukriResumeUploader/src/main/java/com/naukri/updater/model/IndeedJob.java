package com.naukri.updater.model;

import java.time.LocalDateTime;

/**
 * One scraped Indeed job, exported to the shared JSONL file that PWP_jobhunt
 * reads as an additional job source.
 *
 * Field names are camelCase and mirror PWP_jobhunt's Job dataclass, so the
 * Python parser stays a thin field mapper. jobId is the Indeed data-jk value
 * prefixed with "indeed:" for global uniqueness across sources.
 *
 * company, salary and postedAt are nullable — Indeed markup varies and a
 * missing extra must never fail a scrape.
 */
public record IndeedJob(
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
