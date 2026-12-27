package com.worksphere.repository;

import com.worksphere.entity.Team;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface TeamRepository extends JpaRepository<Team, Long> {
    List<Team> findAllByOrderByIdAsc();
    List<Team> findByManagerId(Long managerId);
    List<Team> findDistinctByManagerIdOrMembersIdOrderByIdAsc(Long managerId, Long memberId);
    List<Team> findByMembersId(Long memberId);
}
