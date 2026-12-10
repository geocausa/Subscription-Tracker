package com.outflow.data

import android.content.Context
import android.database.sqlite.SQLiteDatabaseCorruptException
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import android.util.Log
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [Subscription::class, RenewalHistory::class],
    version = 5,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class OutflowDatabase : RoomDatabase() {
    abstract fun subscriptionDao(): SubscriptionDao
    abstract fun renewalHistoryDao(): RenewalHistoryDao

    companion object {
        private const val TAG = "OutflowDatabase"

        @Volatile
        private var instance: OutflowDatabase? = null

        private val migration1To2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `renewal_history` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `subscriptionId` INTEGER NOT NULL,
                        `confirmedOn` TEXT NOT NULL,
                        `amountPaid` REAL NOT NULL,
                        `currency` TEXT NOT NULL,
                        `period` TEXT NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        private val migration2To3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN `presetId` TEXT")

                // Rewrite any known localized category label to its stable key.
                SubscriptionNormalization.categoryAliases.forEach { (category, aliases) ->
                    val aliasList = aliases.joinToString(",") { "'${it.replace("'", "''")}'" }
                    db.execSQL(
                        "UPDATE subscriptions SET category = '${category.storageValue}' WHERE category IN ($aliasList)"
                    )
                }

                // Rewrite any known localized preset name to its canonical English name
                // and tag the row with a stable presetId.
                SubscriptionNormalization.presets.forEach { preset ->
                    val aliasList = preset.aliases.joinToString(",") { "'${it.replace("'", "''")}'" }
                    db.execSQL(
                        """
                        UPDATE subscriptions
                        SET presetId = '${preset.id}',
                            name = '${preset.canonicalName.replace("'", "''")}'
                        WHERE name IN ($aliasList)
                        """.trimIndent()
                    )
                }

                // Observability: flag any rows left with a category that isn't a
                // known stable key. Safe to run post-update — the only rows that
                // should remain are truly unrecognised values. We log but do not
                // rewrite them, so a human can investigate before data is lost.
                val knownKeys = Category.entries.joinToString(",") { "'${it.storageValue}'" }
                db.query(
                    "SELECT id, category FROM subscriptions WHERE category NOT IN ($knownKeys)"
                ).use { cursor ->
                    if (cursor.count > 0) {
                        Log.w(
                            TAG,
                            "Migration 2→3: ${cursor.count} row(s) have an unrecognised category after normalisation; UI will render the raw value."
                        )
                        while (cursor.moveToNext()) {
                            val id = cursor.getLong(0)
                            val category = cursor.getString(1)
                            Log.w(TAG, "  orphan subscription id=$id category='$category'")
                        }
                    }
                }
            }
        }

        private val migration3To4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN `billingDay` INTEGER")
                db.execSQL(
                    """
                    UPDATE subscriptions
                    SET billingDay = CAST(strftime('%d', renewalDate) AS INTEGER)
                    WHERE renewalDate IS NOT NULL AND TRIM(renewalDate) != ''
                    """.trimIndent()
                )
            }
        }

        internal val migration4To5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN `notes` TEXT")
            }
        }

        internal val migrations: Array<Migration> = arrayOf(
            migration1To2,
            migration2To3,
            migration3To4,
            migration4To5
        )

        fun getInstance(context: Context): OutflowDatabase =
            instance ?: synchronized(this) {
                instance ?: buildDatabase(context.applicationContext)
                    .also { instance = it }
            }

        // Never delete a database in response to an open/migration error.
        // AndroidX's default corruption callback can itself delete files; replace it.
        internal fun buildDatabase(context: Context, name: String = "outflow.db"): OutflowDatabase {
            val database = Room.databaseBuilder(
                context.applicationContext, OutflowDatabase::class.java, name
            ).openHelperFactory(PreservingOpenHelperFactory())
                .addMigrations(*migrations).build()
            return try {
                database.openHelper.writableDatabase
                database
            } catch (error: Throwable) {
                database.close()
                throw error
            }
        }
    }
}

internal class PreservingOpenHelperFactory : SupportSQLiteOpenHelper.Factory {
    override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper {
        val original = configuration.callback
        val safe = object : SupportSQLiteOpenHelper.Callback(original.version) {
            override fun onConfigure(db: SupportSQLiteDatabase) = original.onConfigure(db)
            override fun onCreate(db: SupportSQLiteDatabase) = original.onCreate(db)
            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) =
                original.onUpgrade(db, oldVersion, newVersion)
            override fun onDowngrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) =
                original.onDowngrade(db, oldVersion, newVersion)
            override fun onOpen(db: SupportSQLiteDatabase) = original.onOpen(db)
            override fun onCorruption(db: SupportSQLiteDatabase) {
                throw SQLiteDatabaseCorruptException("Database corruption detected; original files retained")
            }
        }
        return FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(configuration.context)
                .name(configuration.name).callback(safe)
                .noBackupDirectory(configuration.useNoBackupDirectory)
                .allowDataLossOnRecovery(false).build()
        )
    }
}
