package com.worksphere.controller;

import com.worksphere.dto.ApiDtos.MessageResponse;
import com.worksphere.dto.HelpDtos.*;
import com.worksphere.entity.Enums;
import com.worksphere.service.HelpSupportService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

@RestController
@RequestMapping("/api")
public class HelpSupportController {

    private final HelpSupportService helpService;

    public HelpSupportController(HelpSupportService helpService) {
        this.helpService = helpService;
    }

    // ---------------- STATS ----------------
    @GetMapping("/help-requests/stats")
    public HelpStatsDto getStats() {
        return helpService.getStats();
    }

    // ---------------- HELP REQUESTS ----------------
    @PostMapping("/help-requests")
    public ResponseEntity<HelpRequestDetailDto> createRequest(@Valid @RequestBody HelpRequestCreate request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(helpService.createRequest(request));
    }

    @GetMapping("/help-requests")
    public HelpPageDto<HelpRequestSummaryDto> listRequests(
            @RequestParam(defaultValue = "browse") String tab,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Enums.HelpCategory category,
            @RequestParam(required = false) Enums.HelpPriority priority,
            @RequestParam(required = false) Enums.HelpStatus status,
            @RequestParam(required = false) Long projectId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "12") int size) {
        return helpService.listRequests(tab, search, category, priority, status, projectId, page, size);
    }

    @GetMapping("/help-requests/{id}")
    public HelpRequestDetailDto getRequest(@PathVariable Long id) {
        return helpService.getRequestDetail(id);
    }

    @PutMapping("/help-requests/{id}")
    public HelpRequestDetailDto updateRequest(
            @PathVariable Long id,
            @Valid @RequestBody HelpRequestUpdate request) {
        return helpService.updateRequest(id, request);
    }

    @DeleteMapping("/help-requests/{id}")
    public ResponseEntity<MessageResponse> deleteRequest(@PathVariable Long id) {
        helpService.deleteRequest(id);
        return ResponseEntity.ok(new MessageResponse("Help request deleted successfully"));
    }

    // ---------------- HELP SESSIONS ----------------
    @PostMapping("/help-requests/{id}/accept")
    public ResponseEntity<HelpSessionDto> acceptRequest(@PathVariable Long id) {
        return ResponseEntity.status(HttpStatus.CREATED).body(helpService.acceptRequest(id));
    }

    @PostMapping("/help-requests/{id}/suggest-resolution")
    public HelpRequestDetailDto suggestResolution(
            @PathVariable Long id,
            @RequestBody(required = false) SuggestResolutionRequest request) {
        return helpService.suggestResolution(id, request);
    }

    @GetMapping("/help-sessions/my")
    public List<HelpSessionDto> listMySessions() {
        return helpService.listMySessions();
    }

    @PutMapping("/help-sessions/{id}/complete")
    public HelpSessionDto completeSession(@PathVariable Long id) {
        return helpService.completeSession(id);
    }

    // ---------------- CHAT (PERSISTED + REAL-TIME SSE) ----------------
    @GetMapping("/help-requests/{id}/messages")
    public List<HelpMessageDto> listMessages(@PathVariable Long id) {
        return helpService.listMessages(id);
    }

    @PostMapping("/help-requests/{id}/messages")
    public ResponseEntity<HelpMessageDto> sendMessage(
            @PathVariable Long id,
            @Valid @RequestBody HelpMessageCreate request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(helpService.sendMessage(id, request));
    }

    @GetMapping(value = "/help-requests/{id}/messages/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamMessages(@PathVariable Long id) {
        return helpService.streamMessages(id);
    }

    // ---------------- RATINGS ----------------
    @PostMapping("/help-sessions/{id}/rating")
    public ResponseEntity<HelpRatingDto> submitRating(
            @PathVariable Long id,
            @Valid @RequestBody HelpRatingRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(helpService.submitRating(id, request));
    }

    @GetMapping("/users/{id}/ratings")
    public UserRatingsSummaryDto getUserRatings(@PathVariable Long id) {
        return helpService.getUserRatings(id);
    }

    @GetMapping("/help-ratings")
    public List<HelpRatingDto> listAllRatings() {
        return helpService.listAllRatings();
    }
}
