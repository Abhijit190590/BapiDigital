package com.bapidigital.service;

import com.bapidigital.model.*;
import com.bapidigital.repository.*;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Data-protection duties beyond the account itself: who data is shared with (section 11), the privacy notice and its
 * languages (sections 5 and 6, rule 3), breaches (section 8(6), rule 7) and the owner's checklist.
 */
@Service
public class DpdpService {

    /** English and the 22 languages of the Eighth Schedule to the Constitution. */
    private static final Set<String> LANGUAGES = Set.of("en", "as", "bn", "brx", "doi", "gu", "hi", "kn", "ks", "kok", "mai", "ml",
            "mni", "mr", "ne", "or", "pa", "sa", "sat", "sd", "ta", "te", "ur");
    /** Things the software cannot see; the owner confirms them. */
    static final Set<String> CONFIRMABLE = Set.of("backups", "encryption", "staff", "translations");

    private final DpdpRecordRepository records;
    private final BreachRepository breaches;
    private final ClosedAccountRepository closed;
    private final CustomerRepository customers;
    private final OrderRepository orders;
    private final PrivacyService privacy;
    private final LegalService legal;
    private final AuditService audit;

    public DpdpService(DpdpRecordRepository records, BreachRepository breaches, ClosedAccountRepository closed, CustomerRepository customers,
                       OrderRepository orders, PrivacyService privacy, LegalService legal, AuditService audit) {
        this.records = records; this.breaches = breaches; this.closed = closed; this.customers = customers;
        this.orders = orders; this.privacy = privacy; this.legal = legal; this.audit = audit;
    }

    /** The services this site really uses. The owner fills in locations and agreements, and can add others. */
    DpdpRecord record() {
        return records.findById("main").orElseGet(() -> {
            DpdpRecord r = new DpdpRecord();
            r.setProcessors(new ArrayList<>(List.of(
                    DpdpRecord.Processor.of("Render", "Runs the store's server", "Everything you send to the store passes through it", "ALWAYS"),
                    DpdpRecord.Processor.of("MongoDB Atlas", "Stores the store's database", "Account, orders, returns, complaints and security records", "ALWAYS"),
                    DpdpRecord.Processor.of("Netlify", "Delivers the website's pages", "IP address and browser details; requests to the store pass through it", "ALWAYS"),
                    DpdpRecord.Processor.of("Razorpay", "Takes online payments and sends refunds", "Name, email, phone, order amount and the payment details you enter with Razorpay", "ONLINE"),
                    DpdpRecord.Processor.of("WhatsApp (Meta)", "Carries messages you choose to send us", "Your number and what is in the message, such as order and address", "WHATSAPP"),
                    DpdpRecord.Processor.of("Google", "Fonts on every page, and the map if you open it", "IP address and browser details", "PAGE"))));
            return r;
        });
    }

    // ---------- Notice ----------

    public Map<String, Object> notice() {
        BusinessInfo b = legal.info();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("version", LegalService.NOTICE_VERSION);
        m.put("contact", legal.dataContact());
        m.put("boardUrl", b.getBoardComplaintUrl());
        m.put("translations", record().getTranslations());
        m.put("processors", record().getProcessors().stream().map(p -> Map.of("name", str(p.getName()), "purpose", str(p.getPurpose()),
                "data", str(p.getData()), "location", str(p.getLocation()))).toList());
        m.put("deletionGraceDays", b.getDeletionGraceDays());
        m.put("orderRetentionDays", b.getOrderRetentionDays());
        m.put("complaintRetentionDays", b.getComplaintRetentionDays());
        return m;
    }

    private static String str(String s) { return s == null ? "" : s; }

    public DpdpRecord translate(String lang, String text) {
        if (!LANGUAGES.contains(lang)) throw new IllegalArgumentException("Unknown language");
        if (text != null && text.length() > 30_000) throw new IllegalArgumentException("The notice is too long");
        DpdpRecord r = record();
        if (text == null || text.isBlank()) r.getTranslations().remove(lang); else r.getTranslations().put(lang, text.trim());
        audit.info("NOTICE_TRANSLATION_SAVED", lang, null);
        return records.save(r);
    }

    // ---------- Right to access (section 11) ----------

