package com.sixmen.backend.ai.review.repository;

import com.sixmen.backend.ai.review.domain.AiReviewJob;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AiReviewJobRepository extends JpaRepository<AiReviewJob, Long> {

    Optional<AiReviewJob> findByJobId(String jobId);
}
