package com.worksphere.repository;

import com.worksphere.entity.Project;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ProjectRepository extends JpaRepository<Project, Long> {
    List<Project> findAllByOrderByIdAsc();
    List<Project> findByManagerId(Long managerId);
    List<Project> findByTeamId(Long teamId);
    List<Project> findByTeamIdIn(List<Long> teamIds);
    List<Project> findDistinctByManagerIdOrMembersIdOrderByIdAsc(Long managerId, Long memberId);
    List<Project> findDistinctByManagerIdOrMembersId(Long managerId, Long memberId);
}
