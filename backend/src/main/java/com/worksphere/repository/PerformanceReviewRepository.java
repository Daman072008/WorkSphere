package com.worksphere.repository;

import com.worksphere.entity.Enums;
import com.worksphere.entity.PerformanceReview;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface PerformanceReviewRepository extends JpaRepository<PerformanceReview, Long> {
    List<PerformanceReview> findByEmployeeIdOrderByReviewDateDescIdDesc(Long employeeId);
    List<PerformanceReview> findByReviewerIdOrderByReviewDateDescIdDesc(Long reviewerId);
    List<PerformanceReview> findByEmployeeIdAndReviewTypeOrderByReviewDateDesc(Long employeeId, Enums.ReviewType reviewType);
    List<PerformanceReview> findAllByOrderByReviewDateDescIdDesc();
    List<PerformanceReview> findByEmployeeIdInOrderByReviewDateDescIdDesc(List<Long> employeeIds);
}
