package com.kodetech.investimentos.data.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

class Converters {
    @TypeConverter fun bdToString(v: BigDecimal?): String? = v?.toPlainString()
    @TypeConverter fun stringToBd(v: String?): BigDecimal? = v?.let(::BigDecimal)
    @TypeConverter fun dateToString(v: LocalDate?): String? = v?.toString()
    @TypeConverter fun stringToDate(v: String?): LocalDate? = v?.let(LocalDate::parse)
    @TypeConverter fun instantToLong(v: Instant?): Long? = v?.toEpochMilli()
    @TypeConverter fun longToInstant(v: Long?): Instant? = v?.let(Instant::ofEpochMilli)
}

@Dao
interface AssetDao {
    @Query("SELECT * FROM asset ORDER BY nome COLLATE NOCASE") fun observeAll(): Flow<List<AssetEntity>>
    @Query("SELECT * FROM asset WHERE id = :id") suspend fun byId(id: String): AssetEntity?
    @Query("SELECT * FROM asset WHERE classe = :classe AND codigo = :codigo") suspend fun byCode(classe: String, codigo: String): AssetEntity?
    @Upsert suspend fun upsert(a: AssetEntity)
    @Query("SELECT * FROM asset") suspend fun all(): List<AssetEntity>
    @Query("DELETE FROM asset") suspend fun deleteAll()
    @Upsert suspend fun upsertAll(a: List<AssetEntity>)
}

/** Cached market data (INV-BR-04, INV-BR-34) and the per-source fetch log (INV-BR-40). */
@Dao
interface MarketDao {
    @Upsert suspend fun upsertPrices(p: List<PriceHistoryEntity>)
    @Query("SELECT * FROM price_history ORDER BY symbol, date") fun observePrices(): Flow<List<PriceHistoryEntity>>
    @Query("SELECT * FROM price_history WHERE symbol = :symbol ORDER BY date") suspend fun prices(symbol: String): List<PriceHistoryEntity>
    @Query("SELECT DISTINCT symbol FROM price_history") suspend fun pricedSymbols(): List<String>
    @Query("SELECT * FROM price_history WHERE source = 'B3'") suspend fun b3Prices(): List<PriceHistoryEntity>
    @Query("SELECT DISTINCT code FROM indicator_history") suspend fun indicatorCodes(): List<String>
    @Query("SELECT DISTINCT cnpj FROM fund_quota") suspend fun quotaCnpjs(): List<String>

    @Upsert suspend fun upsertIndicators(i: List<IndicatorHistoryEntity>)
    @Query("SELECT MAX(refDate) FROM indicator_history WHERE code = :code") suspend fun lastIndicatorDate(code: String): LocalDate?
    @Query("SELECT MIN(refDate) FROM indicator_history WHERE code = :code") suspend fun firstIndicatorDate(code: String): LocalDate?
    @Query("SELECT * FROM indicator_history ORDER BY code, refDate") fun observeIndicators(): Flow<List<IndicatorHistoryEntity>>

    @Upsert suspend fun upsertQuotas(q: List<FundQuotaEntity>)
    @Query("SELECT * FROM fund_quota ORDER BY cnpj, date") fun observeQuotas(): Flow<List<FundQuotaEntity>>

    @Query("SELECT * FROM daily_fetch_log WHERE source = :source AND refDate = :refDate") suspend fun log(source: String, refDate: LocalDate): DailyFetchLogEntity?
    @Upsert suspend fun upsertLog(l: DailyFetchLogEntity)
    @Query("SELECT * FROM daily_fetch_log ORDER BY refDate DESC") fun observeLogs(): Flow<List<DailyFetchLogEntity>>

    // backup and restore (INV-BR-51/52)
    @Query("SELECT * FROM price_history") suspend fun allPrices(): List<PriceHistoryEntity>
    @Query("SELECT * FROM indicator_history") suspend fun allIndicators(): List<IndicatorHistoryEntity>
    @Query("SELECT * FROM fund_quota") suspend fun allQuotas(): List<FundQuotaEntity>
    @Query("DELETE FROM price_history") suspend fun deletePrices()
    @Query("DELETE FROM indicator_history") suspend fun deleteIndicators()
    @Query("DELETE FROM fund_quota") suspend fun deleteQuotas()
    @Query("DELETE FROM daily_fetch_log") suspend fun deleteLogs()
}

@Dao
interface EntryDao {
    @Query("SELECT * FROM entry ORDER BY data DESC, criadoEm DESC") fun observeAll(): Flow<List<EntryEntity>>
    @Query("SELECT * FROM entry WHERE id = :id") suspend fun byId(id: String): EntryEntity?
    @Query("SELECT * FROM entry WHERE assetId = :assetId ORDER BY data, criadoEm") suspend fun forAsset(assetId: String): List<EntryEntity>
    @Upsert suspend fun upsert(e: EntryEntity)
    @Query("DELETE FROM entry WHERE id = :id") suspend fun delete(id: String)
    @Query("SELECT * FROM entry") suspend fun all(): List<EntryEntity>
    @Query("DELETE FROM entry") suspend fun deleteAll()
    @Upsert suspend fun upsertAll(e: List<EntryEntity>)
}

@Database(
    entities = [
        AssetEntity::class, EntryEntity::class, PriceHistoryEntity::class,
        IndicatorHistoryEntity::class, FundQuotaEntity::class, DailyFetchLogEntity::class,
    ],
    version = 1,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun assets(): AssetDao
    abstract fun entries(): EntryDao
    abstract fun market(): MarketDao

    companion object {
        const val FILE = "investimentos.db"

        /** INV-BR-05: SQLCipher with a random key that only exists wrapped by the Keystore. */
        fun open(context: Context, key: ByteArray): AppDatabase {
            System.loadLibrary("sqlcipher")
            return Room.databaseBuilder(context, AppDatabase::class.java, FILE)
                .openHelperFactory(SupportOpenHelperFactory(key))
                .build()
        }

        /** Tests only: plain in-memory database (SQLCipher is native and doesn't load on the JVM). */
        fun inMemory(context: Context): AppDatabase =
            Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    }
}
