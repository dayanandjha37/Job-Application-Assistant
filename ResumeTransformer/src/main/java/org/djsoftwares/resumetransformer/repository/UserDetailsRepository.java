package org.djsoftwares.resumetransformer.repository;

import org.djsoftwares.resumetransformer.entity.UserDetails;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserDetailsRepository extends JpaRepository<UserDetails, Long> {
    UserDetails getUserDetailsByPhoneNumber(String phoneNumber);
}
