package com.worksphere.service;

import com.worksphere.dto.ApiDtos.*;
import com.worksphere.entity.Enums;
import com.worksphere.entity.Project;
import com.worksphere.entity.User;
import com.worksphere.exception.ApiExceptionHandler.ApiException;
import com.worksphere.mapper.EntityMapper;
import com.worksphere.repository.ProjectRepository;
import com.worksphere.repository.TaskRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class ProjectService {

    private final ProjectRepository projectRepository;
    private final TaskRepository taskRepository;
    private final UserService userService;
    private final TeamService teamService;
    private final AuthService authService;

    public ProjectService(
            ProjectRepository projectRepository,
            TaskRepository taskRepository,
            UserService userService,
            TeamService teamService,
            AuthService authService) {
        this.projectRepository = projectRepository;
        this.taskRepository = taskRepository;
        this.userService = userService;
        this.teamService = teamService;
        this.authService = authService;
    }

    public List<ProjectDto> listProjects() {
        User current = authService.getCurrentUser();
        List<Project> projects = current.getRole().getName() == Enums.RoleName.ADMIN
            ? projectRepository.findAllByOrderByIdAsc()
            : projectRepository.findDistinctByManagerIdOrMembersIdOrderByIdAsc(current.getId(), current.getId());

        if (projects.isEmpty()) {
            return List.of();
        }
        List<Long> projectIds = projects.stream().map(Project::getId).toList();
        Map<Long, Integer> taskCounts = new HashMap<>();
        for (Object[] row : taskRepository.countTasksGroupedByProjectIds(projectIds)) {
            taskCounts.put((Long) row[0], ((Long) row[1]).intValue());
        }
        return projects.stream()
            .map(p -> EntityMapper.toProjectDto(p, taskCounts.getOrDefault(p.getId(), 0)))
            .toList();
    }

    public ProjectDto getProjectById(Long id) {
        User current = authService.getCurrentUser();
        Project project = findOrThrow(id);
        if (!canView(current, project)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "You do not have access to this project");
        }
        return toDto(project);
    }

    @Transactional
    public ProjectDto createProject(ProjectRequest req) {
        User current = authService.getCurrentUser();
        if (current.getRole().getName() == Enums.RoleName.EMPLOYEE) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Only Admins and Managers can create projects");
        }
        validateDates(req);

        Project project = new Project();
        applyProjectFields(project, req, current);
        return toDto(projectRepository.save(project));
    }

    @Transactional
    public ProjectDto updateProject(Long id, ProjectRequest req) {
        User current = authService.getCurrentUser();
        Project project = findOrThrow(id);
        if (!canManage(current, project)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "You do not have permission to update this project");
        }
        validateDates(req);

        project.setName(req.name().trim());
        project.setDescription(req.description().trim());
        project.setStartDate(req.startDate());
        project.setDeadline(req.deadline());

        if (req.status() != null) {
            project.setStatus(req.status());
        }
        if (req.progress() != null) {
            project.setProgress(req.progress());
        }
        if (req.managerId() != null && current.getRole().getName() == Enums.RoleName.ADMIN) {
            project.setManager(userService.findUserOrThrow(req.managerId()));
        }
        if (req.teamId() != null) {
            var team = teamService.findOrThrow(req.teamId());
            if (!teamService.canManage(current, team)) {
                throw new ApiException(HttpStatus.FORBIDDEN, "You do not have permission to link a project to this team");
            }
            project.setTeam(team);
        }
        if (req.memberIds() != null) {
            Set<Long> uniqueIds = new HashSet<>(req.memberIds());
            if (project.getManager() != null && project.getManager().getId() != null) {
                uniqueIds.add(project.getManager().getId());
            }
            Set<User> members = new HashSet<>(userService.findUsersByIds(uniqueIds));
            project.setMembers(members);
        }

        return toDto(projectRepository.save(project));
    }

    @Transactional
    public void deleteProject(Long id) {
        User current = authService.getCurrentUser();
        Project project = findOrThrow(id);
        if (!canManage(current, project)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "You do not have permission to delete this project");
        }
        // Keep tasks safely detached rather than silently destroying task history
        taskRepository.findByProjectId(id).forEach(t -> {
            t.setProject(null);
            taskRepository.save(t);
        });
        projectRepository.delete(project);
    }

    public Project findOrThrow(Long id) {
        return projectRepository.findById(id)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Project not found with id: " + id));
    }

    private void validateDates(ProjectRequest req) {
        if (req.deadline().isBefore(req.startDate())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Deadline cannot be earlier than start date");
        }
    }

    private void applyProjectFields(Project project, ProjectRequest req, User current) {
        project.setName(req.name().trim());
        project.setDescription(req.description().trim());
        project.setStatus(req.status() != null ? req.status() : Enums.ProjectStatus.ACTIVE);
        project.setProgress(req.progress() != null ? req.progress() : 0);
        project.setStartDate(req.startDate());
        project.setDeadline(req.deadline());

        Long managerId = current.getRole().getName() == Enums.RoleName.MANAGER
            ? current.getId()
            : (req.managerId() != null ? req.managerId() : current.getId());
        User manager = userService.findUserOrThrow(managerId);
        project.setManager(manager);

        if (req.teamId() != null) {
            var team = teamService.findOrThrow(req.teamId());
            if (!teamService.canManage(current, team)) {
                throw new ApiException(HttpStatus.FORBIDDEN, "You do not have permission to link a project to this team");
            }
            project.setTeam(team);
        } else {
            project.setTeam(null);
        }

        Set<Long> uniqueMemberIds = new HashSet<>();
        if (req.memberIds() != null) {
            uniqueMemberIds.addAll(req.memberIds());
        }
        uniqueMemberIds.add(manager.getId());
        Set<User> members = new HashSet<>(userService.findUsersByIds(uniqueMemberIds));
        project.setMembers(members);
    }

    private ProjectDto toDto(Project project) {
        int taskCount = (int) taskRepository.countByProjectId(project.getId());
        return EntityMapper.toProjectDto(project, taskCount);
    }

    public boolean canView(User user, Project project) {
        if (user.getRole().getName() == Enums.RoleName.ADMIN) return true;
        if (project.getManager() != null && project.getManager().getId().equals(user.getId())) return true;
        return project.getMembers().stream().anyMatch(m -> m.getId().equals(user.getId()));
    }

    public boolean canManage(User user, Project project) {
        if (user.getRole().getName() == Enums.RoleName.ADMIN) return true;
        return user.getRole().getName() == Enums.RoleName.MANAGER
            && project.getManager() != null
            && project.getManager().getId().equals(user.getId());
    }
}
