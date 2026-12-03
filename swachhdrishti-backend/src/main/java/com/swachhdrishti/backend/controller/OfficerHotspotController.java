package com.swachhdrishti.backend.controller;

import com.swachhdrishti.backend.security.RequestUser;
import com.swachhdrishti.backend.service.HotspotBacktestService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/officer")
public class OfficerHotspotController {

    private final HotspotBacktestService backtestService;

    public OfficerHotspotController(HotspotBacktestService backtestService) {
        this.backtestService = backtestService;
    }

    // Do hotspot clusters built from OLD complaints capture NEWER ones? (paper 5.3 / 5.4-vi)
    @GetMapping("/hotspots/backtest")
    public Map<String, Object> backtest(@RequestParam(defaultValue = "7") int days, HttpServletRequest request) {
        RequestUser.from(request).requireRole("OFFICER");
        int d = Math.max(1, Math.min(days, 90));
        return backtestService.run(d);
    }
}
