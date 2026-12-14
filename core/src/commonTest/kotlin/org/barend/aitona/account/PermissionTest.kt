package org.barend.aitona.account

import org.barend.aitona.account.Permission.EDIT
import org.barend.aitona.account.Permission.MANAGE_USERS
import org.barend.aitona.account.Permission.UPLOAD_MEDIA
import org.barend.aitona.account.Permission.VIEW
import org.barend.aitona.account.Permission.VIEW_MEDIA
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PermissionTest {
    @Test
    fun aPermissionOfALaterServiceIsSkipped() {
        val me = Json.decodeFromString<MeResponse>("""{"email":"john@example.com","name":"John","permissions":["VIEW","FUTURE"]}""")
        assertEquals(setOf(VIEW), me.permissions)
        assertEquals(me, Json.decodeFromString<MeResponse>(Json.encodeToString(me)))
    }

    @Test
    fun everyUserMayView() = assertEquals(setOf(VIEW, VIEW_MEDIA), permissionsOf(false, false, false))

    @Test
    fun booleansAddTheirPermission() {
        assertEquals(setOf(VIEW, VIEW_MEDIA, EDIT), permissionsOf(true, false, false))
        assertEquals(setOf(VIEW, VIEW_MEDIA, UPLOAD_MEDIA), permissionsOf(false, true, false))
    }

    @Test
    fun onlyAnAdministratorManagesUsers() {
        assertEquals(Permission.entries.toSet(), permissionsOf(false, false, true))
        assertFalse(MANAGE_USERS in permissionsOf(true, true, false))
    }

    @Test
    fun presetsMatchTheirName() {
        val editor = PermissionPreset.EDITOR
        assertEquals(setOf(VIEW, VIEW_MEDIA, EDIT, UPLOAD_MEDIA), permissionsOf(editor.mayEdit, editor.mayUploadMedia, editor.isAdmin))
    }

    @Test
    fun validation() {
        assertTrue(isEmailValid("a@b.nl"))
        assertFalse(isEmailValid("a@b"))
        assertFalse(isUserNameValid(" "))
        assertEquals("a@b.nl", normalizedEmail(" A@B.nl "))
    }

    @Test
    fun passwordRules() {
        assertEquals(PasswordProblem.TOO_SHORT, passwordProblem("kort1234!"))
        assertEquals(PasswordProblem.TOO_LONG, passwordProblem("x".repeat(PASSWORD_MAX_LENGTH + 1)))
        val common = setOf("wachtwoord", "qwertyuiop", "password", "qwerty", "welkom", "nopassword", "hellohello", "1234567890")
        assertEquals(PasswordProblem.TOO_COMMON, passwordProblem("Wachtwoord123", common = common))
        assertEquals(PasswordProblem.TOO_COMMON, passwordProblem("qwerty uiop", common = common))
        assertEquals(PasswordProblem.TOO_COMMON, passwordProblem("ababababab"))
        val personal = listOf("john.johnson@example.com", "John Johnson", "Bach Family Tree")
        assertEquals(PasswordProblem.PERSONAL, passwordProblem("Bach Family Tree2026!", personal))
        assertEquals(PasswordProblem.PERSONAL, passwordProblem("JohnJohnson12", personal))
        assertEquals(PasswordProblem.PERSONAL, passwordProblem("john.johnson@example.com", personal))
        assertEquals(PasswordProblem.PERSONAL, passwordProblem("john.johnson1", personal))
        // Any character, spaces too; no composition rules
        assertNull(passwordProblem("grandpa charles came from dover", personal))
        assertNull(passwordProblem("John Johnson lives in Dover", personal))
        assertNull(passwordProblem("8302957164"))
        // With what people add at the end
        assertEquals(PasswordProblem.TOO_COMMON, passwordProblem("Password123!", common = common))
        assertEquals(PasswordProblem.TOO_COMMON, passwordProblem("qwerty12345", common = common))
        assertEquals(PasswordProblem.TOO_COMMON, passwordProblem("Welkom2026!!", common = common))
        assertEquals(PasswordProblem.TOO_COMMON, passwordProblem("NoPassword", common = common))
        assertEquals(PasswordProblem.TOO_COMMON, passwordProblem("hello hello", common = common))
        assertEquals(PasswordProblem.TOO_COMMON, passwordProblem("1234567890!", common = common))
        // At the start too, and spelled with digits and symbols
        assertEquals(PasswordProblem.TOO_COMMON, passwordProblem("2026welkom!", common = common))
        assertEquals(PasswordProblem.TOO_COMMON, passwordProblem("P@ssw0rd123", common = common))
        assertEquals(PasswordProblem.TOO_COMMON, passwordProblem("!!W@chtw00rd", common = common))
        assertNull(passwordProblem("Password123!"))   // without the list (the apps): the service decides
        assertNull(passwordProblem("Summertime in Dover", common = common))
        assertNull(passwordProblem("sdf7asdf6asdg8df", common = common))
    }
}
