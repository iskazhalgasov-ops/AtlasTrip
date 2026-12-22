package kz.atlastrip.data

import com.google.gson.JsonParseException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException
import java.io.IOException
import java.net.SocketTimeoutException

sealed interface RefreshResult {
    data class Success(val count: Int, val demo: Boolean) : RefreshResult
    data class Failure(val message: String) : RefreshResult
}

class CountryRepository(
    private val api: CountriesApi, private val store: CountryStore,
    private val seed: suspend () -> List<Country>, private val now: () -> Long = System::currentTimeMillis
) {
    private val mutex = Mutex()
    suspend fun initialize() = mutex.withLock {
        if (store.count() == 0) store.upsert(seed())
    }

    suspend fun refresh(key: String): RefreshResult = mutex.withLock {
        try {
            val collected = mutableListOf<Country>()
            var offset = 0
            var demo = false
            var complete = false
            // A bounded loop protects against an API that keeps returning more=true.
            for (pageNumber in 0 until 20) {
                val page = api.countries("Bearer ${key.trim().ifBlank { "rc_live_demo" }}", offset).data
                    ?: return@withLock RefreshResult.Failure("API жауабының пішімі қате. Кэш сақталды.")
                val rows = page.objects.orEmpty()
                if (rows.isEmpty()) return@withLock RefreshResult.Failure("API бос тізім қайтарды. Кэш сақталды.")
                val mapped = rows.mapNotNull { it.toCountry(now()) }
                if (mapped.size != rows.size) return@withLock RefreshResult.Failure("API деректерін оқу мүмкін болмады. Кэш сақталды.")
                collected += mapped
                demo = page.demo != null
                if (demo || page.meta?.more == false) { complete = true; break }
                if (page.meta?.more == null) return@withLock RefreshResult.Failure("Жауапта беттер туралы ақпарат жоқ. Кэш сақталды.")
                offset += rows.size
            }
            if (!complete || collected.map { it.code }.distinct().size != collected.size)
                return@withLock RefreshResult.Failure("API беттерін жүктеу қатесі. Кэш сақталды.")
            // Persist only after all pages are valid; never clear local user data on failure.
            store.upsert(collected)
            RefreshResult.Success(collected.size, demo)
        } catch (e: CancellationException) { throw e
        } catch (e: SocketTimeoutException) {
            RefreshResult.Failure("Сервер уақытында жауап бермеді. Сақталған анықтамалық қолжетімді.")
        } catch (e: HttpException) {
            RefreshResult.Failure(when (e.code()) {
                401, 403 -> "API кілтті қабылдамады. Баптаулардан тексеріңіз. Кэш қолжетімді."
                429 -> "Сұраулар тым көп. Кейін қайталаңыз. Кэш қолжетімді."
                else -> "Сервер қатесі (${e.code()}). Кэш қолжетімді."
            })
        } catch (e: JsonParseException) {
            RefreshResult.Failure("Сервер жауабын оқу мүмкін болмады. Кэш сақталды.")
        } catch (e: IOException) {
            RefreshResult.Failure("Сервермен байланыс жоқ. Сақталған анықтамалық қолжетімді.")
        }
    }
}
