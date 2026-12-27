package com.worksphere.repository;

import com.worksphere.entity.Enums;
import com.worksphere.entity.HelpRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface HelpRequestRepository extends JpaRepository<HelpRequest, Long> {

    @Query("""
        SELECT r FROM HelpRequest r
        LEFT JOIN HelpSession s ON s.request.id = r.id
        WHERE (:tab = 'browse'
               OR (:tab = 'mine' AND r.requester.id = :userId)
               OR (:tab = 'helping' AND s.helper.id = :userId)
               OR (:tab = 'completed' AND r.status IN ('RESOLVED', 'CLOSED')))
          AND (:status IS NULL OR r.status = :status)
          AND (:category IS NULL OR r.category = :category)
          AND (:priority IS NULL OR r.priority = :priority)
          AND (:projectId IS NULL OR r.project.id = :projectId)
          AND (:searchPattern = ''
               OR LOWER(r.title) LIKE :searchPattern
               OR LOWER(r.description) LIKE :searchPattern)
        ORDER BY r.createdAt DESC, r.id DESC
    """)
    Page<HelpRequest> searchRequests(
        @Param("tab") String tab,
        @Param("userId") Long userId,
        @Param("status") Enums.HelpStatus status,
        @Param("category") Enums.HelpCategory category,
        @Param("priority") Enums.HelpPriority priority,
        @Param("projectId") Long projectId,
        @Param("searchPattern") String searchPattern,
        Pageable pageable
    );

    long countByStatus(Enums.HelpStatus status);
    long countByRequesterId(Long requesterId);
    long countByStatusIn(List<Enums.HelpStatus> statuses);
}
