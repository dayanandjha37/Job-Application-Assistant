package org.djsoftwares.resumetransformer.controller;

import org.djsoftwares.resumetransformer.DTO.UserDetailsDTO;
import org.djsoftwares.resumetransformer.entity.UserDetails;
import org.djsoftwares.resumetransformer.service.UserDetailsService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/user")
public class UserDetailsController {

    UserDetailsService userDetailsService;

    public UserDetailsController(UserDetailsService userDetailsService) {
        this.userDetailsService = userDetailsService;
    }

    @PostMapping("/save")
    public ResponseEntity<UserDetails> saveUserDetails(@RequestBody UserDetailsDTO userDetailsDTO) {
        userDetailsService.saveUserDetails(userDetailsDTO);
        return ResponseEntity.ok().build();
    }

}
