package com.bapidigital.service;

import com.bapidigital.config.ApiException;
import com.bapidigital.model.Customer;
import com.bapidigital.repository.CustomerRepository;
import com.bapidigital.security.JwtTokenProvider;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.NoSuchElementException;

/** Customer registration, login and profile. */
@Service
public class CustomerService {

    private final CustomerRepository repo;
    private final PasswordEncoder encoder;
    private final JwtTokenProvider jwt;
    private final LoginAttemptService attempts;
    private final String nobody;
    private final AuditService audit;
    private final LegalService legal;

    public CustomerService(CustomerRepository repo, PasswordEncoder encoder, JwtTokenProvider jwt,
                           LoginAttemptService attempts, AuditService audit, LegalService legal) {
        this.legal = legal;
        this.repo = repo;
        this.encoder = encoder;
        this.jwt = jwt;
        this.attempts = attempts;
        this.nobody = encoder.encode(java.util.UUID.randomUUID().toString());
        this.audit = audit;
    }

    public Customer get(String id) {
        return repo.findById(id).orElseThrow(() -> new NoSuchElementException("Customer not found"));
    }

    private Map<String, Object> session(Customer c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("token", jwt.generateToken(c.getId(), "CUSTOMER", JwtTokenProvider.CUSTOMER, c.getTokenVersion()));
        m.put("customer", c);
        return m;
    }

    static String cleanEmail(String email) {
        String e = email == null ? "" : email.trim().toLowerCase();
        if (!e.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+") || e.length() > 120) {
            throw new IllegalArgumentException("Please enter a valid email address");
        }
        return e;
    }

    static String cleanPhone(String phone) {
        String p = phone == null ? "" : phone.replaceAll("[\\s()-]", "");
        if (!p.matches("\\+?\\d{10,13}")) throw new IllegalArgumentException("Please enter a valid phone number");
        return p;
    }

    /** Creates an account. Terms, consent to data use and being an adult are separate answers; marketing is optional. */
    public Map<String, Object> register(String name, String email, String phone, String password,
                                        boolean acceptTerms, boolean dataConsent, boolean adult, boolean marketingOptIn, String language) {
        // DPDP Act section 9: a child's data needs a parent's verified consent, so accounts are for adults only
        if (!adult) throw new IllegalArgumentException("Accounts are for people aged 18 or older. A parent can order with their own account.");
        if (!dataConsent) throw new IllegalArgumentException("We need your consent to use your details for your account and orders");
        if (!acceptTerms) throw new IllegalArgumentException("Please accept the Terms & Conditions");
        if (name == null || name.isBlank() || name.length() > 80) throw new IllegalArgumentException("Please enter your name");
        String e = cleanEmail(email);
        PasswordPolicy.check(password);
        if (repo.findByEmail(e).isPresent()) throw ApiException.conflict("An account with this email already exists. Please log in.");
        Customer c = new Customer();
        c.setName(name.trim());
        c.setEmail(e);
        c.setPhone(phone == null || phone.isBlank() ? null : cleanPhone(phone));
        c.setPasswordHash(encoder.encode(password));
        c.setMarketingOptIn(marketingOptIn);
        // Record the versions actually in force now, not what the browser claims
        c.getConsents().add(consent("TERMS", legal.currentVersion("TERMS"), true));
        c.getConsents().add(consent("PRIVACY", legal.currentVersion("PRIVACY"), true));
        c.getConsents().add(noticeConsent(true, language));
        c.getConsents().add(consent("ADULT", null, true));
        c.getConsents().add(consent("MARKETING", null, marketingOptIn));
        c.setLastLoginAt(LocalDateTime.now());
        try { c = repo.save(c); } // the same email twice in one moment: the database accepts one
        catch (DuplicateKeyException x) { throw ApiException.conflict("An account with this email already exists. Please log in."); }
        audit.recordAs("INFO", e, "CUSTOMER_REGISTERED", null);
        return session(c);
    }

    public Map<String, Object> login(String email, String password) {
        String e = email == null ? "" : email.trim().toLowerCase();
        String key = "customer:" + e;
        attempts.checkAllowed(key);
        Customer c = repo.findByEmail(e).orElse(null);
        // An unknown email is checked against a dummy so that it takes just as long
        boolean known = c != null && c.getPasswordHash() != null;
        if (!encoder.matches(password, known ? c.getPasswordHash() : nobody) || !known) {
            attempts.failed(key, "CUSTOMER");
            throw ApiException.unauthorized("Invalid email or password");
        }
        if (!c.isActive()) throw ApiException.forbidden("This account has been suspended. Please contact support.");
        attempts.succeeded(key);
        c.setInactivityNoticeAt(null);
        audit.recordAs("INFO", e, "CUSTOMER_LOGIN", null);
        c.setLastLoginAt(LocalDateTime.now());
        return session(repo.save(c));
    }

