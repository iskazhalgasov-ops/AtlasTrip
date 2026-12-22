package kz.atlastrip

import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kz.atlastrip.data.*
import org.junit.Assert.*
import org.junit.Test
import java.net.SocketTimeoutException
import java.io.IOException

private fun country(code: String = "KAZ") = Country(code,"Қазақстан","Kazakhstan","Astana","KZT","Kazakh","Asia","🇰🇿")
private fun dto(code: String = "CAN") = CountryDto(names=NameDto("Canada"),codes=CodesDto(code,"CA"))
private class MemoryStore : CountryStore {
    val rows=mutableMapOf("KAZ" to country())
    var writes=0
    override suspend fun count()=rows.size
    override suspend fun upsert(countries:List<Country>) { writes++;countries.forEach {rows[it.code]=it} }
}
private class FakeApi(private val reply: suspend (Int)->ApiEnvelope) : CountriesApi {
    val offsets=mutableListOf<Int>()
    override suspend fun countries(authorization:String,offset:Int,limit:Int,fields:String,sort:String):ApiEnvelope {
        offsets+=offset;return reply(offset)
    }
}

class CountryRepositoryTest {
    @Test fun emptyResponsePreservesCache()= runTest {
        val store=MemoryStore()
        val result=CountryRepository(FakeApi { ApiEnvelope(PageData(emptyList(),MetaDto(false))) },store,{emptyList()}).refresh("")
        assertTrue(result is RefreshResult.Failure);assertEquals(0,store.writes);assertEquals(1,store.rows.size)
    }
    @Test fun timeoutPreservesCache()= runTest {
        val store=MemoryStore()
        val result=CountryRepository(FakeApi {throw SocketTimeoutException()},store,{emptyList()}).refresh("")
        assertTrue(result is RefreshResult.Failure);assertEquals(0,store.writes)
    }
    @Test fun offlinePreservesCache()= runTest {
        val store=MemoryStore()
        assertTrue(CountryRepository(FakeApi {throw IOException()},store,{emptyList()}).refresh("") is RefreshResult.Failure)
        assertEquals(country(),store.rows["KAZ"])
    }
    @Test fun allPagesAreCommittedTogether()= runTest {
        val store=MemoryStore()
        val api=FakeApi {offset-> ApiEnvelope(PageData(listOf(dto(if(offset==0)"CAN" else "JPN")),MetaDto(offset==0))) }
        val result=CountryRepository(api,store,{emptyList()},{123}).refresh("test")
        assertEquals(RefreshResult.Success(2,false),result);assertEquals(listOf(0,1),api.offsets)
        assertEquals(1,store.writes);assertEquals(123L,store.rows["CAN"]!!.updatedAt)
    }
    @Test fun failedSecondPageDoesNotPartiallyOverwrite()= runTest {
        val store=MemoryStore()
        val api=FakeApi {offset->if(offset>0)throw IOException() else ApiEnvelope(PageData(listOf(dto()),MetaDto(true)))}
        assertTrue(CountryRepository(api,store,{emptyList()}).refresh("") is RefreshResult.Failure)
        assertEquals(0,store.writes);assertFalse(store.rows.containsKey("CAN"))
    }
    @Test fun demoStopsAfterOnePageAndKeepsOtherCountries()= runTest {
        val store=MemoryStore()
        val api=FakeApi {ApiEnvelope(PageData(listOf(dto()),MetaDto(true),mapOf("message" to "demo")))}
        assertEquals(RefreshResult.Success(1,true),CountryRepository(api,store,{emptyList()}).refresh(""))
        assertEquals(1,api.offsets.size);assertTrue(store.rows.containsKey("KAZ"))
    }
    @Test fun cancellationIsNotSwallowed()= runTest {
        val store=MemoryStore()
        try {CountryRepository(FakeApi {throw CancellationException()},store,{emptyList()}).refresh("");fail("Cancellation expected")}
        catch(expected:CancellationException) {assertEquals(0,store.writes)}
    }
    @Test fun invalidCountryRejectsWholeResponse()=runTest {
        val store=MemoryStore()
        val api=FakeApi {ApiEnvelope(PageData(listOf(dto(),CountryDto()),MetaDto(false)))}
        assertTrue(CountryRepository(api,store,{emptyList()}).refresh("") is RefreshResult.Failure);assertEquals(0,store.writes)
    }
    @Test fun duplicatePagesRejected()=runTest {
        val store=MemoryStore()
        val api=FakeApi {offset->ApiEnvelope(PageData(listOf(dto()),MetaDto(offset==0)))}
        assertTrue(CountryRepository(api,store,{emptyList()}).refresh("") is RefreshResult.Failure);assertEquals(0,store.writes)
    }
    @Test fun missingMetadataRejected()=runTest {
        val store=MemoryStore()
        assertTrue(CountryRepository(FakeApi{ApiEnvelope(PageData(listOf(dto())))},store,{emptyList()}).refresh("") is RefreshResult.Failure)
        assertEquals(0,store.writes)
    }
    @Test fun seedOnlyUsedForEmptyDatabase()=runTest {
        val store=MemoryStore();store.rows.clear()
        val repo=CountryRepository(FakeApi{error("No request expected")},store,{listOf(country())})
        repo.initialize();repo.initialize();assertEquals(1,store.writes)
    }
    @Test fun mapperHandlesMissingOptionalFields() {
        val result=dto().toCountry(42)!!
        assertEquals("Көрсетілмеген",result.capital);assertEquals("CAN",result.code);assertEquals(42L,result.updatedAt)
    }
    @Test fun searchSupportsKazakhEnglishAndCode() {
        val rows=listOf(country())
        assertEquals(rows,filterCountries(rows,"  қазақ  "))
        assertEquals(rows,filterCountries(rows,"kaz"))
        assertEquals(rows,filterCountries(rows,"astana"))
        assertTrue(filterCountries(rows,"Unknown").isEmpty())
    }
    @Test fun checklistRejectsEmptyAndOversizedText() {
        assertNull(validItemTitle("   "));assertNull(validItemTitle("a".repeat(81)))
        assertEquals("Паспорт",validItemTitle("  Паспорт  "))
    }
    @Test fun parsesRealV5Envelope() {
        val json="""{"data":{"objects":[{"codes":{"alpha_3":"CAN","alpha_2":"CA"},"names":{"common":"Canada"},"currencies":[{"code":"CAD","name":"Canadian dollar"}]}],"meta":{"more":false}}}"""
        val result=Gson().fromJson(json,ApiEnvelope::class.java).data!!.objects!!.single().toCountry(1)!!
        assertEquals("CAN",result.code);assertTrue(result.currencies.contains("CAD"))
    }
}
