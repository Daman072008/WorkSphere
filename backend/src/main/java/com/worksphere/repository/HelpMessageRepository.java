package com.worksphere.repository;

import com.worksphere.entity.HelpMessage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface HelpMessageRepository extends JpaRepository<HelpMessage, Long> {
    List<HelpMessage> findByRequestIdOrderByIdAsc(Long requestId);

    @Query("""
        SELECT m.request.id, COUNT(m) FROM HelpMessage m
        WHERE m.request.id IN :requestIds
          AND m.sender.id <> :userId
          AND ((m.request.requester.id = :userId AND m.readByRequester = false)
               OR (m.request.requester.id <> :userId AND m.readByHelper = false))
        GROUP BY m.request.id
    """)
    List<Object[]> countUnreadGroupedByRequestIds(@Param("requestIds") List<Long> requestIds, @Param("userId") Long userId);

    @Query("""
        SELECT COUNT(m) FROM HelpMessage m
        LEFT JOIN HelpSession s ON s.request.id = m.request.id
        WHERE m.sender.id <> :userId
          AND ((m.request.requester.id = :userId AND m.readByRequester = false)
               OR (s.helper.id = :userId AND m.readByHelper = false))
    """)
    long countTotalUnreadForUser(@Param("userId") Long userId);
}
