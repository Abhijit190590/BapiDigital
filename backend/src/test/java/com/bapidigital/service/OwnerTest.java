package com.bapidigital.service;

import com.bapidigital.model.AdminUser;
import com.bapidigital.repository.AdminUserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** One owner, set on the server, that nobody can remove; other staff can be deleted. */
class OwnerTest {

    private final Map<String, AdminUser> db = new LinkedHashMap<>();
    private final AdminUserRepository repo = mock(AdminUserRepository.class);
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private final StaffService staff = new StaffService(repo, encoder, mock(AuditService.class));

    @BeforeEach
    void setUp() {
        when(repo.findAll()).thenAnswer(i -> new ArrayList<>(db.values()));
        when(repo.findById(any())).thenAnswer(i -> Optional.ofNullable(db.get(i.<String>getArgument(0))));
        when(repo.findByUsername(any())).thenAnswer(i -> db.values().stream().filter(u -> u.getUsername().equals(i.getArgument(0))).findFirst());
        when(repo.save(any())).thenAnswer(i -> {
            AdminUser u = i.getArgument(0);
            if (u.getId() == null) u.setId("id" + db.size());
            db.put(u.getId(), u);
            return u;
        });
        doAnswer(i -> db.remove(i.<AdminUser>getArgument(0).getId())).when(repo).delete(any());
        AdminUser old = new AdminUser();
        old.setId("old"); old.setUsername("admin"); old.setRole(AdminUser.OWNER); old.setPassword(encoder.encode("Something-Old-1"));
        db.put("old", old);
        staff.applyOwnerSetting(" Bapi ", "Owner-Test-2468");
    }

    private AdminUser bapi() { return repo.findByUsername("Bapi").orElseThrow(); }

    @Test
    void settingsMakeTheOnlyOwner() {
        assertEquals(AdminUser.OWNER, bapi().getRole());
        assertTrue(encoder.matches("Owner-Test-2468", bapi().getPassword()));
        assertFalse(db.get("old").isActive());
        assertNotEquals(AdminUser.OWNER, db.get("old").getRole());
    }

    @Test
    void ownerCannotBeChangedDisabledOrDeleted() {
        String id = bapi().getId();
        for (String by : List.of("Bapi", "admin")) {
            assertThrows(IllegalArgumentException.class, () -> staff.update(id, AdminUser.MANAGER, null, null, by));
            assertThrows(IllegalArgumentException.class, () -> staff.update(id, null, false, null, by));
            assertThrows(IllegalArgumentException.class, () -> staff.delete(id, by));
        }
        assertEquals(AdminUser.OWNER, bapi().getRole());
        assertTrue(bapi().isActive());
    }

    @Test
    void nobodyElseCanBecomeOwner() {
        assertThrows(IllegalArgumentException.class, () -> staff.create("second", "S", AdminUser.OWNER, "Another-One-1"));
        assertThrows(IllegalArgumentException.class, () -> staff.update("old", AdminUser.OWNER, null, null, "Bapi"));
    }

    @Test
    void ownerDeletesStaffAndTheirSignInDoesNotFitANewAccount() {
        AdminUser helper = staff.create("helper", "H", AdminUser.SUPPORT, "Helper-Pass-1");
        assertTrue(helper.getTokenVersion() > 0);
        staff.delete(helper.getId(), "Bapi");
        staff.delete("old", "Bapi");
        assertEquals(List.of("Bapi"), db.values().stream().map(AdminUser::getUsername).toList());
    }

    @Test
    void restartKeepsAPasswordChangedInTheAdminUntilTheSettingChanges() {
        staff.update(bapi().getId(), null, null, "Changed-Later-3", "Bapi");
        int version = bapi().getTokenVersion();
        staff.applyOwnerSetting("Bapi", "Owner-Test-2468");
        assertTrue(encoder.matches("Changed-Later-3", bapi().getPassword()));
        assertEquals(version, bapi().getTokenVersion());
        staff.applyOwnerSetting("Bapi", "Reset-On-Render-4");
        assertTrue(encoder.matches("Reset-On-Render-4", bapi().getPassword()));
    }

    @Test
    void refusedSettingsChangeNothing() {
        db.clear();
        AdminUser old = new AdminUser();
        old.setId("old"); old.setUsername("admin"); old.setRole(AdminUser.OWNER);
        db.put("old", old);
        staff.applyOwnerSetting("Bapi", "short1");
        staff.applyOwnerSetting("Bapi", "");
        staff.applyOwnerSetting("", "Owner-Test-2468");
        staff.applyOwnerSetting(null, null);
        assertEquals(1, db.size());
        assertTrue(old.isActive());
        assertEquals(AdminUser.OWNER, old.getRole());
        assertThrows(IllegalArgumentException.class, () -> staff.delete("old", "admin"));
    }
}
