package com.sixmen.backend.ai.notice.repository;

import com.sixmen.backend.ai.notice.domain.NoticeAnalysis;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NoticeAnalysisRepository extends JpaRepository<NoticeAnalysis, Long> {

    List<NoticeAnalysis> findByChannelIdOrderByCreatedAtDesc(String channelId);
}
