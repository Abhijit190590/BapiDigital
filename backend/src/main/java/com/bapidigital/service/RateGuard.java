package com.bapidigital.service;

import com.bapidigital.config.ApiException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Limits public forms per hour. The visitor's address can be faked by the caller, so there is a second,
 * higher limit on the address that really connected, which cannot. Counts are held in memory only.
 */
@Service
public class RateGuard {

    private final Map<String, Integer> hits = new ConcurrentHashMap<>();

    @Scheduled(fixedRate = 3_600_000)
    void forget() { hits.clear(); }

    public void check(String form, int perVisitor, int perNetwork) {
        if (hits.merge(form + ":net:" + AuditService.networkIp(), 1, Integer::sum) > perNetwork
                || hits.merge(form + ":ip:" + AuditService.clientIp(), 1, Integer::sum) > perVisitor)
            throw ApiException.tooMany("Too many requests from this network. Please try again in an hour.");
    }
}
