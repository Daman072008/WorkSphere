package com.worksphere.controller;

import com.worksphere.dto.ApiDtos.*;
import com.worksphere.service.DashboardService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api")
public class DashboardController {

    private final DashboardService dashboardService;

    public DashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "UP", "service", "WorkSphere Backend");
    }

    @GetMapping("/dashboard/admin")
    public AdminDashboardDto adminDashboard() {
        return dashboardService.getAdminDashboard();
    }

    @GetMapping("/dashboard/manager")
    public ManagerDashboardDto managerDashboard() {
        return dashboardService.getManagerDashboard();
    }

    @GetMapping("/dashboard/employee")
    public EmployeeDashboardDto employeeDashboard() {
        return dashboardService.getEmployeeDashboard();
    }
}
