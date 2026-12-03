package com.swachhdrishti.backend.repository;

import com.swachhdrishti.backend.entity.DisposalLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DisposalLogRepository extends JpaRepository<DisposalLog, Long> {

    List<DisposalLog> findTop100ByOrderByDisposedAtDesc();

    List<DisposalLog> findTop100ByIsAuthorisedOrderByDisposedAtDesc(Boolean isAuthorised);

    long countByIsAuthorisedFalse();

    long countBySuspiciousTrue();

    // The same worker's recent, trustworthy fixes (newest first) - the baseline for the jump check.
    @org.springframework.data.jpa.repository.Query(
            "select d from DisposalLog d where d.worker.userId = :workerId and d.suspicious = false "
          + "and d.accuracyMeters is not null and d.accuracyMeters <= :maxAccuracy and d.disposedAt > :since "
          + "order by d.disposedAt desc")
    java.util.List<DisposalLog> findTrustedRecent(
            @org.springframework.data.repository.query.Param("workerId") Long workerId,
            @org.springframework.data.repository.query.Param("maxAccuracy") double maxAccuracy,
            @org.springframework.data.repository.query.Param("since") java.time.LocalDateTime since);
}
