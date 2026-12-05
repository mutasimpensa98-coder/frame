package com.frameglass.data.db

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Room refuses to open a database that differs from the schema it expects, and on the owner's phone that would be a
 * crash at every start. MigrationTestHelper needs a device, so this holds the statements against the exported schema.
 */
class MigrationSchemaTest {
    private val schemas = File("schemas/com.frameglass.data.db.FrameDb")

    private fun entities(version: Int): Map<String, JsonObject> {
        val database = Json.parseToJsonElement(File(schemas, "$version.json").readText()).jsonObject.getValue("database").jsonObject
        return database.getValue("entities").jsonArray.map { it.jsonObject }
            .associateBy { it.getValue("tableName").jsonPrimitive.content }
    }

    private fun JsonObject.createSql(table: String) = getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table)

    private fun JsonObject.indexSql(table: String) =
        this["indices"]?.jsonArray.orEmpty().map { it.jsonObject.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table) }

    private fun columns(entity: JsonObject) = entity.getValue("fields").jsonArray.map { it.jsonObject.getValue("columnName").jsonPrimitive.content }

    @Test
    fun everyNewTableIsCreatedExactlyAsRoomExpects() {
        val old = entities(1)
        val new = entities(2)
        for ((name, entity) in new - old.keys) {
            assertTrue("no statement creates $name", entity.createSql(name) in Migrations.STATEMENTS_1_2)
            entity.indexSql(name).forEach { assertTrue("no statement creates $it", it in Migrations.STATEMENTS_1_2) }
        }
    }

    @Test
    fun theOnlyChangedTableIsTitleAndItGainsOneColumn() {
        val old = entities(1)
        val new = entities(2)
        val changed = old.keys.filter { old.getValue(it).createSql(it) != new.getValue(it).createSql(it) }
        assertEquals(listOf("Title"), changed)
        assertEquals(listOf("favorite"), columns(new.getValue("Title")) - columns(old.getValue("Title")).toSet())
        assertEquals(columns(old.getValue("Title")), columns(new.getValue("Title")) - "favorite")
    }

    @Test
    fun theNewColumnMatchesRoomsDefinition() {
        val field = entities(2).getValue("Title").getValue("fields").jsonArray.map { it.jsonObject }
            .single { it.getValue("columnName").jsonPrimitive.content == "favorite" }
        assertEquals("0", field.getValue("defaultValue").jsonPrimitive.content)
        assertTrue("ALTER TABLE `Title` ADD COLUMN `favorite` INTEGER NOT NULL DEFAULT 0" in Migrations.STATEMENTS_1_2)
    }

    @Test
    fun noStatementTouchesAnExistingRow() {
        val addColumn = Regex("""^ALTER TABLE `\w+` ADD COLUMN """)
        (
            Migrations.STATEMENTS_1_2 + Migrations.STATEMENTS_2_3 + Migrations.STATEMENTS_3_4 + Migrations.STATEMENTS_4_5 +
                Migrations.STATEMENTS_5_6 + Migrations.STATEMENTS_6_7 + Migrations.STATEMENTS_7_8 + Migrations.STATEMENTS_8_9
        ).forEach { sql ->
            assertTrue(sql, sql.startsWith("CREATE ") || addColumn.containsMatchIn(sql))
        }
    }

    @Test
    fun stepFourOnlyAddsTheImdbRatingToEpisodeAndTheOmdbStampToTitle() {
        val old = entities(3)
        val new = entities(4)
        assertEquals(old.keys, new.keys)
        val changed = old.keys.filter { old.getValue(it).createSql(it) != new.getValue(it).createSql(it) }
        assertEquals(setOf("Episode", "Title"), changed.toSet())
        assertEquals(columns(old.getValue("Episode")) + "imdbRating", columns(new.getValue("Episode")))
        assertEquals(columns(old.getValue("Title")) + "omdbTriedAt", columns(new.getValue("Title")))
        for (table in changed) assertEquals(old.getValue(table).indexSql(table), new.getValue(table).indexSql(table))
    }

    private fun field(version: Int, table: String, column: String) =
        entities(version).getValue(table).getValue("fields").jsonArray.map { it.jsonObject }
            .single { it.getValue("columnName").jsonPrimitive.content == column }

    @Test
    fun theStepFourColumnsMatchRoomsDefinition() {
        val rating = field(4, "Episode", "imdbRating")
        assertEquals("REAL", rating.getValue("affinity").jsonPrimitive.content)
        assertTrue(rating["notNull"]?.jsonPrimitive?.content != "true")
        val stamp = field(4, "Title", "omdbTriedAt")
        assertEquals("INTEGER", stamp.getValue("affinity").jsonPrimitive.content)
        assertTrue(stamp["notNull"]?.jsonPrimitive?.content != "true")
        assertEquals(
            listOf("ALTER TABLE `Episode` ADD COLUMN `imdbRating` REAL", "ALTER TABLE `Title` ADD COLUMN `omdbTriedAt` INTEGER"),
            Migrations.STATEMENTS_3_4,
        )
    }

    @Test
    fun stepFiveOnlyAddsTheTmdbScheduleAndTrailerToTitle() {
        val old = entities(4)
        val new = entities(5)
        assertEquals(old.keys, new.keys)
        val changed = old.keys.filter { old.getValue(it).createSql(it) != new.getValue(it).createSql(it) }
        assertEquals(listOf("Title"), changed)
        val added = listOf("seriesStatus", "nextAirDate", "nextSeason", "nextEpisode", "trailerKey")
        assertEquals(columns(old.getValue("Title")) + added, columns(new.getValue("Title")))
        assertEquals(old.getValue("Title").indexSql("Title"), new.getValue("Title").indexSql("Title"))
    }

    @Test
    fun theStepFiveColumnsMatchRoomsDefinition() {
        val types = mapOf(
            "seriesStatus" to "TEXT", "nextAirDate" to "TEXT", "nextSeason" to "INTEGER", "nextEpisode" to "INTEGER",
            "trailerKey" to "TEXT",
        )
        for ((column, type) in types) {
            val field = field(5, "Title", column)
            assertEquals(type, field.getValue("affinity").jsonPrimitive.content)
            assertTrue(field["notNull"]?.jsonPrimitive?.content != "true")
            assertTrue("ALTER TABLE `Title` ADD COLUMN `$column` $type" in Migrations.STATEMENTS_4_5)
        }
        assertEquals(types.size, Migrations.STATEMENTS_4_5.size)
        assertEquals(4, Migrations.MIGRATION_4_5.startVersion)
        assertEquals(5, Migrations.MIGRATION_4_5.endVersion)
    }

    @Test
    fun stepSixAddsTheWatchlistToTitleAndCreatesTheWatchLogAsRoomExpects() {
        val old = entities(5)
        val new = entities(6)
        assertEquals(old.keys + "WatchLog", new.keys)
        val changed = old.keys.filter { old.getValue(it).createSql(it) != new.getValue(it).createSql(it) }
        assertEquals(listOf("Title"), changed)
        assertEquals(columns(old.getValue("Title")) + "watchlistAt", columns(new.getValue("Title")))
        assertEquals(old.getValue("Title").indexSql("Title"), new.getValue("Title").indexSql("Title"))
        val watchlist = field(6, "Title", "watchlistAt")
        assertEquals("INTEGER", watchlist.getValue("affinity").jsonPrimitive.content)
        assertTrue(watchlist["notNull"]?.jsonPrimitive?.content != "true")
        assertTrue("ALTER TABLE `Title` ADD COLUMN `watchlistAt` INTEGER" in Migrations.STATEMENTS_5_6)
        val log = new.getValue("WatchLog")
        assertTrue(log.createSql("WatchLog") in Migrations.STATEMENTS_5_6)
        assertTrue(log.indexSql("WatchLog").isEmpty())
        assertEquals(2, Migrations.STATEMENTS_5_6.size)
        assertEquals(5, Migrations.MIGRATION_5_6.startVersion)
        assertEquals(6, Migrations.MIGRATION_5_6.endVersion)
    }

    @Test
    fun stepSevenOnlyAddsTheOwnersRatingToTitle() {
        val old = entities(6)
        val new = entities(7)
        assertEquals(old.keys, new.keys)
        val changed = old.keys.filter { old.getValue(it).createSql(it) != new.getValue(it).createSql(it) }
        assertEquals(listOf("Title"), changed)
        assertEquals(columns(old.getValue("Title")) + "myRating", columns(new.getValue("Title")))
        assertEquals(old.getValue("Title").indexSql("Title"), new.getValue("Title").indexSql("Title"))
        val rating = field(7, "Title", "myRating")
        assertEquals("INTEGER", rating.getValue("affinity").jsonPrimitive.content)
        assertTrue(rating["notNull"]?.jsonPrimitive?.content != "true")
        assertEquals(listOf("ALTER TABLE `Title` ADD COLUMN `myRating` INTEGER"), Migrations.STATEMENTS_6_7)
        assertEquals(6, Migrations.MIGRATION_6_7.startVersion)
        assertEquals(7, Migrations.MIGRATION_6_7.endVersion)
    }

    @Test
    fun stepEightOnlyCreatesThePlaylistTablesAsRoomExpects() {
        val old = entities(7)
        val new = entities(8)
        assertEquals(old.keys + setOf("Playlist", "PlaylistItem"), new.keys)
        // No table the phone already holds changes, so the library, its progress and the ratings stay as they are.
        for (table in old.keys) {
            assertEquals(old.getValue(table).createSql(table), new.getValue(table).createSql(table))
            assertEquals(old.getValue(table).indexSql(table), new.getValue(table).indexSql(table))
        }
        val created = ArrayList<String>()
        for (table in listOf("Playlist", "PlaylistItem")) {
            val entity = new.getValue(table)
            assertTrue("no statement creates $table", entity.createSql(table) in Migrations.STATEMENTS_7_8)
            entity.indexSql(table).forEach { assertTrue("no statement creates $it", it in Migrations.STATEMENTS_7_8) }
            created += entity.createSql(table)
            created += entity.indexSql(table)
        }
        assertEquals(created.toSet(), Migrations.STATEMENTS_7_8.toSet())
        assertEquals(created.size, Migrations.STATEMENTS_7_8.size)
        assertTrue(new.getValue("Playlist").indexSql("Playlist").isEmpty())
        assertEquals(2, new.getValue("PlaylistItem").indexSql("PlaylistItem").size)
        assertEquals(7, Migrations.MIGRATION_7_8.startVersion)
        assertEquals(8, Migrations.MIGRATION_7_8.endVersion)
    }

    @Test
    fun stepNineOnlyAddsTheSecondColourToTitle() {
        val old = entities(8)
        val new = entities(9)
        assertEquals(old.keys, new.keys)
        val changed = old.keys.filter { old.getValue(it).createSql(it) != new.getValue(it).createSql(it) }
        assertEquals(listOf("Title"), changed)
        assertEquals(columns(old.getValue("Title")) + "secondColor", columns(new.getValue("Title")))
        assertEquals(old.getValue("Title").indexSql("Title"), new.getValue("Title").indexSql("Title"))
        // Nullable and with no default, so a saved row needs nothing written to it: its second colour is simply unknown.
        val second = field(9, "Title", "secondColor")
        assertEquals("INTEGER", second.getValue("affinity").jsonPrimitive.content)
        assertTrue(second["notNull"]?.jsonPrimitive?.content != "true")
        assertTrue(second["defaultValue"] == null)
        assertEquals(listOf("ALTER TABLE `Title` ADD COLUMN `secondColor` INTEGER"), Migrations.STATEMENTS_8_9)
        assertEquals(8, Migrations.MIGRATION_8_9.startVersion)
        assertEquals(9, Migrations.MIGRATION_8_9.endVersion)
    }

    @Test
    fun aPlaylistItemIsKeptByItsFileAndItsPlace() {
        assertEquals(
            listOf("id", "playlistId", "position", "fileId", "name", "durationMs", "addedAt"),
            columns(entities(8).getValue("PlaylistItem")),
        )
        assertEquals(listOf("id", "name", "createdAt", "updatedAt"), columns(entities(8).getValue("Playlist")))
        for (column in listOf("playlistId", "position", "fileId", "name", "durationMs", "addedAt")) {
            assertEquals("true", field(8, "PlaylistItem", column).getValue("notNull").jsonPrimitive.content)
        }
    }

    @Test
    fun theMigrationRunsFromThreeToFour() {
        assertEquals(3, Migrations.MIGRATION_3_4.startVersion)
        assertEquals(4, Migrations.MIGRATION_3_4.endVersion)
    }

    @Test
    fun stepThreeOnlyAddsTheMetadataLanguageToTitle() {
        val old = entities(2)
        val new = entities(3)
        assertEquals(old.keys, new.keys)
        val changed = old.keys.filter { old.getValue(it).createSql(it) != new.getValue(it).createSql(it) }
        assertEquals(listOf("Title"), changed)
        assertEquals(columns(old.getValue("Title")) + "metaLanguage", columns(new.getValue("Title")))
    }

    @Test
    fun theMetadataLanguageMatchesRoomsDefinition() {
        val field = entities(3).getValue("Title").getValue("fields").jsonArray.map { it.jsonObject }
            .single { it.getValue("columnName").jsonPrimitive.content == "metaLanguage" }
        assertEquals("TEXT", field.getValue("affinity").jsonPrimitive.content)
        assertTrue(field["notNull"]?.jsonPrimitive?.content != "true")
        assertEquals(listOf("ALTER TABLE `Title` ADD COLUMN `metaLanguage` TEXT"), Migrations.STATEMENTS_2_3)
    }

    @Test
    fun theMigrationRunsFromOneToTwo() {
        assertEquals(1, Migrations.MIGRATION_1_2.startVersion)
        assertEquals(2, Migrations.MIGRATION_1_2.endVersion)
    }

    @Test
    fun theMigrationRunsFromTwoToThree() {
        assertEquals(2, Migrations.MIGRATION_2_3.startVersion)
        assertEquals(3, Migrations.MIGRATION_2_3.endVersion)
    }
}