    public Map<String, Object> summary(String customerId) {
        List<Order> mine = orders.findByCustomerIdOrderByCreatedAtDesc(customerId);
        boolean online = mine.stream().anyMatch(o -> "ONLINE".equals(o.getPaymentMethod()));
        boolean whatsapp = mine.stream().anyMatch(o -> "WHATSAPP".equals(o.getPaymentMethod()));
        List<Map<String, String>> shared = record().getProcessors().stream()
                .filter(p -> !"ONLINE".equals(p.getWhen()) || online).filter(p -> !"WHATSAPP".equals(p.getWhen()) || whatsapp)
                .map(p -> Map.of("name", str(p.getName()), "purpose", str(p.getPurpose()), "data", str(p.getData())))
                .collect(Collectors.toCollection(ArrayList::new));
        mine.stream().map(Order::getCourier).filter(c -> c != null && !c.isBlank()).map(String::trim).distinct()
                .forEach(c -> shared.add(Map.of("name", c, "purpose", "Delivered your order", "data", "Name, phone and delivery address")));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("activities", List.of(
                Map.of("what", "Account: name, email, phone, saved addresses, password (scrambled)", "why", "To sign you in and fill in your orders"),
                Map.of("what", "Orders: items, delivery or pickup details, payment status, invoices, returns", "why", "To deliver, invoice, refund and support your orders, and meet tax law"),
                Map.of("what", "Complaints and replies", "why", "To answer you"),
                Map.of("what", "Consents you gave or withdrew, with date and IP address", "why", "To prove what you agreed to"),
                Map.of("what", "Sign-ins and account changes, with IP address", "why", "To keep accounts secure")));
        m.put("sharedWith", shared);
        m.put("contact", legal.dataContact());
        return m;
    }

    public Map<String, Object> export(String customerId) {
        Map<String, Object> m = privacy.export(customerId);
        m.put("howItIsUsed", summary(customerId));
        return m;
    }

    // ---------- Breaches (section 8(6), rule 7) ----------

    private static void check(Breach b) {
        if (b.getNature() == null || b.getNature().isBlank()) throw new IllegalArgumentException("Describe what happened");
        if (b.getAwareAt() == null) throw new IllegalArgumentException("Enter when you found out");
        if (b.getAwareAt().isAfter(LocalDateTime.now().plusMinutes(5))) throw new IllegalArgumentException("The time you found out cannot be in the future");
        if (!b.isAllCustomers() && b.getAffectedEmails().isEmpty()) throw new IllegalArgumentException("List the affected customers' emails, or choose all customers");
    }

    public Breach createBreach(Breach b, String by) {
        b.setAffectedEmails(clean(b.getAffectedEmails()));
        check(b);
        b.setId(null); b.setCreatedAt(LocalDateTime.now()); b.setCreatedBy(by);
        b.setBoardToldAt(null); b.setBoardReportAt(null); b.setCustomersToldAt(null);
        b = breaches.save(b);
        audit.alert("BREACH_RECORDED", b.getId(), b.getNature());
        return b;
    }

    private static List<String> clean(List<String> emails) {
        return emails == null ? new ArrayList<>() : emails.stream().filter(Objects::nonNull).map(e -> e.trim().toLowerCase())
                .filter(e -> !e.isEmpty()).distinct().collect(Collectors.toCollection(ArrayList::new));
    }

    private Breach breach(String id) { return breaches.findById(id).orElseThrow(() -> new NoSuchElementException("Breach record not found")); }

    public Breach updateBreach(String id, Breach in) {
        Breach b = breach(id);
        in.setAffectedEmails(clean(in.getAffectedEmails()));
        check(in);
        in.setId(id); in.setCreatedAt(b.getCreatedAt()); in.setCreatedBy(b.getCreatedBy());
        in.setBoardToldAt(b.getBoardToldAt()); in.setBoardReportAt(b.getBoardReportAt()); in.setCustomersToldAt(b.getCustomersToldAt());
        audit.warn("BREACH_UPDATED", id, null);
        return breaches.save(in);
    }

    public Breach breachStep(String id, String step) {
        Breach b = breach(id);
        switch (step) {
            case "board-told" -> b.setBoardToldAt(LocalDateTime.now());
            case "board-report" -> b.setBoardReportAt(LocalDateTime.now());
            case "customers" -> {
                // Rule 7(1): nature, extent, timing, consequences, measures, safety steps and a contact
                if (blank(b.getExtent()) || b.getOccurredAt() == null || blank(b.getConsequences()) || blank(b.getMeasures()) || blank(b.getSafetySteps()))
                    throw new IllegalArgumentException("Fill in whose data, when it happened, what it may mean, what you did and what customers can do first");
                if (legal.dataContact().isEmpty()) throw new IllegalArgumentException("Add a data-protection contact in Business & legal first");
                b.setCustomersToldAt(LocalDateTime.now());
            }
            default -> throw new IllegalArgumentException("Unknown step");
        }
        audit.alert("BREACH_" + step.toUpperCase().replace('-', '_'), id, null);
        return breaches.save(b);
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }

    /** Notices shown in the customer's account for 90 days after they are sent. */
    public List<Map<String, Object>> noticesFor(String customerId) {
        Customer c = customers.findById(customerId).orElseThrow(() -> new NoSuchElementException("Customer not found"));
        List<Map<String, Object>> out = new ArrayList<>();
        for (Breach b : breaches.findAllByOrderByCreatedAtDesc()) {
            if (b.getCustomersToldAt() == null || b.getCustomersToldAt().isBefore(LocalDateTime.now().minusDays(90))) continue;
            // A leak can go on after it is found, so everyone who had an account when the notice went out is told
            if (b.isAllCustomers() ? c.getCreatedAt() != null && c.getCreatedAt().isAfter(b.getCustomersToldAt()) : !b.getAffectedEmails().contains(c.getEmail())) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("nature", b.getNature()); m.put("extent", b.getExtent()); m.put("occurredAt", b.getOccurredAt());
            m.put("consequences", b.getConsequences()); m.put("measures", b.getMeasures()); m.put("safetySteps", b.getSafetySteps());
            m.put("contact", legal.dataContact());
            out.add(m);
        }
        return out;
    }

