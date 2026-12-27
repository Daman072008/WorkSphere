package com.worksphere.service;

import com.worksphere.dto.HelpDtos.*;
import com.worksphere.entity.*;
import com.worksphere.exception.ApiExceptionHandler.ApiException;
import com.worksphere.repository.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.*;

@Service
public class HelpSupportService {

    private static final long MAX_ATTACHMENT_BYTES = 2 * 1024 * 1024; // 2 MB
    private static final int MAX_DATA_URL_LENGTH = 3_000_000;
    private static final int MAX_ATTACHMENTS_PER_UPLOAD = 5;
    private static final Set<String> ALLOWED_MIME_TYPES = Set.of(
        "image/png", "image/jpeg", "image/webp", "image/gif",
        "application/pdf", "text/plain"
    );

    private final HelpRequestRepository requestRepository;
    private final HelpSessionRepository sessionRepository;
    private final HelpMessageRepository messageRepository;
    private final HelpAttachmentRepository attachmentRepository;
    private final HelpRatingRepository ratingRepository;
    private final ProjectService projectService;
    private final UserService userService;
    private final AuthService authService;
    private final HelpChatBroker chatBroker;

    public HelpSupportService(
            HelpRequestRepository requestRepository,
            HelpSessionRepository sessionRepository,
            HelpMessageRepository messageRepository,
            HelpAttachmentRepository attachmentRepository,
            HelpRatingRepository ratingRepository,
            ProjectService projectService,
            UserService userService,
            AuthService authService,
            HelpChatBroker chatBroker) {
        this.requestRepository = requestRepository;
        this.sessionRepository = sessionRepository;
        this.messageRepository = messageRepository;
        this.attachmentRepository = attachmentRepository;
        this.ratingRepository = ratingRepository;
        this.projectService = projectService;
        this.userService = userService;
        this.authService = authService;
        this.chatBroker = chatBroker;
    }

    // ---------------- STATS ----------------
    public HelpStatsDto getStats() {
        User current = authService.getCurrentUser();
        long open = requestRepository.countByStatus(Enums.HelpStatus.OPEN);
        long inProgress = requestRepository.countByStatus(Enums.HelpStatus.IN_PROGRESS);
        long resolved = requestRepository.countByStatus(Enums.HelpStatus.RESOLVED);
        long closed = requestRepository.countByStatus(Enums.HelpStatus.CLOSED);
        long total = open + inProgress + resolved + closed;
        long myRequests = requestRepository.countByRequesterId(current.getId());
        long helping = sessionRepository.countByHelperId(current.getId());
        long unread = messageRepository.countTotalUnreadForUser(current.getId());
        List<HelpRating> myRatings = ratingRepository.findByHelperIdOrderByCreatedAtDescIdDesc(current.getId());
        BigDecimal avg = computeAvg(myRatings.stream().mapToInt(HelpRating::getOverallRating).toArray());

        return new HelpStatsDto(
            total, open, inProgress, resolved, closed,
            myRequests, helping, unread, ratingRepository.count(), avg
        );
    }

    // ---------------- HELP REQUESTS ----------------
    @Transactional
    public HelpRequestDetailDto createRequest(HelpRequestCreate req) {
        User current = authService.getCurrentUser();
        User managedRequester = userService.findUserOrThrow(current.getId());

        HelpRequest hr = new HelpRequest();
        hr.setTitle(req.title().trim());
        hr.setDescription(req.description().trim());
        hr.setCategory(req.category());
        hr.setPriority(req.priority());
        hr.setStatus(Enums.HelpStatus.OPEN);
        hr.setPreferredContact(req.preferredContact() != null ? req.preferredContact() : Enums.HelpContactMethod.CHAT);
        hr.setSharePhone(Boolean.TRUE.equals(req.sharePhone()));
        hr.setRequester(managedRequester);

        if (req.projectId() != null) {
            Project project = projectService.findOrThrow(req.projectId());
            if (!projectService.canView(current, project)) {
                throw new ApiException(HttpStatus.FORBIDDEN, "You can only link a help request to a project you have access to");
            }
            hr.setProject(project);
        }

        HelpRequest saved = requestRepository.save(hr);
        saveAttachments(saved, null, managedRequester, req.attachments());
        return buildDetailDto(saved, current);
    }

