package kz.atlastrip

import kotlinx.coroutines.test.runTest
import kz.atlastrip.data.*
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

class ApiHttpTest {
    @Test fun retrofitSendsCorrectPathAndAuthorization()=runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"data":{"objects":[],"meta":{"more":false}}}"""))
            server.start()
            createCountriesApi(server.url("/").toString()).countries("Bearer sample",100)
            val request=server.takeRequest()
            assertEquals("Bearer sample",request.getHeader("Authorization"))
            assertEquals("/countries/v5",request.requestUrl!!.encodedPath)
            assertEquals("100",request.requestUrl!!.queryParameter("offset"))
            assertEquals("100",request.requestUrl!!.queryParameter("limit"))
            assertTrue(request.requestUrl!!.queryParameter("response_fields")!!.split(',').contains("uuid"))
            assertNull(request.requestUrl!!.queryParameter("sort"))
        }
    }
    @Test fun http401BecomesReadableFailure()=runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(401));server.start()
            val store=object:CountryStore {
                override suspend fun count()=1
                override suspend fun upsert(countries:List<Country>) {fail("Should not write")}
            }
            val result=CountryRepository(createCountriesApi(server.url("/").toString()),store,{emptyList()}).refresh("invalid")
            assertTrue(result is RefreshResult.Failure)
            assertTrue((result as RefreshResult.Failure).message.contains("кілт"))
        }
    }
}
