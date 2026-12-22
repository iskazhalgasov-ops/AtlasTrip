package kz.atlastrip.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "countries")
data class Country(
    @PrimaryKey val code: String,
    val name: String,
    val englishName: String,
    val capital: String,
    val currencies: String,
    val languages: String,
    val region: String,
    val flag: String,
    val source: String = "snapshot",
    val updatedAt: Long = 0
)

@Entity(tableName = "trips", foreignKeys = [ForeignKey(
    entity = Country::class, parentColumns = ["code"], childColumns = ["countryCode"],
    onDelete = ForeignKey.CASCADE
)])
data class Trip(@PrimaryKey val countryCode: String, val createdAt: Long = System.currentTimeMillis())

@Entity(tableName = "checklist", foreignKeys = [ForeignKey(
    entity = Trip::class, parentColumns = ["countryCode"], childColumns = ["countryCode"],
    onDelete = ForeignKey.CASCADE
)], indices = [Index("countryCode")])
data class ChecklistItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val countryCode: String, val title: String, val done: Boolean = false
)

@Dao
interface TravelDao {
    @Query("SELECT * FROM countries ORDER BY name") fun countries(): Flow<List<Country>>
    @Query("SELECT * FROM trips ORDER BY createdAt DESC") fun trips(): Flow<List<Trip>>
    @Query("SELECT * FROM checklist ORDER BY id") fun checklist(): Flow<List<ChecklistItem>>
    @Query("SELECT COUNT(*) FROM countries") suspend fun countCountries(): Int
    @Query("SELECT * FROM countries WHERE code = :code") suspend fun country(code: String): Country?
    // Upsert updates the row in place: it does not delete trips through foreign keys.
    @Upsert suspend fun upsertCountries(countries: List<Country>)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertTrip(trip: Trip): Long
    @Insert suspend fun insertItems(items: List<ChecklistItem>)
    @Query("DELETE FROM trips WHERE countryCode = :code") suspend fun deleteTrip(code: String)
    @Query("UPDATE checklist SET done = :done WHERE id = :id") suspend fun markDone(id: Long, done: Boolean)
    @Query("DELETE FROM checklist WHERE id = :id") suspend fun deleteItem(id: Long)
    @Transaction
    suspend fun saveTrip(code: String) {
        if (insertTrip(Trip(code)) != -1L) {
            insertItems(listOf("Паспорт және құжаттардың көшірмелері", "Елге кіру талаптарын тексеру", "Билеттер және тұратын орын", "Сақтандыру", "Қуаттағыш")
                .map { ChecklistItem(countryCode = code, title = it) })
        }
    }
}

@Database(entities = [Country::class, Trip::class, ChecklistItem::class], version = 1, exportSchema = true)
abstract class TravelDatabase : RoomDatabase() { abstract fun travelDao(): TravelDao }

interface CountryStore {
    suspend fun count(): Int
    suspend fun upsert(countries: List<Country>)
}
class RoomCountryStore(private val dao: TravelDao) : CountryStore {
    override suspend fun count() = dao.countCountries()
    override suspend fun upsert(countries: List<Country>) = dao.upsertCountries(countries)
}

fun filterCountries(countries: List<Country>, query: String): List<Country> {
    val term = query.trim()
    return countries.filter { c -> listOf(c.name, c.englishName, c.capital, c.code)
        .any { it.contains(term, ignoreCase = true) } }.sortedBy { it.name }
}
fun validItemTitle(raw: String): String? = raw.trim().takeIf { it.isNotEmpty() && it.length <= 80 }
