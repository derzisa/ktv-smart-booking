package com.ktv.common.enums;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** StaffRole 编码与 null 安全判定。 */
class StaffRoleTest {

    @Test
    void codesMatchDatabaseValues() {
        assertEquals(1, StaffRole.HEADQUARTER.code());
        assertEquals(2, StaffRole.STORE.code());
    }

    @Test
    void nullRoleIsNeitherHeadquarterNorStore() {
        assertFalse(StaffRole.isHeadquarter(null));
        assertFalse(StaffRole.isStore(null));
    }

    @Test
    void knownRolesAreRecognised() {
        assertTrue(StaffRole.isHeadquarter(1));
        assertFalse(StaffRole.isHeadquarter(2));
        assertTrue(StaffRole.isStore(2));
        assertFalse(StaffRole.isStore(1));
    }

    @Test
    void unknownRolesAreRejected() {
        assertFalse(StaffRole.isHeadquarter(0));
        assertFalse(StaffRole.isHeadquarter(99));
        assertFalse(StaffRole.isStore(0));
        assertFalse(StaffRole.isStore(99));
    }
}
