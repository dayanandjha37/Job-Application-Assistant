package org.djsoftwares.resumetransformer.DTO;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Result of classifying job-description keywords against the candidate's own data.
 *
 * <ul>
 *     <li>{@code supportedKeywords}      — evidenced in the golden source of truth; flow to the rewriter.</li>
 *     <li>{@code knownButMissingKeywords} — known (present in TechnicalSkills) but not emphasized in the
 *         golden source of truth; reported so the user can manually update their truth (e.g. Docker, Kubernetes).</li>
 *     <li>{@code neverWorkedKeywords}     — not evidenced anywhere; excluded from the resume and never
 *         suggested as a golden-source update.</li>
 *     <li>{@code effectiveKeywords}       — the filtered set actually sent to the rewriter (= supported).</li>
 * </ul>
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class KeywordAnalysisResult {

    private List<String> supportedKeywords;
    private List<String> knownButMissingKeywords;
    private List<String> neverWorkedKeywords;
    private List<String> effectiveKeywords;
}