    /** Policies (TERMS / PRIVACY) whose current version asks for re-acceptance and this customer has not accepted. */
    public java.util.List<Map<String, Object>> pendingPolicies(String id) {
        Customer c = get(id);
        java.util.List<Map<String, Object>> out = new java.util.ArrayList<>();
        if (!agreedToNotice(c) && !dataWithdrawn(c))
            out.add(Map.of("type", "DATA", "version", LegalService.NOTICE_VERSION, "title", "Privacy notice"));
        for (String t : new String[]{"TERMS", "PRIVACY"}) {
            legal.current(t).filter(p -> p.isRequiresReconsent()).ifPresent(p -> {
                boolean accepted = c.getConsents().stream().anyMatch(r -> t.equals(r.getType()) && r.isGranted()
                        && r.getPolicyVersion() != null && r.getPolicyVersion() >= p.getVersion());
                if (!accepted) out.add(Map.of("type", t, "version", p.getVersion(), "title", p.getTitle()));
            });
        }
        return out;
    }

    private static java.util.Optional<Customer.ConsentRecord> latest(Customer c, String type) {
        return c.getConsents().stream().filter(r -> type.equals(r.getType())).reduce((a, b) -> b);
    }

    /** True when the customer agreed to the privacy notice as it reads today. */
    static boolean agreedToNotice(Customer c) {
        return latest(c, "DATA").filter(r -> r.isGranted() && r.getPolicyVersion() != null
                && r.getPolicyVersion() >= LegalService.NOTICE_VERSION).isPresent();
    }

    static boolean dataWithdrawn(Customer c) { return latest(c, "DATA").filter(r -> !r.isGranted()).isPresent(); }

    static Customer.ConsentRecord noticeConsent(boolean granted, String language) {
        Customer.ConsentRecord r = consent("DATA", LegalService.NOTICE_VERSION, granted);
        r.setLanguage(language != null && language.matches("[a-z]{2,3}") ? language : "en");
        return r;
    }

    static Customer.ConsentRecord consent(String type, Integer version, boolean granted) {
        Customer.ConsentRecord r = new Customer.ConsentRecord();
        r.setType(type);
        r.setPolicyVersion(version);
        r.setGranted(granted);
        r.setIp(AuditService.clientIp());
        return r;
    }

    /** Data correction: name, phone and saved addresses. */
    public Customer updateProfile(String id, String name, String phone, java.util.List<Customer.Address> addresses) {
        Customer c = get(id);
        if (name != null) {
            if (name.isBlank() || name.length() > 80) throw new IllegalArgumentException("Please enter your name");
            c.setName(name.trim());
        }
        if (phone != null) c.setPhone(phone.isBlank() ? null : cleanPhone(phone));
        if (addresses != null) {
            if (addresses.size() > 5) throw new IllegalArgumentException("You can save up to 5 addresses");
            for (Customer.Address a : addresses) validateAddress(a);
            c.setAddresses(addresses);
        }
        audit.info("CUSTOMER_PROFILE_UPDATED", id, null);
        return repo.save(c);
    }

    public static void validateAddress(Customer.Address a) {
        if (a == null || blank(a.getName()) || blank(a.getLine1()) || blank(a.getCity()) || blank(a.getState())
                || a.getPincode() == null || !a.getPincode().matches("\\d{6}")) {
            throw new IllegalArgumentException("Address needs name, address line, city, state and a 6-digit PIN code");
        }
        ProductService.tooLong(a.getLabel(), 40, "Address label");
        ProductService.tooLong(a.getName(), 80, "Name");
        ProductService.tooLong(a.getLine1(), 200, "Address line");
        ProductService.tooLong(a.getLine2(), 200, "Address line 2");
        ProductService.tooLong(a.getCity(), 80, "City");
        ProductService.tooLong(a.getState(), 80, "State");
        if (a.getPhone() != null && !a.getPhone().isBlank()) a.setPhone(cleanPhone(a.getPhone()));
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }

