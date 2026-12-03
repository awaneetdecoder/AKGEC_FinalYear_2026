package com.swachhdrishti.backend.service;

import com.swachhdrishti.backend.entity.Complaint;
import com.swachhdrishti.backend.repository.ComplaintRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Runs {@link HotspotBacktest} on the real complaint table: train on complaints older than
 * `holdoutDays`, test on the newer ones. Answers "do hotspot areas receive later complaints?".
 */
@Service
public class HotspotBacktestService {

    @Value("${app.hotspot.min-complaints:5}")
    private int minComplaints;

    @Value("${app.hotspot.k:0}")
    private int k;

    @Value("${app.hotspot.k-max:8}")
    private int kMax;

    @Value("${app.hotspot.backtest-buffer-meters:100}")
    private double bufferMeters;

    private final ComplaintRepository complaintRepository;
    private final KMeansService kMeansService;

    public HotspotBacktestService(ComplaintRepository complaintRepository, KMeansService kMeansService) {
        this.complaintRepository = complaintRepository;
        this.kMeansService = kMeansService;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> run(int holdoutDays) {
        LocalDateTime cutoff = LocalDateTime.now().minusDays(holdoutDays);
        List<KMeansService.Point> train = new ArrayList<>(), test = new ArrayList<>();
        for (Complaint c : complaintRepository.findAll()) {
            if (c.getLatitude() == null || c.getLongitude() == null || c.getCreatedAt() == null) continue;
            var p = new KMeansService.Point(c.getLatitude(), c.getLongitude(),
                    c.getSeverity() == null ? SeverityService.FALLBACK_SEVERITY : c.getSeverity());
            (c.getCreatedAt().isBefore(cutoff) ? train : test).add(p);
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("holdoutDays", holdoutDays);
        out.put("trainCount", train.size());
        out.put("testCount", test.size());
        out.put("bufferMeters", bufferMeters);

        if (train.size() < minComplaints) {
            out.put("status", "insufficient_data");
            out.put("message", "Need at least " + minComplaints + " complaints older than " + holdoutDays
                    + " days to build clusters; found " + train.size() + ".");
            return out;
        }
        if (test.isEmpty()) {
            out.put("status", "insufficient_data");
            out.put("message", "No complaints in the last " + holdoutDays + " days to test against yet.");
            return out;
        }

        HotspotBacktest.Result r = HotspotBacktest.run(kMeansService, train, test, k, kMax, bufferMeters);
        out.put("status", "ok");
        out.put("clusters", r.clusters());
        out.put("k", r.k());
        out.put("hits", r.hits());
        out.put("hitRate", r.hitRate());
        out.put("coveredAreaFraction", r.coveredAreaFraction());
        out.put("lift", r.lift());
        return out;
    }
}
