package org.djsoftwares.resumetransformer.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class Education {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String nameOfInstitution;
    private String completedMonthYear;
    private String courseName;
    private String placeOfInstitution;
    @ManyToOne(fetch = FetchType.LAZY)
    private UserDetails userDetails;
}
