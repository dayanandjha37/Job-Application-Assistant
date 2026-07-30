package org.djsoftwares.resumetransformer.service;

import org.djsoftwares.resumetransformer.DTO.EducationDTO;
import org.djsoftwares.resumetransformer.entity.Education;
import org.djsoftwares.resumetransformer.entity.UserDetails;
import org.djsoftwares.resumetransformer.repository.EducationRepository;
import org.djsoftwares.resumetransformer.repository.UserDetailsRepository;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class EducationService {

    private UserDetailsRepository userDetailsRepository;
    private EducationRepository educationRepository;

    public EducationService(UserDetailsRepository userDetailsRepository, EducationRepository educationRepository) {
        this.userDetailsRepository = userDetailsRepository;
        this.educationRepository = educationRepository;
    }

    public void saveEducationDetails(EducationDTO educationDTO) {

        UserDetails userDetailsByPhoneNumber = userDetailsRepository.getUserDetailsByPhoneNumber(educationDTO.getUserPhoneNumber());
        Education education = Education.builder().nameOfInstitution(educationDTO.getNameOfInstitution())
                .completedMonthYear(educationDTO.getCompletedMonthYear())
                .courseName(educationDTO.getCourseName())
                .placeOfInstitution(educationDTO.getPlaceOfInstitution())
                .userDetails(userDetailsByPhoneNumber).build();

        educationRepository.save(education);
    }

    public List<Education> fetchEducation(String phoneNumber) {
        return educationRepository.findAllByUserDetails_PhoneNumber(phoneNumber);
    }
}
