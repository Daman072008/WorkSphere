package com.worksphere.service;

import com.worksphere.dto.ApiDtos.*;
import com.worksphere.entity.Enums;
import com.worksphere.entity.Project;
import com.worksphere.entity.Team;
import com.worksphere.entity.User;
import com.worksphere.exception.ApiExceptionHandler.ApiException;
import com.worksphere.mapper.EntityMapper;
import com.worksphere.repository.ProjectRepository;
import com.worksphere.repository.TeamRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class TeamService {

    private final TeamRepository teamRepository;
    private final ProjectRepository projectRepository;
    private final UserService userService;
    private final AuthService authService;

    public TeamService(
            TeamRepository teamRepository,
            ProjectRepository projectRepository,
            UserService userService,
            AuthService authService) {
        this.teamRepository = teamRepository;
        this.projectRepository = projectRepository;
        this.userService = userService;
        this.authService = authService;
    }

    public List<TeamDto> listTeams() {
        User current = authService.getCurrentUser();
        List<Team> teams = current.getRole().getName() == Enums.RoleName.ADMIN
            ? teamRepository.findAllByOrderByIdAsc()
            : teamRepository.findDistinctByManagerIdOrMembersIdOrderByIdAsc(current.getId(), current.getId());

        if (teams.isEmpty()) {
            return List.of();
        }
        List<Long> teamIds = teams.stream().map(Team::getId).toList();
        Map<Long, List<Long>> projectsByTeam = new HashMap<>();
        for (Project p : projectRepository.findByTeamIdIn(teamIds)) {
            if (p.getTeam() != null) {
                projectsByTeam.computeIfAbsent(p.getTeam().getId(), k -> new ArrayList<>()).add(p.getId());
            }
        }
        return teams.stream()
            .map(t -> EntityMapper.toTeamDto(t, projectsByTeam.getOrDefault(t.getId(), List.of())))
            .toList();
    }

    public TeamDto getTeamById(Long id) {
        User current = authService.getCurrentUser();
        Team team = findOrThrow(id);
        if (!canView(current, team)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "You do not have access to this team");
        }
        return toDto(team);
    }

    @Transactional
    public TeamDto createTeam(TeamRequest req) {
        User current = authService.getCurrentUser();
        if (current.getRole().getName() == Enums.RoleName.EMPLOYEE) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Only Admins and Managers can create teams");
        }

        Team team = new Team();
        applyTeamFields(team, req, current);
        return toDto(teamRepository.save(team));
    }

    @Transactional
    public TeamDto updateTeam(Long id, TeamRequest req) {
        User current = authService.getCurrentUser();
        Team team = findOrThrow(id);
        if (!canManage(current, team)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "You do not have permission to update this team");
        }
        applyTeamFields(team, req, current);
        return toDto(teamRepository.save(team));
    }

    @Transactional
    public void deleteTeam(Long id) {
        User current = authService.getCurrentUser();
        Team team = findOrThrow(id);
        if (!canManage(current, team)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "You do not have permission to delete this team");
        }
        // Detach projects linked to this team
        projectRepository.findByTeamId(id).forEach(p -> {
            p.setTeam(null);
            projectRepository.save(p);
        });
        teamRepository.delete(team);
    }

    public Team findOrThrow(Long id) {
        return teamRepository.findById(id)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Team not found with id: " + id));
    }

    private void applyTeamFields(Team team, TeamRequest req, User current) {
        team.setName(req.name().trim());
        team.setDescription(req.description());

        Long managerId = current.getRole().getName() == Enums.RoleName.MANAGER
            ? current.getId()
            : (req.managerId() != null ? req.managerId() : current.getId());
        User manager = userService.findUserOrThrow(managerId);
        team.setManager(manager);

        Set<Long> uniqueMemberIds = new HashSet<>();
        if (req.memberIds() != null) {
            uniqueMemberIds.addAll(req.memberIds());
        }
        uniqueMemberIds.add(manager.getId());
        Set<User> members = new HashSet<>(userService.findUsersByIds(uniqueMemberIds));
        team.setMembers(members);
    }

    private TeamDto toDto(Team team) {
        List<Long> projectIds = projectRepository.findByTeamId(team.getId()).stream()
            .map(Project::getId)
            .toList();
        return EntityMapper.toTeamDto(team, projectIds);
    }

    private boolean canView(User user, Team team) {
        if (user.getRole().getName() == Enums.RoleName.ADMIN) return true;
        if (team.getManager() != null && team.getManager().getId().equals(user.getId())) return true;
        return team.getMembers().stream().anyMatch(m -> m.getId().equals(user.getId()));
    }

    public boolean canManage(User user, Team team) {
        if (user.getRole().getName() == Enums.RoleName.ADMIN) return true;
        return user.getRole().getName() == Enums.RoleName.MANAGER
            && team.getManager() != null
            && team.getManager().getId().equals(user.getId());
    }
}
