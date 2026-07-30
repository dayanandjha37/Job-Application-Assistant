package org.djsoftwares.resumetransformer.DTO;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class ExperienceDTO {

    private String company;

    private String startingMonthYear;

    private String endingMonthYear;

    private String position;

    private String placeOfCompany;

    private String goldenSourceOfTruth;

    private String skillMatchingTruth;

    private String phoneNumber;

    private Long experienceId;
}