    /** Emails of everyone affected, closed accounts included, so they can also be told outside the site. */
    public List<String> breachContacts(String id) {
        Breach b = breach(id);
        audit.warn("BREACH_CONTACTS_VIEWED", id, null);
        if (!b.isAllCustomers()) return b.getAffectedEmails();
        Set<String> all = new TreeSet<>();
        customers.findAll().forEach(c -> all.add(c.getEmail()));
        closed.findAll().forEach(c -> all.add(c.getAccount().getEmail()));
        return new ArrayList<>(all);
    }

    // ---------- Owner's page ----------

    public DpdpRecord saveProcessors(List<DpdpRecord.Processor> list) {
        if (list == null || list.size() > 50) throw new IllegalArgumentException("Too many entries");
        for (DpdpRecord.Processor p : list) {
            if (blank(p.getName()) || blank(p.getPurpose())) throw new IllegalArgumentException("Each service needs a name and a purpose");
            if (!Set.of("ALWAYS", "ONLINE", "WHATSAPP", "PAGE").contains(String.valueOf(p.getWhen()))) p.setWhen("ALWAYS");
        }
        DpdpRecord r = record();
        r.setProcessors(new ArrayList<>(list));
        audit.info("PROCESSORS_UPDATED", null, list.size() + " services");
        return records.save(r);
    }

    public DpdpRecord confirm(String key, boolean done, String by) {
        if (!CONFIRMABLE.contains(key)) throw new IllegalArgumentException("Unknown item");
        DpdpRecord r = record();
        if (done) {
            DpdpRecord.Confirmation c = new DpdpRecord.Confirmation();
            c.setBy(by);
            r.getConfirmations().put(key, c);
        } else r.getConfirmations().remove(key);
        audit.info(done ? "DPDP_CONFIRMED" : "DPDP_UNCONFIRMED", key, null);
        return records.save(r);
    }

    public Map<String, Object> overview() {
        DpdpRecord r = record();
        List<Customer> all = customers.findAll();
        LocalDateTime now = LocalDateTime.now();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("contact", legal.dataContact());
        m.put("boardUrl", legal.info().getBoardComplaintUrl());
        m.put("processors", r.getProcessors());
        m.put("confirmations", r.getConfirmations());
        m.put("translations", r.getTranslations());
        m.put("customers", all.size());
        m.put("customersWithNotice", all.stream().filter(c -> CustomerService.agreedToNotice(c) || CustomerService.dataWithdrawn(c)).count());
        m.put("deletionRequests", all.stream().filter(c -> c.getDeletionRequestedAt() != null).count());
        m.put("inactive", privacy.inactive().stream().map(c -> {
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("id", c.getId()); x.put("name", c.getName()); x.put("email", c.getEmail());
            x.put("lastSeen", PrivacyService.lastSeen(c)); x.put("noticeAt", c.getInactivityNoticeAt());
            return x;
        }).toList());
        m.put("closed", closed.findAll().stream().map(c -> {
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("id", c.getId()); x.put("closedAt", c.getClosedAt()); x.put("reason", c.getReason()); x.put("eraseAfter", c.getEraseAfter());
            return x;
        }).toList());
        List<Breach> list = breaches.findAllByOrderByCreatedAtDesc();
        m.put("breaches", list);
        m.put("breachesOverdue", list.stream().filter(b -> b.getBoardReportAt() == null && b.getAwareAt().plusHours(72).isBefore(now)).count());
        return m;
    }

    public Map<String, Object> inactiveNoticeSent(String id) {
        Customer c = privacy.inactive().stream().filter(x -> x.getId().equals(id)).findFirst()
                .orElseThrow(() -> new NoSuchElementException("This account is not inactive"));
        c.setInactivityNoticeAt(LocalDateTime.now());
        customers.save(c);
        audit.info("INACTIVITY_NOTICE_SENT", id, null);
        return Map.of("noticeAt", c.getInactivityNoticeAt());
    }

    /** A closed account may be opened only for a stated reason, such as a request from an authority. */
    public Map<String, Object> openClosed(String id, String reason) {
        if (blank(reason) || reason.trim().length() < 10) throw new IllegalArgumentException("Give the reason (at least 10 characters)");
        ClosedAccount c = closed.findById(id).orElseThrow(() -> new NoSuchElementException("Closed account not found"));
        audit.alert("CLOSED_ACCOUNT_OPENED", id, reason.trim());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("closedAccount", c);
        m.put("orders", orders.findByCustomerIdOrderByCreatedAtDesc(id));
        return m;
    }
}