    public Map<String, Object> changePassword(String id, String oldPassword, String newPassword) {
        Customer c = get(id);
        attempts.checkConfirm(id);
        if (oldPassword == null || !encoder.matches(oldPassword, c.getPasswordHash())) {
            attempts.confirmFailed(id);
            audit.warn("CUSTOMER_PASSWORD_CHANGE_FAILED", id, "Wrong current password");
            throw new IllegalArgumentException("Current password is incorrect");
        }
        PasswordPolicy.check(newPassword);
        c.setPasswordHash(encoder.encode(newPassword));
        c.setTokenVersion(c.getTokenVersion() + 1);
        audit.info("CUSTOMER_PASSWORD_CHANGED", id, null);
        return session(repo.save(c));
    }

    /** Data correction: the sign-in email. The password is asked again because the email is how the account is reached. */
    public Customer changeEmail(String id, String password, String email) {
        Customer c = get(id);
        attempts.checkConfirm(id);
        if (password == null || !encoder.matches(password, c.getPasswordHash())) {
            attempts.confirmFailed(id);
            audit.warn("CUSTOMER_EMAIL_CHANGE_FAILED", id, "Wrong password");
            throw new IllegalArgumentException("Password is incorrect");
        }
        String e = cleanEmail(email);
        if (e.equals(c.getEmail())) return c;
        if (repo.findByEmail(e).isPresent()) throw ApiException.conflict("Another account already uses this email");
        c.setEmail(e);
        try { c = repo.save(c); }
        catch (DuplicateKeyException x) { throw ApiException.conflict("Another account already uses this email"); }
        audit.info("CUSTOMER_EMAIL_CHANGED", id, null);
        return c;
    }

    public Customer setNominee(String id, Customer.Nominee n) {
        Customer c = get(id);
        if (n == null || blank(n.getName())) c.setNominee(null);
        else {
            if (n.getName().length() > 80 || blank(n.getContact()) || n.getContact().length() > 120
                    || (n.getRelation() != null && n.getRelation().length() > 60))
                throw new IllegalArgumentException("Enter the person's name and their email or phone");
            n.setAt(LocalDateTime.now());
            c.setNominee(n);
        }
        audit.info(c.getNominee() == null ? "NOMINEE_REMOVED" : "NOMINEE_SAVED", id, null);
        return repo.save(c);
    }

    /** Signs the customer out on every device. */
    public void logoutEverywhere(String id) {
        Customer c = get(id);
        c.setTokenVersion(c.getTokenVersion() + 1);
        repo.save(c);
    }

    /**
     * Consent management; the history is kept. Withdrawing DATA stops new orders and offers at once and starts
     * closing the account (DPDP Act, sections 6(4) to 6(6) and 8(7)). Granting it again before then undoes that.
     */
    public Customer setConsent(String id, String type, boolean granted, String language) {
        if (!java.util.Set.of("DATA", "MARKETING", "COOKIES").contains(type)) throw new IllegalArgumentException("Unknown consent");
        Customer c = get(id);
        // The same answer again adds nothing to the record
        boolean again = latest(c, type).filter(r -> r.isGranted() == granted).isPresent();
        if (again && (!"DATA".equals(type) || !granted || agreedToNotice(c) && c.getDeletionRequestedAt() == null)) return c;
        c.getConsents().add("DATA".equals(type) ? noticeConsent(granted, language) : consent(type, null, granted));
        if ("DATA".equals(type)) {
            c.setDeletionRequestedAt(granted ? null : LocalDateTime.now());
            if (!granted && c.isMarketingOptIn()) {
                c.setMarketingOptIn(false);
                c.getConsents().add(consent("MARKETING", null, false));
            }
        }
        if ("MARKETING".equals(type) && granted && dataWithdrawn(c))
            throw new IllegalArgumentException("Agree to the use of your data first");
        if ("MARKETING".equals(type)) c.setMarketingOptIn(granted);
        audit.info("CONSENT_" + (granted ? "GRANTED" : "WITHDRAWN"), id, type);
        return repo.save(c);
    }

    /** Records acceptance of a new policy version (shown to the customer after a policy update). */
    public Customer acceptPolicy(String id, String type, int version) {
        if (!"TERMS".equals(type) && !"PRIVACY".equals(type)) throw new IllegalArgumentException("Unknown policy");
        Customer c = get(id);
        if (!Integer.valueOf(version).equals(legal.currentVersion(type)))
            throw new IllegalArgumentException("This is not the current version of the policy. Reload the page to read it.");
        if (latest(c, type).filter(r -> r.isGranted() && Integer.valueOf(version).equals(r.getPolicyVersion())).isPresent()) return c;
        c.getConsents().add(consent(type, version, true));
        audit.info("POLICY_ACCEPTED", id, type + " v" + version);
        return repo.save(c);
    }
}