    public HelpPageDto<HelpRequestSummaryDto> listRequests(
            String tab,
            String search,
            Enums.HelpCategory category,
            Enums.HelpPriority priority,
            Enums.HelpStatus status,
            Long projectId,
            int page,
            int size) {
        User current = authService.getCurrentUser();
        String safeTab = normalizeTab(tab);
        String searchPattern = (search != null && !search.isBlank())
            ? "%" + search.trim().toLowerCase() + "%"
            : "";
        int safePage = Math.max(0, page);
        int safeSize = Math.min(50, Math.max(1, size));

        Page<HelpRequest> result = requestRepository.searchRequests(
            safeTab, current.getId(), status, category, priority, projectId, searchPattern,
            PageRequest.of(safePage, safeSize)
        );

        List<HelpRequest> items = result.getContent();
        if (items.isEmpty()) {
            return new HelpPageDto<>(List.of(), safePage, safeSize, result.getTotalElements(), result.getTotalPages());
        }

        List<Long> reqIds = items.stream().map(HelpRequest::getId).toList();

        // Batch-load sessions, attachments count, ratings, and unread counts (zero N+1!)
        Map<Long, HelpSession> sessionMap = new HashMap<>();
        sessionRepository.findByRequestIdIn(reqIds).forEach(s -> sessionMap.put(s.getRequest().getId(), s));

        Map<Long, Integer> attachCounts = new HashMap<>();
        attachmentRepository.findByRequestIdInAndMessageIsNullOrderByIdAsc(reqIds)
            .forEach(a -> attachCounts.merge(a.getRequest().getId(), 1, Integer::sum));

        Set<Long> ratedReqIds = new HashSet<>();
        ratingRepository.findByRequestIdIn(reqIds).forEach(r -> ratedReqIds.add(r.getRequest().getId()));

        Map<Long, Long> unreadCounts = new HashMap<>();
        for (Object[] row : messageRepository.countUnreadGroupedByRequestIds(reqIds, current.getId())) {
            unreadCounts.put((Long) row[0], (Long) row[1]);
        }

        List<HelpRequestSummaryDto> summaries = items.stream().map(hr -> {
            HelpSession s = sessionMap.get(hr.getId());
            boolean isParticipant = hr.getRequester().getId().equals(current.getId())
                || (s != null && s.getHelper().getId().equals(current.getId()));
            long unread = isParticipant ? unreadCounts.getOrDefault(hr.getId(), 0L) : 0L;
            String preview = hr.getDescription().length() > 140
                ? hr.getDescription().substring(0, 137) + "..."
                : hr.getDescription();

            return new HelpRequestSummaryDto(
                hr.getId(),
                hr.getTitle(),
                hr.getProject() != null ? hr.getProject().getId() : null,
                hr.getProject() != null ? hr.getProject().getName() : "General",
                toBrief(hr.getRequester()),
                hr.getCategory(),
                preview,
                hr.getPriority(),
                hr.getStatus(),
                hr.getPreferredContact(),
                hr.isSharePhone(),
                hr.isResolutionSuggested(),
                attachCounts.getOrDefault(hr.getId(), 0),
                unread,
                s != null ? toBrief(s.getHelper()) : null,
                s != null ? s.getId() : null,
                ratedReqIds.contains(hr.getId()),
                hr.getCreatedAt(),
                hr.getUpdatedAt()
            );
        }).toList();

        return new HelpPageDto<>(summaries, safePage, safeSize, result.getTotalElements(), result.getTotalPages());
    }

    public HelpRequestDetailDto getRequestDetail(Long id) {
        User current = authService.getCurrentUser();
        HelpRequest hr = findRequestOrThrow(id);
        return buildDetailDto(hr, current);
    }

    @Transactional
    public HelpRequestDetailDto updateRequest(Long id, HelpRequestUpdate req) {
        User current = authService.getCurrentUser();
        HelpRequest hr = findRequestOrThrow(id);
        boolean isAdmin = current.getRole().getName() == Enums.RoleName.ADMIN;
        boolean isRequester = hr.getRequester().getId().equals(current.getId());

        if (!isAdmin && !isRequester) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Only the requester or an Admin can edit this help request");
        }

        if (req.title() != null && !req.title().isBlank()) hr.setTitle(req.title().trim());
        if (req.description() != null && !req.description().isBlank()) hr.setDescription(req.description().trim());
        if (req.category() != null) hr.setCategory(req.category());
        if (req.priority() != null) hr.setPriority(req.priority());
        if (req.preferredContact() != null) hr.setPreferredContact(req.preferredContact());
        if (req.sharePhone() != null) hr.setSharePhone(req.sharePhone());
        if (req.resolutionNote() != null) hr.setResolutionNote(req.resolutionNote().trim());

