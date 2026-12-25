package com.bapidigital.service;

import org.bson.Document;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

/** Numbers that must never repeat, handed out by the database one at a time. */
@Component
public class Counters {

    private final MongoTemplate mongo;

    public Counters(MongoTemplate mongo) { this.mongo = mongo; }

    public long next(String name) {
        Document d = mongo.findAndModify(Query.query(Criteria.where("_id").is(name)), new Update().inc("n", 1L),
                FindAndModifyOptions.options().upsert(true).returnNew(true), Document.class, "counters");
        return ((Number) d.get("n")).longValue();
    }

    /** CGST Rules, rule 46(b): consecutive, unique within a financial year (April to March), at most 16 characters. */
    public String nextInvoice(LocalDate day) {
        String year = financialYear(day);
        return String.format("INV-%s-%05d", year, next("invoice-" + year));
    }

    /** 2026-12-25 is in "2627"; 2027-04-01 is in "2728". */
    static String financialYear(LocalDate day) {
        int start = day.getMonthValue() >= 4 ? day.getYear() : day.getYear() - 1;
        return String.format("%02d%02d", start % 100, (start + 1) % 100);
    }
}
