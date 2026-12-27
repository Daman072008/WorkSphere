package com.worksphere.repository;

import com.worksphere.entity.HelpAttachment;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface HelpAttachmentRepository extends JpaRepository<HelpAttachment, Long> {
    List<HelpAttachment> findByRequestIdAndMessageIsNullOrderByIdAsc(Long requestId);
    List<HelpAttachment> findByRequestIdInAndMessageIsNullOrderByIdAsc(List<Long> requestIds);
    List<HelpAttachment> findByMessageIdInOrderByIdAsc(List<Long> messageIds);
}
