package org.barend.aitona.account

import kotlinx.serialization.Serializable

/** What a user may do. The service checks a permission; the apps show or hide menus with it. */
@Serializable
enum class Permission { VIEW, VIEW_MEDIA, EDIT, UPLOAD_MEDIA, MANAGE_USERS }

/** The permissions of an active user, from the booleans of their row in ai_users. */
fun permissionsOf(mayEdit: Boolean, mayUploadMedia: Boolean, isAdmin: Boolean): Set<Permission> =
    if (isAdmin) {
        Permission.entries.toSet()
    } else {
        buildSet {
            add(Permission.VIEW)
            add(Permission.VIEW_MEDIA)
            if (mayEdit) add(Permission.EDIT)
            if (mayUploadMedia) add(Permission.UPLOAD_MEDIA)
        }
    }

/** The presets of the Studio's invite screen: they tick the boxes, which can be changed after. */
enum class PermissionPreset(val mayEdit: Boolean, val mayUploadMedia: Boolean, val isAdmin: Boolean) {
    VIEWER(false, false, false),
    EDITOR(true, true, false),
    ADMINISTRATOR(true, true, true),
}
