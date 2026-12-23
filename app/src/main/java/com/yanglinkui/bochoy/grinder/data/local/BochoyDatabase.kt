package com.yanglinkui.bochoy.grinder.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.sqlite.db.SupportSQLiteDatabase
import com.yanglinkui.bochoy.grinder.data.local.dao.BeanDao
import com.yanglinkui.bochoy.grinder.data.local.dao.DrinkDao
import com.yanglinkui.bochoy.grinder.data.local.dao.GrindProfileDao
import com.yanglinkui.bochoy.grinder.data.local.dao.GrindRecordDao
import com.yanglinkui.bochoy.grinder.data.local.dao.GrinderDao
import com.yanglinkui.bochoy.grinder.data.local.entity.BeanEntity
import com.yanglinkui.bochoy.grinder.data.local.entity.DrinkEntity
import com.yanglinkui.bochoy.grinder.data.local.entity.GrindProfileEntity
import com.yanglinkui.bochoy.grinder.data.local.entity.GrindRecordEntity
import com.yanglinkui.bochoy.grinder.data.local.entity.GrinderEntity
import kotlinx.serialization.json.Json

/** Local-only Room database. The incompatible v1 prototype is intentionally replaced by v2. */
@Database(
    entities = [
        DrinkEntity::class,
        BeanEntity::class,
        GrindProfileEntity::class,
        GrinderEntity::class,
        GrindRecordEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
@TypeConverters(DomainConverters::class)
abstract class BochoyDatabase : RoomDatabase() {
    abstract fun drinkDao(): DrinkDao
    abstract fun beanDao(): BeanDao
    abstract fun grindProfileDao(): GrindProfileDao
    abstract fun grinderDao(): GrinderDao
    abstract fun grindRecordDao(): GrindRecordDao

    companion object {
        const val DATABASE_NAME = "bochoy_grinder.db"

        fun create(
            context: Context,
            json: Json = DomainJson,
            onDestructiveUpgrade: () -> Unit = {},
        ): BochoyDatabase =
            Room.databaseBuilder(context.applicationContext, BochoyDatabase::class.java, DATABASE_NAME)
                .addTypeConverter(DomainConverters(json))
                .fallbackToDestructiveMigrationFrom(1)
                .addCallback(object : RoomDatabase.Callback() {
                    override fun onDestructiveMigration(db: SupportSQLiteDatabase) {
                        onDestructiveUpgrade()
                    }
                })
                .build()
    }
}
