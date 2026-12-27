package com.worksphere.service;

import com.worksphere.dto.ApiDtos.*;
import com.worksphere.entity.Enums;
import com.worksphere.entity.PerformanceReview;
import com.worksphere.entity.Project;
import com.worksphere.entity.User;
import com.worksphere.repository.PerformanceReviewRepository;
import com.worksphere.repository.ProjectRepository;
import com.worksphere.repository.TaskRepository;
import com.worksphere.repository.TeamRepository;
import com.worksphere.repository.UserRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class DashboardService {

    private final UserRepository userRepository;
    private final ProjectRepository projectRepository;
    private final TeamRepository teamRepository;
    private final TaskRepository taskRepository;
    private final PerformanceReviewRepository reviewRepository;
    private final AuthService authService;

    public DashboardService(
            UserRepository userRepository,
            ProjectRepository projectRepository,
            TeamRepository teamRepository,
            TaskRepository taskRepository,
            PerformanceReviewRepository reviewRepository,
            AuthService authService) {
        this.userRepository = userRepository;
        this.projectRepository = projectRepository;
        this.teamRepository = teamRepository;
        this.taskRepository = taskRepository;
        this.reviewRepository = reviewRepository;
        this.authService = authService;
    }

    public AdminDashboardDto getAdminDashboard() {
        long totalUsers = userRepository.count();
        long totalManagers = userRepository.countByRole_Name(Enums.RoleName.MANAGER);
        long totalEmployees = userRepository.countByRole_Name(Enums.RoleName.EMPLOYEE);
        long totalTeams = teamRepository.count();
        long totalProjects = projectRepository.count();
        long totalTasks = taskRepository.count();
        long completedTasks = taskRepository.countByStatus(Enums.TaskStatus.DONE);
        long pendingTasks = totalTasks - completedTasks;

        return new AdminDashboardDto(
            totalUsers,
            totalManagers,
            totalEmployees,
            totalTeams,
            totalProjects,
            totalTasks,
            completedTasks,
            pendingTasks
        );
    }

    public ManagerDashboardDto getManagerDashboard() {
        User current = authService.getCurrentUser();
        List<Project> myProjects = projectRepository.findByManagerId(current.getId());
        List<Long> projectIds = myProjects.stream().map(Project::getId).toList();
        var myTeamsList = teamRepository.findByManagerId(current.getId());

        Set<Long> memberIds = new HashSet<>();
        myTeamsList.forEach(t -> t.getMembers().forEach(m -> memberIds.add(m.getId())));
        myProjects.forEach(p -> p.getMembers().forEach(m -> memberIds.add(m.getId())));
        memberIds.remove(current.getId());

        long totalTasks = projectIds.isEmpty() ? 0 : taskRepository.countByProjectIdIn(projectIds);
        long completedTasks = projectIds.isEmpty() ? 0 : taskRepository.countByProjectIdInAndStatus(projectIds, Enums.TaskStatus.DONE);
        long pendingTasks = totalTasks - completedTasks;
        long overdueTasks = projectIds.isEmpty()
            ? 0
            : taskRepository.countByProjectIdInAndStatusNotAndDueDateBefore(projectIds, Enums.TaskStatus.DONE, LocalDate.now());

        return new ManagerDashboardDto(
            memberIds.size(),
            myTeamsList.size(),
            myProjects.size(),
            totalTasks,
            completedTasks,
            pendingTasks,
            overdueTasks
        );
    }

    public EmployeeDashboardDto getEmployeeDashboard() {
        User current = authService.getCurrentUser();
        long pending = taskRepository.countByAssigneeIdAndStatus(current.getId(), Enums.TaskStatus.TO_DO);
        long inProgress = taskRepository.countByAssigneeIdAndStatus(current.getId(), Enums.TaskStatus.IN_PROGRESS);
        long completed = taskRepository.countByAssigneeIdAndStatus(current.getId(), Enums.TaskStatus.DONE);
        long assignedTotal = pending + inProgress + completed;

        long myProjects = projectRepository
            .findDistinctByManagerIdOrMembersId(current.getId(), current.getId())
            .size();
        long myTeams = teamRepository
            .findDistinctByManagerIdOrMembersIdOrderByIdAsc(current.getId(), current.getId())
            .size();

        List<PerformanceReview> managerReviews = reviewRepository
            .findByEmployeeIdAndReviewTypeOrderByReviewDateDesc(current.getId(), Enums.ReviewType.MANAGER_REVIEW);

        BigDecimal avgRating = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        if (!managerReviews.isEmpty()) {
            BigDecimal sum = managerReviews.stream()
                .map(PerformanceReview::getOverallRating)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
            avgRating = sum.divide(BigDecimal.valueOf(managerReviews.size()), 2, RoundingMode.HALF_UP);
        }

        return new EmployeeDashboardDto(
            assignedTotal,
            pending,
            inProgress,
            completed,
            myProjects,
            myTeams,
            avgRating
        );
    }
}
