package org.djsoftwares.resumetransformer.DTO;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProjectDTO {

    private String projectName;

    private String technologies;

    private String phoneNumber;

    private String highlights;
}