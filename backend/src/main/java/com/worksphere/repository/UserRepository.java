package com.worksphere.repository;

import com.worksphere.entity.Enums;
import com.worksphere.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    List<User> findAllByOrderByIdAsc();
    Optional<User> findByEmailIgnoreCase(String email);
    boolean existsByEmailIgnoreCase(String email);
    long countByRole_Name(Enums.RoleName roleName);
    List<User> findByRole_Name(Enums.RoleName roleName);
}
