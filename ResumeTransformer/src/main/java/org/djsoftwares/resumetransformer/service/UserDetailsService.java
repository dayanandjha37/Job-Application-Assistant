package org.djsoftwares.resumetransformer.service;

import org.djsoftwares.resumetransformer.DTO.UserDetailsDTO;
import org.djsoftwares.resumetransformer.entity.UserDetails;
import org.djsoftwares.resumetransformer.repository.UserDetailsRepository;
import org.springframework.stereotype.Service;

@Service
public class UserDetailsService {

    private UserDetailsRepository userDetailsRepository;

    public UserDetailsService(UserDetailsRepository userDetailsRepository) {
        this.userDetailsRepository = userDetailsRepository;
    }

    public void saveUserDetails(UserDetailsDTO userDetailsDTO) {

        UserDetails userDetails = UserDetails.builder().email(userDetailsDTO.getEmail()).github(userDetailsDTO.getGithub())
                .linkedin(userDetailsDTO.getLinkedin()).name(userDetailsDTO.getName())
                .phoneNumber(userDetailsDTO.getPhoneNumber())
                .placeOfLiving(userDetailsDTO.getPlaceOfLiving()).build();

        userDetailsRepository.save(userDetails);

    }

    public UserDetails getUserDetails(String phoneNumber) {
        return userDetailsRepository.getUserDetailsByPhoneNumber(phoneNumber);
    }

}
