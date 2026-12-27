package com.worksphere.service;

import com.worksphere.dto.ApiDtos.*;
import com.worksphere.entity.Enums;
import com.worksphere.entity.PerformanceReview;
import com.worksphere.entity.User;
import com.worksphere.exception.ApiExceptionHandler.ApiException;
import com.worksphere.mapper.EntityMapper;
import com.worksphere.repository.PerformanceReviewRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

@Service
public class PerformanceService {

    private final PerformanceReviewRepository reviewRepository;
    private final UserService userService;
    private final AuthService authService;

    public PerformanceService(
            PerformanceReviewRepository reviewRepository,
            UserService userService,
            AuthService authService) {
        this.reviewRepository = reviewRepository;
        this.userService = userService;
        this.authService = authService;
    }

    public List<PerformanceReviewDto> listAllPermitted() {
        User current = authService.getCurrentUser();
        Enums.RoleName role = current.getRole().getName();

        List<PerformanceReview> reviews;
        if (role == Enums.RoleName.ADMIN) {
            reviews = reviewRepository.findAllByOrderByReviewDateDescIdDesc();
        } else if (role == Enums.RoleName.MANAGER) {
            // Managers see reviews they authored + reviews about their visible team/project members
            SetHolder holder = new SetHolder(reviewRepository.findByReviewerIdOrderByReviewDateDescIdDesc(current.getId()));
            List<Long> visibleIds = new java.util.ArrayList<>(userService.getVisibleUserIds(current));
            if (!visibleIds.isEmpty()) {
                reviewRepository.findByEmployeeIdInOrderByReviewDateDescIdDesc(visibleIds).forEach(holder::add);
            }
            reviews = holder.list;
            reviews.sort(java.util.Comparator
                .comparing(PerformanceReview::getReviewDate).reversed()
                .thenComparing(PerformanceReview::getId, java.util.Comparator.reverseOrder()));
        } else {
            // Employees only see their own performance reviews & self-assessments
            reviews = reviewRepository.findByEmployeeIdOrderByReviewDateDescIdDesc(current.getId());
        }
        return reviews.stream().map(EntityMapper::toReviewDto).toList();
    }

    public List<PerformanceReviewDto> listForEmployee(Long employeeId) {
        User current = authService.getCurrentUser();
        Enums.RoleName role = current.getRole().getName();

        // Employees must NOT read another employee's private performance reviews
        if (role == Enums.RoleName.EMPLOYEE && !current.getId().equals(employeeId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "You can only view your own performance reviews");
        }
        if (role == Enums.RoleName.MANAGER) {
            boolean permitted = userService.getVisibleUserIds(current).contains(employeeId);
            if (!permitted) {
                throw new ApiException(HttpStatus.FORBIDDEN, "This employee is not assigned to your team");
            }
        }

        userService.findUserOrThrow(employeeId);
        return reviewRepository.findByEmployeeIdOrderByReviewDateDescIdDesc(employeeId).stream()
            .map(EntityMapper::toReviewDto)
            .toList();
    }

    @Transactional
    public PerformanceReviewDto submitManagerReview(PerformanceReviewRequest req) {
        User current = authService.getCurrentUser();
        Enums.RoleName role = current.getRole().getName();
        if (role == Enums.RoleName.EMPLOYEE) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Employees cannot submit or modify manager reviews");
        }
        if (role == Enums.RoleName.MANAGER) {
            boolean permitted = userService.getVisibleUserIds(current).contains(req.employeeId());
            if (!permitted) {
                throw new ApiException(HttpStatus.FORBIDDEN, "You can only review employees assigned to your team or projects");
            }
        }

        User employee = userService.findUserOrThrow(req.employeeId());
        PerformanceReview review = new PerformanceReview();
        review.setEmployee(employee);
        review.setReviewer(current);
        review.setReviewType(Enums.ReviewType.MANAGER_REVIEW);
        review.setTaskCompletionRating(req.taskCompletionRating());
        review.setWorkQualityRating(req.workQualityRating());
        review.setCommunicationRating(req.communicationRating());
        review.setTeamworkRating(req.teamworkRating());
        review.setDeadlineManagementRating(req.deadlineManagementRating());
        review.setOverallRating(computeOverall(
            req.taskCompletionRating(),
            req.workQualityRating(),
            req.communicationRating(),
            req.teamworkRating(),
            req.deadlineManagementRating()
        ));
        review.setCategory(req.category() != null && !req.category().isBlank() ? req.category().trim() : "Overall");
        review.setFeedback(req.feedback().trim());
        review.setReviewDate(req.reviewDate() != null ? req.reviewDate() : LocalDate.now());

        return EntityMapper.toReviewDto(reviewRepository.save(review));
    }

    @Transactional
    public PerformanceReviewDto submitSelfAssessment(SelfAssessmentRequest req) {
        User current = authService.getCurrentUser();
        PerformanceReview review = new PerformanceReview();
        review.setEmployee(current);
        review.setReviewer(current);
        review.setReviewType(Enums.ReviewType.SELF_ASSESSMENT);
        review.setTaskCompletionRating(req.taskCompletionRating());
        review.setWorkQualityRating(req.workQualityRating());
        review.setCommunicationRating(req.communicationRating());
        review.setTeamworkRating(req.teamworkRating());
        review.setDeadlineManagementRating(req.deadlineManagementRating());
        review.setOverallRating(computeOverall(
            req.taskCompletionRating(),
            req.workQualityRating(),
            req.communicationRating(),
            req.teamworkRating(),
            req.deadlineManagementRating()
        ));
        review.setCategory(req.category() != null && !req.category().isBlank() ? req.category().trim() : "Self Assessment");
        review.setFeedback(req.feedback().trim());
        review.setReviewDate(req.reviewDate() != null ? req.reviewDate() : LocalDate.now());

        return EntityMapper.toReviewDto(reviewRepository.save(review));
    }

    private BigDecimal computeOverall(int r1, int r2, int r3, int r4, int r5) {
        double avg = (r1 + r2 + r3 + r4 + r5) / 5.0;
        return BigDecimal.valueOf(avg).setScale(2, RoundingMode.HALF_UP);
    }

    // Small helper preserving insertion order while avoiding duplicate review IDs
    private static final class SetHolder {
        final List<PerformanceReview> list = new java.util.ArrayList<>();
        final java.util.Set<Long> seen = new java.util.HashSet<>();

        SetHolder(List<PerformanceReview> initial) {
            initial.forEach(this::add);
        }

        void add(PerformanceReview r) {
            if (seen.add(r.getId())) list.add(r);
        }
    }
}
