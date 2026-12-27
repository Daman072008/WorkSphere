package com.worksphere.repository;

import com.worksphere.entity.HelpSession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface HelpSessionRepository extends JpaRepository<HelpSession, Long> {
    Optional<HelpSession> findByRequestId(Long requestId);
    List<HelpSession> findByRequestIdIn(List<Long> requestIds);

    @Query("""
        SELECT s FROM HelpSession s
        WHERE s.helper.id = :userId OR s.request.requester.id = :userId
        ORDER BY s.acceptedAt DESC, s.id DESC
    """)
    List<HelpSession> findAllForUser(@Param("userId") Long userId);

    long countByHelperId(Long helperId);
    boolean existsByRequestId(Long requestId);
}
