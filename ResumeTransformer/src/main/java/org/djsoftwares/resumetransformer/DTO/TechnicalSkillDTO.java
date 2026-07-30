package org.djsoftwares.resumetransformer.DTO;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.djsoftwares.resumetransformer.enums.SkillType;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class TechnicalSkillDTO {
    private String skillName;
    private SkillType category;
    private String phoneNumber;
}
