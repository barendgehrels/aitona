package org.barend.aitona.account

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/** What a user may do. The service checks a permission; the apps show or hide menus with it. */
@Serializable
enum class Permission { VIEW, VIEW_MEDIA, EDIT, UPLOAD_MEDIA, MANAGE_USERS }

/**
 * A set of permissions as names, which skips the names it doesn't know: an app that wasn't
 * updated keeps working (and its stored session) when the service adds a permission.
 */
object PermissionSetSerializer : KSerializer<Set<Permission>> {
    private val names = ListSerializer(String.serializer())

    override val descriptor: SerialDescriptor = names.descriptor

    override fun serialize(encoder: Encoder, value: Set<Permission>) =
        encoder.encodeSerializableValue(names, value.map { it.name })

    override fun deserialize(decoder: Decoder): Set<Permission> =
        decoder.decodeSerializableValue(names).mapNotNull { name -> Permission.entries.firstOrNull { it.name == name } }.toSet()
}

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
