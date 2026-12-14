package org.barend.aitona.gedcom

import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.promise
import org.barend.aitona.foundation.Env
import org.barend.aitona.importer.Schema
import org.barend.aitona.testing.fakeD1
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(DelicateCoroutinesApi::class)
class ImportTest {
    private fun env(allow: String?): Env {
        val env: dynamic = js("({})")
        if (allow != null) env.ALLOW_REPLACING_IMPORT = allow
        return env.unsafeCast<Env>()
    }

    @Test
    fun replacingOnlyIntoAnEmptyDatabaseOrWhenAllowed() = GlobalScope.promise {
        val db = fakeD1()
        Schema.createStatements(Schema.tables).forEach { db.asDynamic().exec(it) }
        assertTrue(canReplace(env(null), db))
        db.asDynamic().exec("INSERT INTO gc_INDI (id, xref_id) VALUES (1, '@I1@')")
        assertFalse(canReplace(env(null), db))
        assertFalse(canReplace(env("false"), db))
        assertTrue(canReplace(env("true"), db))
    }
}
