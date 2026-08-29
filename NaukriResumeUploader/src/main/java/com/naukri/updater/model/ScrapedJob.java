package com.naukri.updater.model;

import java.time.LocalDateTime;

/**
 * Contract shared by every scraped job record (IndeedJob, NaukriJob, ...)
 * so ONE JSONL export service can serve every source: dedupe and read-back
 * filtering are driven purely by jobId and scrapedAt, and Jackson
 * serialization uses the concrete record's runtime type.
 */
public interface ScrapedJob {

    /**
     * Source-prefixed, globally unique id — "indeed:&lt;jk&gt;",
     * "naukri:&lt;id&gt;", ...
     */
    String jobId();

    /**
     * When this record was scraped (the JSONL read-back since-filter).
     */
    LocalDateTime scrapedAt();
}
