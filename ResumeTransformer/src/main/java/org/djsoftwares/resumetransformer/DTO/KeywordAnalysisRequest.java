package org.djsoftwares.resumetransformer.DTO;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class KeywordAnalysisRequest {

    private String phoneNumber;
    private String jobDescription;
}
