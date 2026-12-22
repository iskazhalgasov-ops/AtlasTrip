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
    override suspend fun countries(authorization:String,offset:Int,limit:Int,fields:String):ApiEnvelope {
        offsets+=offset;return reply(offset)
    }
}

class CountryRepositoryTest {
    private fun envelope(json: String): ApiEnvelope = Gson().fromJson(json, ApiEnvelope::class.java)

    @Test fun territoryWithoutIsoCodeUsesStableNamespacedId() {
        val id = "189581ed-44b0-47d7-9849-6b097401a7d6"
        val item = CountryDto(names = NameDto("Territory"), uuid = id)
        assertEquals("rest:$id", item.toCountry(1)!!.code)
        assertEquals(item.toCountry(1)!!.code, item.toCountry(2)!!.code)
        assertNull(item.copy(uuid = "not-a-valid-id").toCountry(1))
    }

    @Test fun isoCodeKeepsExistingTripIdentityWhenUuidIsPresent() {
        val item = dto("KAZ").copy(uuid = "189581ed-44b0-47d7-9849-6b097401a7d6")
        assertEquals("KAZ", item.toCountry(1)!!.code)
    }

    @Test fun nullCountryRejectsResponseWithoutLosingCache() = runTest {
        val store = MemoryStore()
        val api = FakeApi { envelope("""{"data":{"objects":[null],"meta":{"more":false}}}""") }
        val result = CountryRepository(api, store, { emptyList() }).refresh("test")
        assertTrue(result is RefreshResult.Failure)
        assertEquals(0, store.writes)
        assertEquals(country(), store.rows["KAZ"])
    }

    @Test fun nullOptionalEntriesUseReadableFallbacks() {
        val page = envelope("""{"data":{"objects":[{"codes":{"alpha_3":"CAN"},"names":{"common":"Canada"},"capitals":[null],"currencies":[null],"languages":[null]}]}}""")
        val mapped = page.data!!.objects!!.single()!!.toCountry(1)!!
        assertEquals("Көрсетілмеген", mapped.capital)
        assertEquals("Көрсетілмеген", mapped.currencies)
        assertEquals("Көрсетілмеген", mapped.languages)
    }

    @Test fun prematureLastPageDoesNotClaimCompleteRefresh() = runTest {
        val store = MemoryStore()
        val api = FakeApi { envelope("""{"data":{"objects":[{"codes":{"alpha_3":"CAN"},"names":{"common":"Canada"}}],"meta":{"more":false,"total":249,"count":1,"offset":0}}}""") }
        assertTrue(CountryRepository(api, store, { emptyList() }).refresh("test") is RefreshResult.Failure)
        assertEquals(0, store.writes)
    }

    @Test fun wrongPageOffsetPreservesCache() = runTest {
        val store = MemoryStore()
        val api = FakeApi { envelope("""{"data":{"objects":[{"codes":{"alpha_3":"CAN"},"names":{"common":"Canada"}}],"meta":{"more":false,"total":1,"count":1,"offset":100}}}""") }
        assertTrue(CountryRepository(api, store, { emptyList() }).refresh("test") is RefreshResult.Failure)
        assertEquals(0, store.writes)
    }

    @Test fun changingTotalAcrossPagesPreservesCache() = runTest {
        val store = MemoryStore()
        val api = FakeApi { offset ->
            val code = if (offset == 0) "CAN" else "JPN"
            val total = if (offset == 0) 3 else 2
            envelope("""{"data":{"objects":[{"codes":{"alpha_3":"$code"},"names":{"common":"Country"}}],"meta":{"more":${offset == 0},"total":$total,"count":1,"offset":$offset}}}""")
        }
        assertTrue(CountryRepository(api, store, { emptyList() }).refresh("test") is RefreshResult.Failure)
        assertEquals(0, store.writes)
    }

    @Test fun inconsistentPageCountPreservesCache() = runTest {
        val store = MemoryStore()
        val api = FakeApi { envelope("""{"data":{"objects":[{"codes":{"alpha_3":"CAN"},"names":{"common":"Canada"}}],"meta":{"more":false,"total":1,"count":2,"offset":0}}}""") }
        assertTrue(CountryRepository(api, store, { emptyList() }).refresh("test") is RefreshResult.Failure)
        assertEquals(0, store.writes)
    }

    @Test fun completeMetadataAcrossPagesAllowsOneWrite() = runTest {
        val store = MemoryStore()
        val api = FakeApi { offset ->
            val code = if (offset == 0) "CAN" else "JPN"
            envelope("""{"data":{"objects":[{"codes":{"alpha_3":"$code"},"names":{"common":"Country"}}],"meta":{"more":${offset == 0},"total":2,"count":1,"offset":$offset}}}""")
        }
        assertEquals(RefreshResult.Success(2, false), CountryRepository(api, store, { emptyList() }).refresh("test"))
        assertEquals(listOf(0, 1), api.offsets)
        assertEquals(1, store.writes)
    }

    @Test fun demoOnSecondPageRejectsMixedCatalog() = runTest {
        val store = MemoryStore()
        val api = FakeApi { offset ->
            if (offset == 0) ApiEnvelope(PageData(listOf(dto("JPN")), MetaDto(true)))
            else ApiEnvelope(PageData(listOf(dto()), MetaDto(false), mapOf("message" to "demo")))
        }
        assertTrue(CountryRepository(api, store, { emptyList() }).refresh("test") is RefreshResult.Failure)
        assertEquals(0, store.writes)
    }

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
        val result=Gson().fromJson(json,ApiEnvelope::class.java).data!!.objects!!.single()!!.toCountry(1)!!
        assertEquals("CAN",result.code);assertTrue(result.currencies.contains("CAD"))
    }
}
