package com.worksphere.dto;

import com.worksphere.entity.Enums;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * DTOs for the Employee Help & Support Center module.
 * Never exposes requester phone numbers unless sharePhone is explicitly enabled AND caller is authorized.
 */
public final class HelpDtos {

    private HelpDtos() {}

    public record AttachmentUpload(
        @NotBlank @Size(max = 255) String fileName,
        @NotBlank @Size(max = 100) String contentType,
        @Min(1) long fileSize,
        @NotBlank String dataUrl
    ) {}

    public record HelpAttachmentDto(
        Long id,
        String fileName,
        String contentType,
        long fileSize,
        String dataUrl,
        Long uploadedById,
        OffsetDateTime createdAt
    ) {}

    public record HelpUserBriefDto(
        Long id,
        String name,
        Enums.RoleName role,
        String jobTitle,
        String avatarColor,
        String photo
    ) {}

    public record HelpRequestCreate(
        @NotBlank @Size(min = 3, max = 180) String title,
        Long projectId,
        @NotNull Enums.HelpCategory category,
        @NotBlank @Size(min = 5) String description,
        @NotNull Enums.HelpPriority priority,
        Enums.HelpContactMethod preferredContact,
        Boolean sharePhone,
        List<AttachmentUpload> attachments
    ) {}

    public record HelpRequestUpdate(
        @Size(min = 3, max = 180) String title,
        Long projectId,
        Boolean clearProject,
        Enums.HelpCategory category,
        String description,
        Enums.HelpPriority priority,
        Enums.HelpStatus status,
        Enums.HelpContactMethod preferredContact,
        Boolean sharePhone,
        String resolutionNote
    ) {}

    public record SuggestResolutionRequest(
        @Size(max = 1000) String note
    ) {}

    public record HelpSessionDto(
        Long id,
        Long requestId,
        String requestTitle,
        Enums.HelpStatus requestStatus,
        HelpUserBriefDto requester,
        HelpUserBriefDto helper,
        Enums.HelpSessionStatus status,
        OffsetDateTime acceptedAt,
        OffsetDateTime completedAt,
        boolean rated
    ) {}

    public record HelpRatingRequest(
        @NotNull @Min(1) @Max(5) Integer overallRating,
        @NotNull @Min(1) @Max(5) Integer communicationRating,
        @NotNull @Min(1) @Max(5) Integer problemSolvingRating,
        @Size(max = 2000) String review
    ) {}

    public record HelpRatingDto(
        Long id,
        Long sessionId,
        Long requestId,
        String requestTitle,
        HelpUserBriefDto requester,
        HelpUserBriefDto helper,
        int overallRating,
        int communicationRating,
        int problemSolvingRating,
        String review,
        OffsetDateTime createdAt
    ) {}

    public record UserRatingsSummaryDto(
        Long userId,
        String userName,
        BigDecimal averageOverallRating,
        BigDecimal averageCommunicationRating,
        BigDecimal averageProblemSolvingRating,
        int totalReviews,
        List<HelpRatingDto> reviews
    ) {}

    public record HelpMessageCreate(
        @Size(max = 4000) String body,
        List<AttachmentUpload> attachments
    ) {}

    public record HelpMessageDto(
        Long id,
        Long requestId,
        HelpUserBriefDto sender,
        String body,
        List<HelpAttachmentDto> attachments,
        boolean readByRequester,
        boolean readByHelper,
        OffsetDateTime createdAt
    ) {}

    public record HelpTimelineEventDto(
        String label,
        String detail,
        OffsetDateTime timestamp
    ) {}

    public record HelpRequestSummaryDto(
        Long id,
        String title,
        Long projectId,
        String projectName,
        HelpUserBriefDto requester,
        Enums.HelpCategory category,
        String descriptionPreview,
        Enums.HelpPriority priority,
        Enums.HelpStatus status,
        Enums.HelpContactMethod preferredContact,
        boolean sharePhone,
        boolean resolutionSuggested,
        int attachmentCount,
        long unreadCount,
        HelpUserBriefDto helper,
        Long sessionId,
        boolean rated,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
    ) {}

    public record HelpRequestDetailDto(
        Long id,
        String title,
        Long projectId,
        String projectName,
        HelpUserBriefDto requester,
        String requesterPhone,
        Enums.HelpCategory category,
        String description,
        Enums.HelpPriority priority,
        Enums.HelpStatus status,
        Enums.HelpContactMethod preferredContact,
        boolean sharePhone,
        boolean resolutionSuggested,
        String resolutionNote,
        OffsetDateTime resolvedAt,
        List<HelpAttachmentDto> attachments,
        HelpSessionDto session,
        HelpRatingDto rating,
        long unreadCount,
        boolean canAccessChat,
        boolean canAccept,
        boolean canSuggestResolution,
        boolean canResolve,
        boolean canRate,
        boolean canEdit,
        boolean canDelete,
        List<HelpTimelineEventDto> timeline,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
    ) {}

    public record HelpPageDto<T>(
        List<T> content,
        int page,
        int size,
        long totalElements,
        int totalPages
    ) {}

    public record HelpStatsDto(
        long totalRequests,
        long openRequests,
        long inProgressRequests,
        long resolvedRequests,
        long closedRequests,
        long myRequests,
        long helpingRequests,
        long unreadMessages,
        long totalRatings,
        BigDecimal myAverageHelperRating
    ) {}
}
