package kz.atlastrip

import android.app.Application
import androidx.room.Room
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kz.atlastrip.data.*

class AtlasApplication : Application() {
    val database by lazy { Room.databaseBuilder(applicationContext, TravelDatabase::class.java, "atlastrip.db").build() }
    val preferences by lazy { getSharedPreferences("api_settings", MODE_PRIVATE) }
    val repository by lazy { CountryRepository(createCountriesApi(), RoomCountryStore(database.travelDao()), seed = {
        withContext(Dispatchers.IO) {
            assets.open("countries.json").bufferedReader().use {
                Gson().fromJson<List<Country>>(it, object : TypeToken<List<Country>>() {}.type)
            }
        }
    }) }
}
