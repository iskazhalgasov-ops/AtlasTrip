package kz.atlastrip

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import android.database.sqlite.SQLiteConstraintException
import kz.atlastrip.data.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseTest {
    @Test fun deletingOneTripKeepsAnotherTripsChecklist() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), TravelDatabase::class.java).build()
        try {
            val dao = db.travelDao()
            val kaz = Country("KAZ", "Қазақстан", "Kazakhstan", "Astana", "KZT", "Kazakh", "Asia", "🇰🇿")
            dao.upsertCountries(listOf(kaz, kaz.copy(code = "CAN", name = "Канада", englishName = "Canada")))
            dao.saveTrip("KAZ")
            dao.saveTrip("CAN")
            val canadaItem = dao.checklist().first().first { it.countryCode == "CAN" }
            dao.markDone(canadaItem.id, true)
            val canadaBefore = dao.checklist().first().filter { it.countryCode == "CAN" }

            dao.deleteTrip("KAZ")

            assertEquals(listOf("CAN"), dao.trips().first().map { it.countryCode })
            assertEquals(canadaBefore, dao.checklist().first())
            assertEquals(2, dao.countCountries())
        } finally { db.close() }
    }

    @Test fun concurrentSaveCreatesOnlyOneInitialChecklist() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), TravelDatabase::class.java).build()
        try {
            val dao = db.travelDao()
            dao.upsertCountries(listOf(Country("KAZ", "Қазақстан", "Kazakhstan", "Astana", "KZT", "Kazakh", "Asia", "🇰🇿")))
            coroutineScope { repeat(20) { launch { dao.saveTrip("KAZ") } } }
            assertEquals(1, dao.trips().first().size)
            val items = dao.checklist().first()
            assertEquals(5, items.size)
            assertEquals(5, items.map { it.title }.distinct().size)
        } finally { db.close() }
    }

    @Test fun foreignKeysRejectOrphansWithoutChangingValidTrip() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), TravelDatabase::class.java).build()
        try {
            val dao = db.travelDao()
            dao.upsertCountries(listOf(Country("KAZ", "Қазақстан", "Kazakhstan", "Astana", "KZT", "Kazakh", "Asia", "🇰🇿")))
            dao.saveTrip("KAZ")
            val before = dao.checklist().first()
            try {
                dao.saveTrip("XXX")
                fail("A trip must reference a stored country")
            } catch (expected: SQLiteConstraintException) { /* Invalid parent is rejected. */ }
            try {
                dao.insertItems(listOf(ChecklistItem(countryCode = "XXX", title = "Orphan")))
                fail("An item must reference a stored trip")
            } catch (expected: SQLiteConstraintException) { /* The existing trip stays intact. */ }
            assertEquals(listOf("KAZ"), dao.trips().first().map { it.countryCode })
            assertEquals(before, dao.checklist().first())
        } finally { db.close() }
    }

    @Test fun upsertKeepsTripAndChecklistAndDeleteCascades()=runBlocking {
        val db=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(),TravelDatabase::class.java).build()
        try {
            val dao=db.travelDao()
            val c=Country("KAZ","Қазақстан","Kazakhstan","Astana","KZT","Kazakh","Asia","🇰🇿")
            dao.upsertCountries(listOf(c));dao.saveTrip("KAZ");dao.saveTrip("KAZ")
            assertEquals(1,dao.trips().first().size);assertEquals(5,dao.checklist().first().size)
            val item=dao.checklist().first().first();dao.markDone(item.id,true)
            dao.upsertCountries(listOf(c.copy(capital="Updated")))
            assertEquals(1,dao.trips().first().size)
            assertTrue(dao.checklist().first().first().done)
            dao.deleteTrip("KAZ")
            assertTrue(dao.checklist().first().isEmpty());assertNotNull(dao.country("KAZ"))
        } finally {db.close()}
    }
    @Test fun diskDatabaseSurvivesReopen()=runBlocking {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        val name="persistence-test.db"
        context.deleteDatabase(name)
        var db=Room.databaseBuilder(context,TravelDatabase::class.java,name).build()
        try {
            db.travelDao().upsertCountries(listOf(Country("KAZ","Қазақстан","Kazakhstan","Astana","KZT","Kazakh","Asia","🇰🇿")))
            db.travelDao().saveTrip("KAZ");val id=db.travelDao().checklist().first().first().id
            db.travelDao().markDone(id,true);db.close()
            db=Room.databaseBuilder(context,TravelDatabase::class.java,name).build()
            assertEquals(1,db.travelDao().trips().first().size)
            assertTrue(db.travelDao().checklist().first().first().done)
        } finally {db.close();context.deleteDatabase(name)}
    }
}
