package org.djsoftwares.resumetransformer.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.djsoftwares.resumetransformer.enums.SkillType;

@Entity
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TechnicalSkills {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String skillName;
    private SkillType skillType;
    @ManyToOne(fetch = FetchType.LAZY)
    private UserDetails userDetails;
}
