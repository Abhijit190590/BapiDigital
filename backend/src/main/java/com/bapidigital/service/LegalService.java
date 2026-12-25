package com.bapidigital.service;

import com.bapidigital.model.BusinessInfo;
import com.bapidigital.model.PolicyDocument;
import com.bapidigital.repository.BusinessInfoRepository;
import com.bapidigital.repository.PolicyRepository;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;

/** Business identity, store rules and versioned legal policies. */
@Service
public class LegalService {

    /** Raise this when the text in frontend/js/notice.js changes: customers are then shown the notice again. */
    public static final int NOTICE_VERSION = 1;

    private final BusinessInfoRepository infoRepo;
    private final PolicyRepository policyRepo;
    private final AuditService audit;

    public LegalService(BusinessInfoRepository infoRepo, PolicyRepository policyRepo, AuditService audit) {
        this.infoRepo = infoRepo;
        this.policyRepo = policyRepo;
        this.audit = audit;
    }

    public BusinessInfo info() {
        return infoRepo.findById("main").orElseGet(BusinessInfo::new);
    }

    /** Who answers questions about personal data: the data contact, else the grievance officer. Empty if neither is set. */
    public Map<String, String> dataContact() {
        BusinessInfo b = info();
        boolean own = notBlank(b.getDataContactEmail()) || notBlank(b.getDataContactPhone());
        String name = own ? b.getDataContactName() : b.getGrievanceOfficerName();
        String email = own ? b.getDataContactEmail() : b.getGrievanceOfficerEmail();
        String phone = own ? b.getDataContactPhone() : b.getGrievanceOfficerPhone();
        Map<String, String> m = new LinkedHashMap<>();
        if (!notBlank(email) && !notBlank(phone)) return m;
        if (notBlank(name)) m.put("name", name.trim());
        if (notBlank(email)) m.put("email", email.trim());
        if (notBlank(phone)) m.put("phone", phone.trim());
        return m;
    }

    private static boolean notBlank(String s) { return s != null && !s.isBlank(); }

    public BusinessInfo updateInfo(BusinessInfo in, String by) {
        if (in.getEmail() != null && !in.getEmail().isBlank()) CustomerService.cleanEmail(in.getEmail());
        if (in.getGrievanceOfficerEmail() != null && !in.getGrievanceOfficerEmail().isBlank())
            CustomerService.cleanEmail(in.getGrievanceOfficerEmail());
        if (notBlank(in.getDataContactEmail())) CustomerService.cleanEmail(in.getDataContactEmail());
        if (notBlank(in.getBoardComplaintUrl()) && !in.getBoardComplaintUrl().trim().matches("https://[\\w.-]+(/\\S*)?"))
            throw new IllegalArgumentException("The Board link must start with https://");
        if (in.getGstin() != null && !in.getGstin().isBlank()
                && !in.getGstin().trim().toUpperCase().matches("\\d{2}[A-Z]{5}\\d{4}[A-Z][A-Z\\d]Z[A-Z\\d]")) {
            throw new IllegalArgumentException("GSTIN does not look valid (15 characters, e.g. 19ABCDE1234F1Z5)");
        }
        if (in.getGstin() != null) in.setGstin(in.getGstin().trim().toUpperCase());
        ProductService.checkMoney(in.getShippingFee(), "Shipping fee");
        ProductService.checkMoney(in.getFreeShippingAbove(), "Free shipping threshold");
        nonNegative(in.getShippingFee(), "Shipping fee");
        nonNegative(in.getFreeShippingAbove(), "Free shipping threshold");
        range(in.getReturnWindowDays(), 0, 90, "Return window");
        range(in.getOrderRetentionDays(), 365, 3650, "Order retention");
        range(in.getAuditRetentionDays(), 365, 3650, "Audit log retention"); // rule 8(3): at least one year
        range(in.getComplaintRetentionDays(), 365, 3650, "Complaint retention");
        range(in.getInactiveAccountDays(), 365, 3650, "Unused account period");
        range(in.getDeletionGraceDays(), 0, 30, "Deletion grace period");
        if (!in.isOnlinePaymentEnabled() && !in.isCodEnabled() && !in.isWhatsappOrderEnabled())
            throw new IllegalArgumentException("Enable at least one way to order");
        in.setId("main");
        in.setUpdatedAt(LocalDateTime.now());
        in.setUpdatedBy(by);
        audit.info("BUSINESS_INFO_UPDATED", "main", null);
        return infoRepo.save(in);
    }

    private static void nonNegative(Double v, String what) {
        if (v != null && (v < 0 || v > 100000)) throw new IllegalArgumentException(what + " must be between 0 and 100000");
    }

    private static void range(Integer v, int min, int max, String what) {
        if (v == null || v < min || v > max) throw new IllegalArgumentException(what + " must be between " + min + " and " + max + " days");
    }

    /** Latest version of each published policy (without content), for links and consent checks. */
    public List<Map<String, Object>> currentPolicies() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (String t : PolicyDocument.TYPES) {
            policyRepo.findFirstByTypeOrderByVersionDesc(t).ifPresent(p -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("type", p.getType());
                m.put("version", p.getVersion());
                m.put("title", p.getTitle());
                m.put("effectiveFrom", p.getEffectiveFrom());
                m.put("requiresReconsent", p.isRequiresReconsent());
                out.add(m);
            });
        }
        return out;
    }

    public Optional<PolicyDocument> current(String type) {
        return policyRepo.findFirstByTypeOrderByVersionDesc(type.toUpperCase());
    }

    public Integer currentVersion(String type) {
        return current(type).map(PolicyDocument::getVersion).orElse(null);
    }

    public PolicyDocument version(String type, int v) {
        return policyRepo.findByTypeAndVersion(type.toUpperCase(), v)
                .orElseThrow(() -> new NoSuchElementException("Policy version not found"));
    }

    public List<PolicyDocument> history(String type) {
        return policyRepo.findByTypeOrderByVersionDesc(type.toUpperCase());
    }

    /** Publishes a new version; earlier versions stay unchanged. */
    public PolicyDocument publish(String type, String title, String content, String changeSummary,
                                  boolean requiresReconsent, String by) {
        String t = type == null ? "" : type.toUpperCase();
        if (!PolicyDocument.TYPES.contains(t)) throw new IllegalArgumentException("Unknown policy type");
        if (content == null || content.isBlank()) throw new IllegalArgumentException("Policy text is required");
        if (content.length() > 100_000) throw new IllegalArgumentException("Policy text is too long");
        PolicyDocument p = new PolicyDocument();
        p.setType(t);
        p.setVersion(current(t).map(x -> x.getVersion() + 1).orElse(1));
        p.setTitle(title == null || title.isBlank() ? t : title.trim());
        p.setContent(content);
        p.setChangeSummary(changeSummary);
        p.setRequiresReconsent(requiresReconsent && ("TERMS".equals(t) || "PRIVACY".equals(t)));
        p.setEffectiveFrom(LocalDateTime.now());
        p.setPublishedBy(by);
        p = policyRepo.save(p);
        audit.info("POLICY_PUBLISHED", p.getId(), t + " v" + p.getVersion());
        return p;
    }
}
