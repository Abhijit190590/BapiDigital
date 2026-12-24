package com.bapidigital.service;

import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Visitor count without tracking anyone. Only daily totals are stored: no IP address, cookie, device or user id.
 * The browser remembers the date it was last counted and says "first visit today" / "first visit ever".
 */
@Service
public class VisitService {

    private static final String DAYS = "visit_days";
    private static final int MAX_PER_MINUTE = 60;
    private final MongoTemplate mongo;
    /** Spam guard, held in memory for a minute at most and never stored. */
    private final Map<String, Integer> recent = new ConcurrentHashMap<>();

    public VisitService(MongoTemplate mongo) { this.mongo = mongo; }

    @Scheduled(fixedRate = 60_000)
    void forget() { recent.clear(); }

    public void record(boolean firstToday, boolean firstEver, String userAgent) {
        String ua = userAgent == null ? "" : userAgent.toLowerCase();
        if (ua.isBlank() || ua.matches(".*(bot|crawl|spider|slurp|preview|headless|monitor|curl|wget).*")) return;
        if (recent.merge(String.valueOf(AuditService.clientIp()), 1, Integer::sum) > MAX_PER_MINUTE) return;
        mongo.upsert(Query.query(Criteria.where("_id").is(LocalDate.now().toString())),
                new Update().inc("views", 1).inc("visitors", firstToday || firstEver ? 1 : 0).inc("newVisitors", firstEver ? 1 : 0), DAYS);
    }

    private static long n(Document d, String key) { return d.get(key) instanceof Number x ? x.longValue() : 0; }

    /** Different browsers that have ever visited. */
    public long total() {
        return mongo.findAll(Document.class, DAYS).stream().mapToLong(d -> n(d, "newVisitors")).sum();
    }

    public Map<String, Object> stats() {
        Map<String, Document> byDay = new HashMap<>();
        long total = 0;
        for (Document d : mongo.findAll(Document.class, DAYS)) { byDay.put(d.getString("_id"), d); total += n(d, "newVisitors"); }
        List<Map<String, Object>> days = new ArrayList<>();
        for (int i = 13; i >= 0; i--) {
            String day = LocalDate.now().minusDays(i).toString();
            Document d = byDay.getOrDefault(day, new Document());
            days.add(Map.of("day", day, "visitors", n(d, "visitors"), "views", n(d, "views")));
        }
        return Map.of("total", total, "days", days);
    }
}