        if (Boolean.TRUE.equals(req.clearProject())) {
            hr.setProject(null);
        } else if (req.projectId() != null) {
            Project project = projectService.findOrThrow(req.projectId());
            if (!projectService.canView(current, project)) {
                throw new ApiException(HttpStatus.FORBIDDEN, "You cannot link this request to an unauthorized project");
            }
            hr.setProject(project);
        }

        if (req.status() != null && req.status() != hr.getStatus()) {
            if (req.status() == Enums.HelpStatus.RESOLVED && !isRequester) {
                throw new ApiException(HttpStatus.FORBIDDEN, "Only the original requester can mark this help request as Resolved");
            }
            if (!isAdmin && req.status() != Enums.HelpStatus.RESOLVED && req.status() != Enums.HelpStatus.CLOSED) {
                throw new ApiException(HttpStatus.FORBIDDEN, "Only Admins can manually set status to " + req.status());
            }
            hr.setStatus(req.status());
            if (req.status() == Enums.HelpStatus.RESOLVED || req.status() == Enums.HelpStatus.CLOSED) {
                if (hr.getResolvedAt() == null) hr.setResolvedAt(OffsetDateTime.now());
                sessionRepository.findByRequestId(hr.getId()).ifPresent(s -> {
                    if (s.getStatus() != Enums.HelpSessionStatus.COMPLETED) {
                        s.setStatus(Enums.HelpSessionStatus.COMPLETED);
                        s.setCompletedAt(OffsetDateTime.now());
                        sessionRepository.save(s);
                    }
                });
            }
            chatBroker.publishStatus(hr.getId(), req.status().name());
        }

