package org.barend.aitona.cli

import org.barend.aitona.importer.SqlExport
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class MigrationTest {
    /** The checked-in migrations must be what Schema.kt generates; else regenerate them (see the README). */
    @Test
    fun migrationsAreUpToDate() {
        for (migration in SqlExport.migrations) {
            val file = File("../service/migrations/${migration.name}")
            assertEquals(SqlExport.migration(migration), file.readText(), migration.name)
        }
    }
}
