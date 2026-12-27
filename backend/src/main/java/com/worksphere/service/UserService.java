package com.worksphere.service;

import com.worksphere.dto.ApiDtos.*;
import com.worksphere.entity.Enums;
import com.worksphere.entity.User;
import com.worksphere.exception.ApiExceptionHandler.ApiException;
import com.worksphere.mapper.EntityMapper;
import com.worksphere.repository.ProjectRepository;
import com.worksphere.repository.TaskRepository;
import com.worksphere.repository.TeamRepository;
import com.worksphere.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final TeamRepository teamRepository;
    private final ProjectRepository projectRepository;
    private final TaskRepository taskRepository;
    private final AuthService authService;
    private final PasswordEncoder passwordEncoder;

    public UserService(
            UserRepository userRepository,
            TeamRepository teamRepository,
            ProjectRepository projectRepository,
            TaskRepository taskRepository,
            AuthService authService,
            PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.teamRepository = teamRepository;
        this.projectRepository = projectRepository;
        this.taskRepository = taskRepository;
        this.authService = authService;
        this.passwordEncoder = passwordEncoder;
    }

    public List<UserDto> listUsers() {
        User current = authService.getCurrentUser();
        Enums.RoleName role = current.getRole().getName();

        if (role == Enums.RoleName.ADMIN) {
            return userRepository.findAllByOrderByIdAsc().stream().map(EntityMapper::toUserDto).toList();
        }
        if (role == Enums.RoleName.MANAGER) {
            Set<User> visible = new LinkedHashSet<>();
            visible.add(current);
            teamRepository.findByManagerId(current.getId()).forEach(t -> visible.addAll(t.getMembers()));
            projectRepository.findByManagerId(current.getId()).forEach(p -> visible.addAll(p.getMembers()));
            return visible.stream()
                .sorted(Comparator.comparing(User::getId))
                .map(EntityMapper::toUserDto)
                .toList();
        }
        // Employees only see themselves
        return List.of(EntityMapper.toUserDto(current));
    }

    public List<AssignableUserDto> listAssignableUsers() {
        User current = authService.getCurrentUser();
        Enums.RoleName role = current.getRole().getName();
        if (role == Enums.RoleName.EMPLOYEE) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Only Admins and Managers can list assignable workspace members");
        }
        return userRepository.findAllByOrderByIdAsc().stream()
            .filter(User::isActive)
            .map(EntityMapper::toAssignableUserDto)
            .toList();
    }

    public Set<Long> getVisibleUserIds(User current) {
        Set<Long> ids = new HashSet<>();
        ids.add(current.getId());
        if (current.getRole().getName() == Enums.RoleName.ADMIN) {
            userRepository.findAllByOrderByIdAsc().forEach(u -> ids.add(u.getId()));
        } else if (current.getRole().getName() == Enums.RoleName.MANAGER) {
            teamRepository.findByManagerId(current.getId()).forEach(t -> t.getMembers().forEach(m -> ids.add(m.getId())));
            projectRepository.findByManagerId(current.getId()).forEach(p -> p.getMembers().forEach(m -> ids.add(m.getId())));
        }
        return ids;
    }

    public List<User> findUsersByIds(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) return List.of();
        Set<Long> uniqueIds = new LinkedHashSet<>(ids);
        List<User> found = userRepository.findAllById(uniqueIds);
        if (found.size() != uniqueIds.size()) {
            Set<Long> foundIds = new HashSet<>();
            found.forEach(u -> foundIds.add(u.getId()));
            Long missing = uniqueIds.stream().filter(id -> !foundIds.contains(id)).findFirst().orElse(null);
            throw new ApiException(HttpStatus.NOT_FOUND, "User not found with id: " + missing);
        }
        return found;
    }

    public UserDto getUserById(Long id) {
        User current = authService.getCurrentUser();
        User target = findUserOrThrow(id);
        if (!canViewUser(current, target)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "You do not have permission to view this user");
        }
        return EntityMapper.toUserDto(target);
    }

    @Transactional
    public UserDto createUser(UserRequest req) {
        User current = authService.getCurrentUser();
        if (current.getRole().getName() != Enums.RoleName.ADMIN) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Only Admins can create users");
        }
        String email = req.email().trim().toLowerCase();
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new ApiException(HttpStatus.CONFLICT, "Email address is already registered");
        }
        if (req.password() == null || req.password().length() < 6) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Password must be at least 6 characters");
        }

        User user = new User();
        user.setName(req.name().trim());
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(req.password()));
        user.setRole(authService.getRoleOrThrow(req.role()));
        user.setJobTitle(req.jobTitle() != null && !req.jobTitle().isBlank() ? req.jobTitle().trim() : req.role().name());
        user.setPhone(req.phone());
        user.setBio(req.bio());
        if (req.avatarColor() != null && !req.avatarColor().isBlank()) user.setAvatarColor(req.avatarColor().trim());
        user.setPhoto(req.photo());
        user.setActive(req.active() == null || req.active());

        return EntityMapper.toUserDto(userRepository.save(user));
    }

    @Transactional
    public UserDto updateUser(Long id, UserRequest req) {
        User current = authService.getCurrentUser();
        User target = findUserOrThrow(id);

        boolean isAdmin = current.getRole().getName() == Enums.RoleName.ADMIN;
        boolean isSelf = current.getId().equals(target.getId());
        if (!isAdmin && !isSelf) {
            throw new ApiException(HttpStatus.FORBIDDEN, "You do not have permission to update this user");
        }

        String newEmail = req.email().trim().toLowerCase();
        if (!target.getEmail().equalsIgnoreCase(newEmail) && userRepository.existsByEmailIgnoreCase(newEmail)) {
            throw new ApiException(HttpStatus.CONFLICT, "Email address is already in use");
        }

        target.setName(req.name().trim());
        target.setEmail(newEmail);
        if (req.jobTitle() != null && !req.jobTitle().isBlank()) target.setJobTitle(req.jobTitle().trim());
        target.setPhone(req.phone());
        target.setBio(req.bio());
        if (req.avatarColor() != null && !req.avatarColor().isBlank()) target.setAvatarColor(req.avatarColor().trim());
        if (req.photo() != null) target.setPhoto(req.photo().isBlank() ? null : req.photo());

        // Only Admins may change roles, active flag, or reset another user's password here
        if (isAdmin) {
            target.setRole(authService.getRoleOrThrow(req.role()));
            if (req.active() != null) {
                target.setActive(req.active());
            }
            if (req.password() != null && !req.password().isBlank()) {
                target.setPasswordHash(passwordEncoder.encode(req.password()));
            }
        }

        return EntityMapper.toUserDto(userRepository.save(target));
    }

    @Transactional
    public void deleteUser(Long id) {
        User current = authService.getCurrentUser();
        if (current.getRole().getName() != Enums.RoleName.ADMIN) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Only Admins can delete users");
        }
        if (current.getId().equals(id)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "You cannot delete your own active Admin account");
        }
        User target = findUserOrThrow(id);

        // Detach only referencing rows safely before deletion
        teamRepository.findDistinctByManagerIdOrMembersIdOrderByIdAsc(id, id).forEach(t -> {
            if (t.getManager() != null && t.getManager().getId().equals(id)) t.setManager(null);
            t.getMembers().removeIf(m -> m.getId().equals(id));
        });
        projectRepository.findDistinctByManagerIdOrMembersIdOrderByIdAsc(id, id).forEach(p -> {
            if (p.getManager() != null && p.getManager().getId().equals(id)) p.setManager(null);
            p.getMembers().removeIf(m -> m.getId().equals(id));
        });
        taskRepository.findByAssigneeId(id).forEach(task -> task.setAssignee(null));

        userRepository.delete(target);
    }

    public User findUserOrThrow(Long id) {
        return userRepository.findById(id)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "User not found with id: " + id));
    }

    private boolean canViewUser(User current, User target) {
        if (current.getId().equals(target.getId())) return true;
        if (current.getRole().getName() == Enums.RoleName.ADMIN) return true;
        if (current.getRole().getName() == Enums.RoleName.MANAGER) {
            return teamRepository.findByManagerId(current.getId()).stream()
                    .anyMatch(t -> t.getMembers().stream().anyMatch(m -> m.getId().equals(target.getId())))
                || projectRepository.findByManagerId(current.getId()).stream()
                    .anyMatch(p -> p.getMembers().stream().anyMatch(m -> m.getId().equals(target.getId())));
        }
        return false;
    }
}
