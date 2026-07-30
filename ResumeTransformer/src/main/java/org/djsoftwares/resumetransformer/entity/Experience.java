package org.djsoftwares.resumetransformer.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;


@Entity
@Table(name = "experience")
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class Experience {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String company;

    private String startingMonthYear;

    private String endingMonthYear;

    private String position;

    private String placeOfCompany;

    @Column(columnDefinition = "TEXT")
    private String goldenSourceOfTruth;

    @ManyToOne(fetch = FetchType.LAZY)
    private UserDetails userDetails;


}
