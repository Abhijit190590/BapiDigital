package com.bapidigital.service;

import com.bapidigital.model.*;
import com.bapidigital.repository.*;
import com.bapidigital.security.JwtTokenProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Duties under the DPDP Act 2023 and DPDP Rules 2025. */
class DpdpTest {

    private final CustomerRepository customers = mock(CustomerRepository.class);
    private final OrderRepository orders = mock(OrderRepository.class);
    private final ComplaintRepository complaints = mock(ComplaintRepository.class);
    private final ReturnRequestRepository returns = mock(ReturnRequestRepository.class);
    private final ClosedAccountRepository closed = mock(ClosedAccountRepository.class);
    private final LegalService legal = mock(LegalService.class);
    private final AuditService audit = mock(AuditService.class);
    private CustomerService service;
    private PrivacyService privacy;
    private Customer c;

    @BeforeEach
    void setUp() {
        when(legal.info()).thenReturn(new BusinessInfo());
        when(legal.current(any())).thenReturn(Optional.empty());
        when(customers.save(any())).thenAnswer(i -> i.getArgument(0));
        service = new CustomerService(customers, new BCryptPasswordEncoder(4), mock(JwtTokenProvider.class), mock(LoginAttemptService.class), audit, legal);
        privacy = new PrivacyService(customers, orders, returns, complaints, mock(AuditLogRepository.class), closed, legal, audit);
        c = new Customer();
        c.setId("c1"); c.setEmail("a@example.com"); c.setName("A"); c.setLastLoginAt(LocalDateTime.now().minusDays(10));
        when(customers.findById("c1")).thenReturn(Optional.of(c));
    }

    private Object register(boolean terms, boolean data, boolean adult) {
        return service.register("A", "new@example.com", null, "Passw0rd1", terms, data, adult, false, "or");
    }

    @Test
    void registrationNeedsSeparateConsentAndAnAdult() {
        assertThrows(IllegalArgumentException.class, () -> register(true, false, true));
        assertThrows(IllegalArgumentException.class, () -> register(true, true, false));
        assertThrows(IllegalArgumentException.class, () -> register(false, true, true));
        Customer made = (Customer) ((Map<?, ?>) register(true, true, true)).get("customer");
        var data = made.getConsents().stream().filter(r -> "DATA".equals(r.getType())).findFirst().orElseThrow();
        assertEquals("or", data.getLanguage());
        assertEquals(LegalService.NOTICE_VERSION, data.getPolicyVersion());
        assertFalse(made.isMarketingOptIn());
    }

    @Test
    void withdrawingConsentStopsOffersAndStartsClosingAndCanBeUndone() {
        c.setMarketingOptIn(true);
        assertEquals("DATA", service.pendingPolicies("c1").get(0).get("type")); // older customers are shown the notice
        service.setConsent("c1", "DATA", false, "en");
        assertNotNull(c.getDeletionRequestedAt());
        assertFalse(c.isMarketingOptIn());
        assertThrows(IllegalArgumentException.class, () -> service.setConsent("c1", "MARKETING", true, null));
        service.setConsent("c1", "DATA", true, "en");
        assertNull(c.getDeletionRequestedAt());
        assertTrue(service.pendingPolicies("c1").isEmpty());
    }

    private Order order(String status, LocalDateTime at, double total) {
        Order o = new Order();
        o.setStatus(status); o.setCreatedAt(at); o.setUpdatedAt(at); o.setTotal(total); o.setCustomerId("c1");
        o.setCustomerName("A"); o.setCustomerPhone("9876543210");
        return o;
    }

    @Test
    void closingKeepsDataLockedForAYearAfterTheLastActivity() {
        LocalDateTime last = LocalDateTime.now().minusDays(3);
        Order o = order("DELIVERED", last, 500);
        when(orders.findByCustomerIdOrderByCreatedAtDesc("c1")).thenReturn(List.of(o));
        ClosedAccount a = privacy.close("c1", "REQUESTED", "system");
        assertEquals(last.plusDays(365), a.getEraseAfter());
        verify(customers).delete(c);
        assertTrue(o.isRestricted());
        assertEquals("9876543210", o.getCustomerPhone());               // still stored
        assertNull(PrivacyService.hideClosed(o).getCustomerPhone());     // but not shown to staff
    }

    @Test
    void accountWithAnOpenOrderIsNotClosed() {
        when(orders.findByCustomerIdOrderByCreatedAtDesc("c1")).thenReturn(List.of(order("SHIPPED", LocalDateTime.now(), 500)));
        assertThrows(IllegalArgumentException.class, () -> privacy.close("c1", "REQUESTED", "system"));
        verify(customers, never()).delete(any());
    }

    @Test
    void retentionErasesOnlyDueAccountsAndClosesUnusedOnesOnlyAfterNotice() {
        ClosedAccount due = new ClosedAccount();
        due.setId("old"); due.setAccount(new Customer());
        Order small = order("DELIVERED", LocalDateTime.now().minusDays(400), 500), big = order("DELIVERED", LocalDateTime.now().minusDays(400), 60_000);
        when(closed.findByEraseAfterBefore(any())).thenReturn(List.of(due));
        when(orders.findByCustomerIdOrderByCreatedAtDesc("old")).thenReturn(List.of(small, big));
        c.setLastLoginAt(LocalDateTime.now().minusDays(1200));
        when(customers.findAll()).thenReturn(List.of(c));

        assertEquals(0, privacy.runRetention().get("accountsClosed")); // no notice sent yet
        assertEquals("Deleted user", small.getCustomerName());
        assertEquals("A", big.getCustomerName());                      // large invoices must keep the buyer's name
        verify(closed).delete(due);

        c.setInactivityNoticeAt(LocalDateTime.now().minusHours(47));
        assertEquals(0, privacy.runRetention().get("accountsClosed"));
        c.setInactivityNoticeAt(LocalDateTime.now().minusHours(49));
        assertEquals(1, privacy.runRetention().get("accountsClosed"));
    }

    @Test
    void contactDetailsAreMasked() {
        assertEquals("a•••@example.com", PrivacyService.maskEmail("abc@example.com"));
        assertEquals("•••••• 3210", PrivacyService.maskPhone("9876543210"));
    }

    @Test
    void weakPasswordsAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> PasswordPolicy.check("Password123"));
        assertThrows(IllegalArgumentException.class, () -> PasswordPolicy.check("a1".repeat(40)));
        assertThrows(IllegalArgumentException.class, () -> PasswordPolicy.checkStaff("Short-12"));
        PasswordPolicy.checkStaff("Longer-one-12");
    }
}
