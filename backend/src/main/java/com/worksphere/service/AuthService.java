package com.worksphere.service;

import com.worksphere.dto.ApiDtos.*;
import com.worksphere.entity.Enums;
import com.worksphere.entity.Role;
import com.worksphere.entity.User;
import com.worksphere.exception.ApiExceptionHandler.ApiException;
import com.worksphere.mapper.EntityMapper;
import com.worksphere.repository.RoleRepository;
import com.worksphere.repository.UserRepository;
import com.worksphere.security.JwtService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

@Service
public class AuthService {

    private static final Map<Enums.RoleName, String> DEFAULT_COLORS = Map.of(
        Enums.RoleName.ADMIN, "#0f172a",
        Enums.RoleName.MANAGER, "#0d9488",
        Enums.RoleName.EMPLOYEE, "#2563eb"
    );

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(
            UserRepository userRepository,
            RoleRepository roleRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    public User getCurrentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof User user)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Not authenticated");
        }
        // JwtAuthFilter already loads the fresh active User from DB on this request
        return user;
    }

    private User getCurrentUserManaged() {
        User current = getCurrentUser();
        return userRepository.findById(current.getId())
            .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "User no longer exists"));
    }

    public Role getRoleOrThrow(Enums.RoleName roleName) {
        return roleRepository.findByName(roleName)
            .orElseGet(() -> roleRepository.save(new Role(roleName)));
    }

    @Transactional
    public AuthResponse register(RegisterRequest req) {
        String email = req.email().trim().toLowerCase();
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new ApiException(HttpStatus.CONFLICT, "An account with this email already exists");
        }

        Enums.RoleName requestedRole = req.role() != null ? req.role() : Enums.RoleName.EMPLOYEE;
        // Security: allow ADMIN self-registration only to bootstrap the very first admin account
        if (requestedRole == Enums.RoleName.ADMIN && userRepository.countByRole_Name(Enums.RoleName.ADMIN) > 0) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Only an existing Admin can create another Admin account");
        }

        User user = new User();
        user.setName(req.name().trim());
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(req.password()));
        user.setRole(getRoleOrThrow(requestedRole));
        user.setJobTitle(req.jobTitle() != null && !req.jobTitle().isBlank() ? req.jobTitle().trim() : requestedRole.name());
        user.setAvatarColor(DEFAULT_COLORS.getOrDefault(requestedRole, "#0d9488"));
        user.setActive(true);

        User saved = userRepository.save(user);
        String token = jwtService.generateToken(saved);
        return new AuthResponse(token, "Bearer", EntityMapper.toUserDto(saved));
    }

    public AuthResponse login(LoginRequest req) {
        User user = userRepository.findByEmailIgnoreCase(req.email().trim())
            .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Invalid email or password"));

        if (!user.isActive()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Your account has been deactivated");
        }
        if (!passwordEncoder.matches(req.password(), user.getPasswordHash())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid email or password");
        }

        String token = jwtService.generateToken(user);
        return new AuthResponse(token, "Bearer", EntityMapper.toUserDto(user));
    }

    public void logout() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getCredentials() instanceof String token) {
            jwtService.revokeToken(token);
        }
    }

    public UserDto me() {
        return EntityMapper.toUserDto(getCurrentUser());
    }

    @Transactional
    public UserDto updateProfile(ProfileUpdateRequest req) {
        User user = getCurrentUserManaged();
        String newEmail = req.email().trim().toLowerCase();

        if (!user.getEmail().equalsIgnoreCase(newEmail) && userRepository.existsByEmailIgnoreCase(newEmail)) {
            throw new ApiException(HttpStatus.CONFLICT, "Email address is already in use");
        }

        user.setName(req.name().trim());
        user.setEmail(newEmail);
        if (req.jobTitle() != null && !req.jobTitle().isBlank()) user.setJobTitle(req.jobTitle().trim());
        user.setPhone(req.phone());
        user.setBio(req.bio());
        if (req.avatarColor() != null && !req.avatarColor().isBlank()) user.setAvatarColor(req.avatarColor().trim());
        if (req.photo() != null) user.setPhoto(req.photo().isBlank() ? null : req.photo());

        return EntityMapper.toUserDto(userRepository.save(user));
    }

    @Transactional
    public void changePassword(ChangePasswordRequest req) {
        User user = getCurrentUserManaged();
        if (!passwordEncoder.matches(req.currentPassword(), user.getPasswordHash())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Current password is incorrect");
        }
        user.setPasswordHash(passwordEncoder.encode(req.newPassword()));
        userRepository.save(user);
    }
}
