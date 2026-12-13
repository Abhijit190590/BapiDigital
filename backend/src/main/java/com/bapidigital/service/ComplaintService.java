package com.bapidigital.service;

import com.bapidigital.model.Complaint;
import com.bapidigital.repository.ComplaintRepository;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Grievance redressal: acknowledge within 48 hours, resolve within 30 days. */
@Service
public class ComplaintService {

    public static final List<String> CATEGORIES = List.of("ORDER", "PAYMENT", "PRODUCT", "DELIVERY", "REFUND", "PRIVACY", "OTHER");
    private static final List<String> STATUSES = List.of("OPEN", "ACKNOWLEDGED", "IN_PROGRESS", "RESOLVED", "CLOSED");

    private final ComplaintRepository repo;
    private final AuditService audit;
    private final SecureRandom random = new SecureRandom();
    /** Simple spam guard: max 5 complaints per IP per hour. */
    private final Map<String, List<Long>> recent = new ConcurrentHashMap<>();

    public ComplaintService(ComplaintRepository repo, AuditService audit) {
        this.repo = repo;
        this.audit = audit;
    }

    public record CreateRequest(String name, String email, String phone, String orderNumber,
                                String category, String subject, String message) {}

    private static String limit(String s, int n) {
        return s == null ? null : s.trim().substring(0, Math.min(n, s.trim().length()));
    }

    public Complaint create(CreateRequest r, String customerId) {
        String ip = String.valueOf(AuditService.clientIp());
        long now = System.currentTimeMillis();
        List<Long> times = recent.computeIfAbsent(ip, k -> Collections.synchronizedList(new ArrayList<>()));
        times.removeIf(t -> t < now - 3_600_000);
        if (times.size() >= 5) throw com.bapidigital.config.ApiException.tooMany("Too many complaints from this network. Please try again later.");
        if (r.name() == null || r.name().isBlank()) throw new IllegalArgumentException("Please enter your name");
        String email = CustomerService.cleanEmail(r.email());
        if (r.subject() == null || r.subject().isBlank()) throw new IllegalArgumentException("Please enter a subject");
        if (r.message() == null || r.message().trim().length() < 10) throw new IllegalArgumentException("Please describe the issue (at least 10 characters)");
        Complaint c = new Complaint();
        c.setTicket("GR-" + LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE) + "-" + (100000 + random.nextInt(900000)));
        c.setCustomerId(customerId);
        c.setName(limit(r.name(), 80));
        c.setEmail(email);
        c.setPhone(limit(r.phone(), 20));
        c.setOrderNumber(limit(r.orderNumber(), 40));
        c.setCategory(CATEGORIES.contains(r.category()) ? r.category() : "OTHER");
        c.setSubject(limit(r.subject(), 150));
        c.setMessage(limit(r.message(), 3000));
        c.setAcknowledgeBy(c.getCreatedAt().plusHours(48));
        c.setResolveBy(c.getCreatedAt().plusDays(30));
        times.add(now);
        c = repo.save(c);
        audit.recordAs("INFO", email, "COMPLAINT_FILED", c.getTicket());
        return c;
    }

    /** Public tracking: needs the ticket and the email used to file it. Internal notes are removed. */
    public Complaint track(String ticket, String email) {
        Complaint c = repo.findByTicket(ticket == null ? "" : ticket.trim().toUpperCase())
                .filter(x -> x.getEmail().equalsIgnoreCase(email == null ? "" : email.trim()))
                .orElseThrow(() -> new NoSuchElementException("No complaint found for this ticket and email"));
        c.getReplies().removeIf(Complaint.Reply::isInternal);
        c.setAssignedTo(null);
        return c;
    }

    public List<Complaint> forCustomer(String customerId) {
        List<Complaint> list = repo.findByCustomerIdOrderByCreatedAtDesc(customerId);
        list.forEach(c -> { c.getReplies().removeIf(Complaint.Reply::isInternal); c.setAssignedTo(null); });
        return list;
    }

    public List<Complaint> all() { return repo.findAllByOrderByCreatedAtDesc(); }

    /** Staff reply / status change / assignment. A public reply to an OPEN complaint acknowledges it. */
    public Complaint respond(String ticket, String status, String message, boolean internal, String assignTo, String by) {
        Complaint c = repo.findByTicket(ticket).orElseThrow(() -> new NoSuchElementException("Complaint not found"));
        if (message != null && !message.isBlank()) {
            Complaint.Reply r = new Complaint.Reply();
            r.setBy(by);
            r.setMessage(limit(message, 3000));
            r.setInternal(internal);
            c.getReplies().add(r);
            if (!internal && "OPEN".equals(c.getStatus())) status = status == null || "OPEN".equals(status) ? "ACKNOWLEDGED" : status;
        }
        if (assignTo != null) c.setAssignedTo(assignTo.isBlank() ? null : assignTo);
        if (status != null && !status.equals(c.getStatus())) {
            if (!STATUSES.contains(status)) throw new IllegalArgumentException("Unknown status");
            if ("RESOLVED".equals(status) && c.getReplies().stream().noneMatch(r -> !r.isInternal()))
                throw new IllegalArgumentException("Send the customer a reply explaining the resolution first");
            c.setStatus(status);
            if (c.getAcknowledgedAt() == null && !"OPEN".equals(status)) c.setAcknowledgedAt(LocalDateTime.now());
            if (Set.of("RESOLVED", "CLOSED").contains(status) && c.getResolvedAt() == null) c.setResolvedAt(LocalDateTime.now());
        }
        audit.info("COMPLAINT_UPDATED", ticket, c.getStatus());
        return repo.save(c);
    }

    /** Overdue complaints for the dashboard: not acknowledged in 48 h or not resolved in 30 days. */
    public Map<String, Long> slaStats() {
        LocalDateTime now = LocalDateTime.now();
        long open = 0, ackOverdue = 0, resolveOverdue = 0;
        for (Complaint c : repo.findAll()) {
            boolean closed = Set.of("RESOLVED", "CLOSED").contains(c.getStatus());
            if (!closed) open++;
            if (c.getAcknowledgedAt() == null && c.getAcknowledgeBy() != null && c.getAcknowledgeBy().isBefore(now)) ackOverdue++;
            if (!closed && c.getResolveBy() != null && c.getResolveBy().isBefore(now)) resolveOverdue++;
        }
        return Map.of("open", open, "ackOverdue", ackOverdue, "resolveOverdue", resolveOverdue);
    }
}
