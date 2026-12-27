package com.worksphere.repository;

import com.worksphere.entity.HelpRating;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface HelpRatingRepository extends JpaRepository<HelpRating, Long> {
    Optional<HelpRating> findBySessionId(Long sessionId);
    boolean existsBySessionId(Long sessionId);
    List<HelpRating> findByHelperIdOrderByCreatedAtDescIdDesc(Long helperId);
    List<HelpRating> findAllByOrderByCreatedAtDescIdDesc();
    List<HelpRating> findByRequestIdIn(List<Long> requestIds);
}
