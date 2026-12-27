package com.worksphere.repository;

import com.worksphere.entity.Enums;
import com.worksphere.entity.Role;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface RoleRepository extends JpaRepository<Role, Long> {
    Optional<Role> findByName(Enums.RoleName name);
}