        HelpRequest saved = requestRepository.save(hr);
        return buildDetailDto(saved, current);
    }

    @Transactional
    public void deleteRequest(Long id) {
        User current = authService.getCurrentUser();
        HelpRequest hr = findRequestOrThrow(id);
        boolean isAdmin = current.getRole().getName() == Enums.RoleName.ADMIN;
        boolean isRequester = hr.getRequester().getId().equals(current.getId());

        if (!isAdmin && !(isRequester && hr.getStatus() == Enums.HelpStatus.OPEN)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Only Admins can delete active/resolved requests; requesters may delete Open requests");
        }
        requestRepository.delete(hr);
    }

    // ---------------- HELP SESSIONS ----------------
    @Transactional
    public HelpSessionDto acceptRequest(Long requestId) {
        User current = authService.getCurrentUser();
        HelpRequest hr = findRequestOrThrow(requestId);

        if (hr.getRequester().getId().equals(current.getId())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "You cannot volunteer as the helper on your own help request");
        }
        if (hr.getStatus() != Enums.HelpStatus.OPEN) {
            throw new ApiException(HttpStatus.CONFLICT, "This help request is already " + hr.getStatus().name().replace('_', ' '));
        }
        if (sessionRepository.existsByRequestId(requestId)) {
            throw new ApiException(HttpStatus.CONFLICT, "Another helper has already accepted this request");
        }

        User managedHelper = userService.findUserOrThrow(current.getId());
        HelpSession session = new HelpSession();
        session.setRequest(hr);
        session.setHelper(managedHelper);
        session.setStatus(Enums.HelpSessionStatus.ACTIVE);
        HelpSession saved = sessionRepository.save(session);

        hr.setStatus(Enums.HelpStatus.IN_PROGRESS);
        requestRepository.save(hr);

        chatBroker.publishStatus(hr.getId(), Enums.HelpStatus.IN_PROGRESS.name());
        return toSessionDto(saved, false);
    }

    @Transactional
    public HelpRequestDetailDto suggestResolution(Long requestId, SuggestResolutionRequest req) {
        User current = authService.getCurrentUser();
        HelpRequest hr = findRequestOrThrow(requestId);
        HelpSession session = sessionRepository.findByRequestId(requestId)
            .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "No helper is assigned to this request"));

        boolean isHelper = session.getHelper().getId().equals(current.getId());
        boolean isAdmin = current.getRole().getName() == Enums.RoleName.ADMIN;
        if (!isHelper && !isAdmin) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Only the assigned helper can suggest resolution");
        }
        if (hr.getStatus() != Enums.HelpStatus.IN_PROGRESS) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Resolution can only be suggested while the request is In Progress");
        }

        hr.setResolutionSuggested(true);
        if (req != null && req.note() != null && !req.note().isBlank()) {
            hr.setResolutionNote(req.note().trim());
        }
        HelpRequest saved = requestRepository.save(hr);
        chatBroker.publishStatus(hr.getId(), "RESOLUTION_SUGGESTED");
        return buildDetailDto(saved, current);
    }

    public List<HelpSessionDto> listMySessions() {
        User current = authService.getCurrentUser();
        List<HelpSession> sessions = sessionRepository.findAllForUser(current.getId());
        if (sessions.isEmpty()) return List.of();
        List<Long> reqIds = sessions.stream().map(s -> s.getRequest().getId()).toList();
        Set<Long> ratedSessionIds = new HashSet<>();
        ratingRepository.findByRequestIdIn(reqIds).forEach(r -> ratedSessionIds.add(r.getSession().getId()));
        return sessions.stream()
            .map(s -> toSessionDto(s, ratedSessionIds.contains(s.getId())))
            .toList();
    }

    @Transactional
    public HelpSessionDto completeSession(Long sessionId) {
        User current = authService.getCurrentUser();
        HelpSession session = sessionRepository.findById(sessionId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Help session not found with id: " + sessionId));

        HelpRequest hr = session.getRequest();
        boolean isRequester = hr.getRequester().getId().equals(current.getId());
        if (!isRequester) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Only the original requester can mark this help request as resolved");
        }
        if (hr.getStatus() == Enums.HelpStatus.RESOLVED || hr.getStatus() == Enums.HelpStatus.CLOSED) {
            return toSessionDto(session, ratingRepository.existsBySessionId(session.getId()));
        }

        OffsetDateTime now = OffsetDateTime.now();
        session.setStatus(Enums.HelpSessionStatus.COMPLETED);
        session.setCompletedAt(now);
        HelpSession saved = sessionRepository.save(session);

        hr.setStatus(Enums.HelpStatus.RESOLVED);
        hr.setResolvedAt(now);
        requestRepository.save(hr);

        chatBroker.publishStatus(hr.getId(), Enums.HelpStatus.RESOLVED.name());
        return toSessionDto(saved, ratingRepository.existsBySessionId(saved.getId()));
    }

    // ---------------- CHAT ----------------
    @Transactional
    public List<HelpMessageDto> listMessages(Long requestId) {
        User current = authService.getCurrentUser();
        HelpRequest hr = findRequestOrThrow(requestId);
        HelpSession session = sessionRepository.findByRequestId(requestId).orElse(null);
        assertCanAccessChat(current, hr, session);

        List<HelpMessage> messages = messageRepository.findByRequestIdOrderByIdAsc(requestId);
        boolean isRequester = hr.getRequester().getId().equals(current.getId());
        boolean isHelper = session != null && session.getHelper().getId().equals(current.getId());

        // Mark unread messages as read for this participant
        for (HelpMessage m : messages) {
            if (isRequester && !m.isReadByRequester() && !m.getSender().getId().equals(current.getId())) {
                m.setReadByRequester(true);
            }
            if (isHelper && !m.isReadByHelper() && !m.getSender().getId().equals(current.getId())) {
                m.setReadByHelper(true);
            }
        }

        Map<Long, List<HelpAttachmentDto>> attMap = new HashMap<>();
        if (!messages.isEmpty()) {
            List<Long> msgIds = messages.stream().map(HelpMessage::getId).toList();
            attachmentRepository.findByMessageIdInOrderByIdAsc(msgIds)
                .forEach(a -> attMap.computeIfAbsent(a.getMessage().getId(), k -> new ArrayList<>()).add(toAttachmentDto(a)));
        }

        return messages.stream()
            .map(m -> toMessageDto(m, attMap.getOrDefault(m.getId(), List.of())))
            .toList();
    }

    @Transactional
    public HelpMessageDto sendMessage(Long requestId, HelpMessageCreate req) {
        User current = authService.getCurrentUser();
        HelpRequest hr = findRequestOrThrow(requestId);
        HelpSession session = sessionRepository.findByRequestId(requestId).orElse(null);
        assertCanAccessChat(current, hr, session);

        String body = req.body() != null ? req.body().trim() : "";
        boolean hasAttachments = req.attachments() != null && !req.attachments().isEmpty();
        if (body.isEmpty() && !hasAttachments) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Message cannot be empty");
        }

        User managedSender = userService.findUserOrThrow(current.getId());
        boolean isRequester = hr.getRequester().getId().equals(current.getId());
        boolean isHelper = session != null && session.getHelper().getId().equals(current.getId());

        HelpMessage msg = new HelpMessage();
        msg.setRequest(hr);
        msg.setSender(managedSender);
        msg.setBody(body.isEmpty() ? "Shared an attachment" : body);
        msg.setReadByRequester(isRequester);
        msg.setReadByHelper(isHelper);
        HelpMessage saved = messageRepository.save(msg);

        List<HelpAttachmentDto> savedAttachments = saveAttachments(hr, saved, managedSender, req.attachments());
        HelpMessageDto dto = toMessageDto(saved, savedAttachments);
        chatBroker.publishMessage(requestId, dto);
        return dto;
    }

    public SseEmitter streamMessages(Long requestId) {
        User current = authService.getCurrentUser();
        HelpRequest hr = findRequestOrThrow(requestId);
        HelpSession session = sessionRepository.findByRequestId(requestId).orElse(null);
        assertCanAccessChat(current, hr, session);
        return chatBroker.subscribe(requestId);
    }

    // ---------------- RATINGS ----------------
    @Transactional
    public HelpRatingDto submitRating(Long sessionId, HelpRatingRequest req) {
        User current = authService.getCurrentUser();
        HelpSession session = sessionRepository.findById(sessionId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Help session not found with id: " + sessionId));

        HelpRequest hr = session.getRequest();
        if (!hr.getRequester().getId().equals(current.getId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Only the original requester can rate the helper");
        }
        if (session.getHelper().getId().equals(current.getId())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "You cannot rate yourself");
        }
        if (hr.getStatus() != Enums.HelpStatus.RESOLVED && hr.getStatus() != Enums.HelpStatus.CLOSED) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Ratings can only be submitted after the help request is resolved");
        }
        if (ratingRepository.existsBySessionId(sessionId)) {
            throw new ApiException(HttpStatus.CONFLICT, "You have already rated this help session");
        }

        HelpRating rating = new HelpRating();
        rating.setSession(session);
        rating.setRequest(hr);
        rating.setRequester(userService.findUserOrThrow(current.getId()));
        rating.setHelper(session.getHelper());
        rating.setOverallRating(req.overallRating());
        rating.setCommunicationRating(req.communicationRating());
        rating.setProblemSolvingRating(req.problemSolvingRating());
        rating.setReview(req.review() != null ? req.review().trim() : "");

        HelpRating saved = ratingRepository.save(rating);

        // Finalize workflow: Open -> In Progress -> Resolved -> Closed after review submission
        if (hr.getStatus() != Enums.HelpStatus.CLOSED) {
            hr.setStatus(Enums.HelpStatus.CLOSED);
            if (hr.getResolvedAt() == null) hr.setResolvedAt(OffsetDateTime.now());
            requestRepository.save(hr);
            chatBroker.publishStatus(hr.getId(), Enums.HelpStatus.CLOSED.name());
        }

        return toRatingDto(saved);
    }

    public UserRatingsSummaryDto getUserRatings(Long userId) {
        User target = userService.findUserOrThrow(userId);
        List<HelpRating> ratings = ratingRepository.findByHelperIdOrderByCreatedAtDescIdDesc(userId);
        BigDecimal avgOverall = computeAvg(ratings.stream().mapToInt(HelpRating::getOverallRating).toArray());
        BigDecimal avgComm = computeAvg(ratings.stream().mapToInt(HelpRating::getCommunicationRating).toArray());
        BigDecimal avgSolve = computeAvg(ratings.stream().mapToInt(HelpRating::getProblemSolvingRating).toArray());

        return new UserRatingsSummaryDto(
            target.getId(),
            target.getName(),
            avgOverall,
            avgComm,
            avgSolve,
            ratings.size(),
            ratings.stream().map(this::toRatingDto).toList()
        );
    }

    public List<HelpRatingDto> listAllRatings() {
        // Public helper reviews visible to all authenticated employees, managers, and admins
        return ratingRepository.findAllByOrderByCreatedAtDescIdDesc().stream()
            .map(this::toRatingDto)
            .toList();
    }

    // ---------------- HELPERS ----------------
    private HelpRequest findRequestOrThrow(Long id) {
        return requestRepository.findById(id)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Help request not found with id: " + id));
    }

    private void assertCanAccessChat(User user, HelpRequest hr, HelpSession session) {
        boolean isAdmin = user.getRole().getName() == Enums.RoleName.ADMIN;
        boolean isRequester = hr.getRequester().getId().equals(user.getId());
        boolean isHelper = session != null && session.getHelper().getId().equals(user.getId());
        if (!isAdmin && !isRequester && !isHelper) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Only the requester, assigned helper, or an Admin can access this private conversation");
        }
    }

    private HelpRequestDetailDto buildDetailDto(HelpRequest hr, User current) {
        HelpSession session = sessionRepository.findByRequestId(hr.getId()).orElse(null);
        HelpRating rating = session != null ? ratingRepository.findBySessionId(session.getId()).orElse(null) : null;
        List<HelpAttachmentDto> attachments = attachmentRepository
            .findByRequestIdAndMessageIsNullOrderByIdAsc(hr.getId())
            .stream().map(this::toAttachmentDto).toList();

        boolean isAdmin = current.getRole().getName() == Enums.RoleName.ADMIN;
        boolean isRequester = hr.getRequester().getId().equals(current.getId());
        boolean isHelper = session != null && session.getHelper().getId().equals(current.getId());
        boolean canAccessChat = isAdmin || isRequester || isHelper;

        // Strict phone privacy: hidden unless explicitly shared AND viewer is authorized participant/Admin
        String visiblePhone = null;
        if (hr.isSharePhone() && canAccessChat && hr.getRequester().getPhone() != null && !hr.getRequester().getPhone().isBlank()) {
            visiblePhone = hr.getRequester().getPhone();
        }

        boolean canAccept = hr.getStatus() == Enums.HelpStatus.OPEN && !isRequester && session == null;
        boolean canSuggestResolution = session != null && hr.getStatus() == Enums.HelpStatus.IN_PROGRESS && (isHelper || isAdmin);
        boolean canResolve = isRequester
            && (hr.getStatus() == Enums.HelpStatus.OPEN || hr.getStatus() == Enums.HelpStatus.IN_PROGRESS);
        boolean canRate = isRequester && session != null && rating == null
            && (hr.getStatus() == Enums.HelpStatus.RESOLVED || hr.getStatus() == Enums.HelpStatus.CLOSED);
        boolean canEdit = isAdmin || isRequester;
        boolean canDelete = isAdmin || (isRequester && hr.getStatus() == Enums.HelpStatus.OPEN);

        long unread = 0L;
        if (isRequester || isHelper) {
            for (Object[] row : messageRepository.countUnreadGroupedByRequestIds(List.of(hr.getId()), current.getId())) {
                unread = (Long) row[1];
            }
        }

        List<HelpTimelineEventDto> timeline = new ArrayList<>();
        timeline.add(new HelpTimelineEventDto("Request Created", "Opened by " + hr.getRequester().getName(), hr.getCreatedAt()));
        if (session != null) {
            timeline.add(new HelpTimelineEventDto("Helper Assigned", session.getHelper().getName() + " volunteered to help", session.getAcceptedAt()));
        }
        if (hr.isResolutionSuggested()) {
            timeline.add(new HelpTimelineEventDto("Resolution Suggested", hr.getResolutionNote() != null ? hr.getResolutionNote() : "Helper suggested marking resolved", hr.getUpdatedAt()));
        }
        if (hr.getResolvedAt() != null) {
            timeline.add(new HelpTimelineEventDto("Marked " + hr.getStatus().name(), "Help session completed", hr.getResolvedAt()));
        }
        if (rating != null) {
            timeline.add(new HelpTimelineEventDto("Helper Rated", rating.getOverallRating() + "/5 stars submitted by requester", rating.getCreatedAt()));
        }

        return new HelpRequestDetailDto(
            hr.getId(),
            hr.getTitle(),
            hr.getProject() != null ? hr.getProject().getId() : null,
            hr.getProject() != null ? hr.getProject().getName() : "General",
            toBrief(hr.getRequester()),
            visiblePhone,
            hr.getCategory(),
            hr.getDescription(),
            hr.getPriority(),
            hr.getStatus(),
            hr.getPreferredContact(),
            hr.isSharePhone(),
            hr.isResolutionSuggested(),
            hr.getResolutionNote(),
            hr.getResolvedAt(),
            attachments,
            session != null ? toSessionDto(session, rating != null) : null,
            rating != null ? toRatingDto(rating) : null,
            unread,
            canAccessChat,
            canAccept,
            canSuggestResolution,
            canResolve,
            canRate,
            canEdit,
            canDelete,
            timeline,
            hr.getCreatedAt(),
            hr.getUpdatedAt()
        );
    }

    private List<HelpAttachmentDto> saveAttachments(
            HelpRequest hr, HelpMessage msg, User uploader, List<AttachmentUpload> uploads) {
        if (uploads == null || uploads.isEmpty()) return List.of();
        if (uploads.size() > MAX_ATTACHMENTS_PER_UPLOAD) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Maximum " + MAX_ATTACHMENTS_PER_UPLOAD + " attachments allowed at once");
        }
        List<HelpAttachmentDto> out = new ArrayList<>();
        for (AttachmentUpload u : uploads) {
            String mime = u.contentType().trim().toLowerCase();
            if (!ALLOWED_MIME_TYPES.contains(mime)) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Unsupported file type: " + mime + ". Allowed: PNG, JPEG, WEBP, GIF, PDF, TXT");
            }
            if (u.fileSize() > MAX_ATTACHMENT_BYTES || u.dataUrl().length() > MAX_DATA_URL_LENGTH) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "File '" + u.fileName() + "' exceeds the 2 MB limit");
            }
            if (!u.dataUrl().startsWith("data:" + mime + ";base64,")) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid attachment payload for " + u.fileName());
            }
            HelpAttachment att = new HelpAttachment();
            att.setRequest(hr);
            att.setMessage(msg);
            att.setUploadedBy(uploader);
            att.setFileName(u.fileName().trim());
            att.setContentType(mime);
            att.setFileSize(u.fileSize());
            att.setDataUrl(u.dataUrl());
            out.add(toAttachmentDto(attachmentRepository.save(att)));
        }
        return out;
    }

    private String normalizeTab(String tab) {
        if (tab == null) return "browse";
        return switch (tab.trim().toLowerCase()) {
            case "mine", "helping", "completed" -> tab.trim().toLowerCase();
            default -> "browse";
        };
    }

    private BigDecimal computeAvg(int[] values) {
        if (values.length == 0) return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        int sum = 0;
        for (int v : values) sum += v;
        return BigDecimal.valueOf((double) sum / values.length).setScale(2, RoundingMode.HALF_UP);
    }

    private HelpUserBriefDto toBrief(User u) {
        if (u == null) return null;
        return new HelpUserBriefDto(u.getId(), u.getName(), u.getRole().getName(), u.getJobTitle(), u.getAvatarColor(), u.getPhoto());
    }

    private HelpAttachmentDto toAttachmentDto(HelpAttachment a) {
        return new HelpAttachmentDto(a.getId(), a.getFileName(), a.getContentType(), a.getFileSize(), a.getDataUrl(), a.getUploadedBy().getId(), a.getCreatedAt());
    }

    private HelpSessionDto toSessionDto(HelpSession s, boolean rated) {
        return new HelpSessionDto(
            s.getId(), s.getRequest().getId(), s.getRequest().getTitle(), s.getRequest().getStatus(),
            toBrief(s.getRequest().getRequester()), toBrief(s.getHelper()),
            s.getStatus(), s.getAcceptedAt(), s.getCompletedAt(), rated
        );
    }

    private HelpMessageDto toMessageDto(HelpMessage m, List<HelpAttachmentDto> attachments) {
        return new HelpMessageDto(
            m.getId(), m.getRequest().getId(), toBrief(m.getSender()), m.getBody(),
            attachments, m.isReadByRequester(), m.isReadByHelper(), m.getCreatedAt()
        );
    }

    private HelpRatingDto toRatingDto(HelpRating r) {
        return new HelpRatingDto(
            r.getId(), r.getSession().getId(), r.getRequest().getId(), r.getRequest().getTitle(),
            toBrief(r.getRequester()), toBrief(r.getHelper()),
            r.getOverallRating(), r.getCommunicationRating(), r.getProblemSolvingRating(),
            r.getReview(), r.getCreatedAt()
        );
    }
}
