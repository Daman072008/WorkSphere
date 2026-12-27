package com.worksphere.service;

import com.worksphere.dto.ApiDtos.*;
import com.worksphere.entity.Enums;
import com.worksphere.entity.Project;
import com.worksphere.entity.Task;
import com.worksphere.entity.User;
import com.worksphere.exception.ApiExceptionHandler.ApiException;
import com.worksphere.mapper.EntityMapper;
import com.worksphere.repository.TaskRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class TaskService {

    private final TaskRepository taskRepository;
    private final UserService userService;
    private final ProjectService projectService;
    private final AuthService authService;

    public TaskService(
            TaskRepository taskRepository,
            UserService userService,
            ProjectService projectService,
            AuthService authService) {
        this.taskRepository = taskRepository;
        this.userService = userService;
        this.projectService = projectService;
        this.authService = authService;
    }

    public List<TaskDto> listTasks(Enums.TaskStatus status, Long assigneeId, Long projectId) {
        User current = authService.getCurrentUser();
        return taskRepository.findAllByOrderByIdAsc().stream()
            .filter(t -> canView(current, t))
            .filter(t -> status == null || t.getStatus() == status)
            .filter(t -> assigneeId == null || (t.getAssignee() != null && t.getAssignee().getId().equals(assigneeId)))
            .filter(t -> projectId == null || (t.getProject() != null && t.getProject().getId().equals(projectId)))
            .map(EntityMapper::toTaskDto)
            .toList();
    }

    public TaskDto getTaskById(Long id) {
        User current = authService.getCurrentUser();
        Task task = findOrThrow(id);
        if (!canView(current, task)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "You do not have access to this task");
        }
        return EntityMapper.toTaskDto(task);
    }

    @Transactional
    public TaskDto createTask(TaskRequest req) {
        User current = authService.getCurrentUser();
        Task task = new Task();
        task.setCreatedBy(current);
        applyTaskFields(task, req, current);
        return EntityMapper.toTaskDto(taskRepository.save(task));
    }

    @Transactional
    public TaskDto updateTask(Long id, TaskRequest req) {
        User current = authService.getCurrentUser();
        Task task = findOrThrow(id);
        if (!canUpdate(current, task)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "You do not have permission to update this task");
        }

        task.setTitle(req.title().trim());
        task.setDescription(req.description().trim());
        task.setDueDate(req.dueDate());

        // Preserve existing priority/status when omitted
        if (req.priority() != null) {
            task.setPriority(req.priority());
        }
        if (req.status() != null) {
            task.setStatus(req.status());
        }

        // Preserve existing assignee unless explicitly updated by Admin/Manager
        if (req.assigneeId() != null && current.getRole().getName() != Enums.RoleName.EMPLOYEE) {
            if (current.getRole().getName() == Enums.RoleName.MANAGER
                    && !userService.getVisibleUserIds(current).contains(req.assigneeId())) {
                throw new ApiException(HttpStatus.FORBIDDEN, "You can only assign tasks to members of your teams or projects");
            }
            task.setAssignee(userService.findUserOrThrow(req.assigneeId()));
        }

        // Preserve existing project unless explicitly updated or cleared by user
        if (Boolean.TRUE.equals(req.clearProject())) {
            task.setProject(null);
        } else if (req.projectId() != null) {
            Project project = projectService.findOrThrow(req.projectId());
            if (!projectService.canView(current, project)) {
                throw new ApiException(HttpStatus.FORBIDDEN, "You cannot link a task to a project you do not access");
            }
            task.setProject(project);
        }

        return EntityMapper.toTaskDto(taskRepository.save(task));
    }

    @Transactional
    public void deleteTask(Long id) {
        User current = authService.getCurrentUser();
        Task task = findOrThrow(id);
        boolean isAdmin = current.getRole().getName() == Enums.RoleName.ADMIN;
        boolean isCreator = task.getCreatedBy() != null && task.getCreatedBy().getId().equals(current.getId());
        boolean isProjectManager = task.getProject() != null && projectService.canManage(current, task.getProject());

        if (!isAdmin && !isCreator && !isProjectManager) {
            throw new ApiException(HttpStatus.FORBIDDEN, "You do not have permission to delete this task");
        }
        taskRepository.delete(task);
    }

    private Task findOrThrow(Long id) {
        return taskRepository.findById(id)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Task not found with id: " + id));
    }

    private void applyTaskFields(Task task, TaskRequest req, User current) {
        task.setTitle(req.title().trim());
        task.setDescription(req.description().trim());
        task.setPriority(req.priority() != null ? req.priority() : Enums.TaskPriority.MEDIUM);
        task.setStatus(req.status() != null ? req.status() : Enums.TaskStatus.TO_DO);
        task.setDueDate(req.dueDate());

        // Employees default to assigning tasks to themselves; Managers only assign to visible team/project members
        if (current.getRole().getName() == Enums.RoleName.EMPLOYEE) {
            task.setAssignee(current);
        } else if (req.assigneeId() != null) {
            if (current.getRole().getName() == Enums.RoleName.MANAGER
                    && !userService.getVisibleUserIds(current).contains(req.assigneeId())) {
                throw new ApiException(HttpStatus.FORBIDDEN, "You can only assign tasks to members of your teams or projects");
            }
            task.setAssignee(userService.findUserOrThrow(req.assigneeId()));
        } else {
            task.setAssignee(current);
        }

        if (req.projectId() != null) {
            Project project = projectService.findOrThrow(req.projectId());
            if (!projectService.canView(current, project)) {
                throw new ApiException(HttpStatus.FORBIDDEN, "You cannot link a task to a project you do not access");
            }
            task.setProject(project);
        } else {
            task.setProject(null);
        }
    }

    private boolean canView(User user, Task task) {
        if (user.getRole().getName() == Enums.RoleName.ADMIN) return true;
        if (task.getAssignee() != null && task.getAssignee().getId().equals(user.getId())) return true;
        if (task.getCreatedBy() != null && task.getCreatedBy().getId().equals(user.getId())) return true;
        return task.getProject() != null && projectService.canView(user, task.getProject());
    }

    private boolean canUpdate(User user, Task task) {
        if (user.getRole().getName() == Enums.RoleName.ADMIN) return true;
        if (task.getAssignee() != null && task.getAssignee().getId().equals(user.getId())) return true;
        if (task.getCreatedBy() != null && task.getCreatedBy().getId().equals(user.getId())) return true;
        return task.getProject() != null && projectService.canManage(user, task.getProject());
    }
}
