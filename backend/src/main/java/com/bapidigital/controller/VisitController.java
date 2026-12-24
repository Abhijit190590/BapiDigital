package com.bapidigital.controller;

import com.bapidigital.service.LegalService;
import com.bapidigital.service.VisitService;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

/** Visitor count. Public: POST /api/visits. Staff: GET /api/admin/visits. */
@RestController
public class VisitController {

    private final VisitService visits;
    private final LegalService legal;

    public VisitController(VisitService visits, LegalService legal) { this.visits = visits; this.legal = legal; }

    /** Counts a page view; "count" is false when only the number is wanted (staff looking at the store). */
    @PostMapping("/api/visits")
    public Map<String, Object> visit(@RequestBody Map<String, Object> b, @RequestHeader(value = "User-Agent", required = false) String ua) {
        if (Boolean.TRUE.equals(b.get("count")))
            visits.record(Boolean.TRUE.equals(b.get("firstToday")), Boolean.TRUE.equals(b.get("firstEver")), ua);
        Map<String, Object> m = new HashMap<>();
        m.put("total", legal.info().isShowVisitorCount() ? visits.total() : null);
        return m;
    }

    @GetMapping("/api/admin/visits")
    public Map<String, Object> stats() { return visits.stats(); }
}
