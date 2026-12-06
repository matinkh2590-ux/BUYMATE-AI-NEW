package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        FavoriteProductEntity::class,
        SearchHistoryEntity::class,
        PriceAlertEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class BuyMateDatabase : RoomDatabase() {
    abstract fun favoriteProductDao(): FavoriteProductDao
    abstract fun searchHistoryDao(): SearchHistoryDao
    abstract fun priceAlertDao(): PriceAlertDao

    companion object {
        @Volatile
        private var INSTANCE: BuyMateDatabase? = null

        fun getInstance(context: Context): BuyMateDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    BuyMateDatabase::class.java,
                    "buymate_ai.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
