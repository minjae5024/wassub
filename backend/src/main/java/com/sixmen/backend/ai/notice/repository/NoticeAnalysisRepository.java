package com.sixmen.backend.ai.notice.repository;

import com.sixmen.backend.ai.notice.domain.NoticeAnalysis;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NoticeAnalysisRepository extends JpaRepository<NoticeAnalysis, Long> {

    // Why: classNumber가 null인 파라미터로 호출되면 SQL 3값 논리상 "classNumber = null"은
    // 항상 false가 되어, 반을 설정하지 않은 사용자는 자동으로 전체공지(IS NULL)만 조회된다.
    List<NoticeAnalysis> findByClassNumberIsNullOrClassNumberOrderByCreatedAtDesc(Integer classNumber);
}
