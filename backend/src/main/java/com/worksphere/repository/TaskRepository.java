package com.worksphere.repository;

import com.worksphere.entity.Enums;
import com.worksphere.entity.Task;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.LocalDate;
import java.util.List;

public interface TaskRepository extends JpaRepository<Task, Long> {
    List<Task> findAllByOrderByIdAsc();
    List<Task> findByAssigneeId(Long assigneeId);
    List<Task> findByProjectId(Long projectId);
    List<Task> findByStatus(Enums.TaskStatus status);
    long countByStatus(Enums.TaskStatus status);
    long countByAssigneeIdAndStatus(Long assigneeId, Enums.TaskStatus status);
    long countByProjectIdIn(List<Long> projectIds);
    long countByProjectIdInAndStatus(List<Long> projectIds, Enums.TaskStatus status);
    long countByProjectIdInAndStatusNotAndDueDateBefore(List<Long> projectIds, Enums.TaskStatus status, LocalDate date);

    @Query("SELECT t.project.id, COUNT(t) FROM Task t WHERE t.project.id IN :projectIds GROUP BY t.project.id")
    List<Object[]> countTasksGroupedByProjectIds(@Param("projectIds") List<Long> projectIds);

    @Query("SELECT COUNT(t) FROM Task t WHERE t.project.id = :projectId")
    long countByProjectId(@Param("projectId") Long projectId);
}
