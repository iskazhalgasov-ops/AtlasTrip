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
            var expectedTotal: Int? = null
            // A bounded loop protects against an API that keeps returning more=true.
            for (pageNumber in 0 until 20) {
                val page = api.countries("Bearer ${key.trim().ifBlank { "rc_live_demo" }}", offset).data
                    ?: return@withLock RefreshResult.Failure("API жауабының пішімі қате. Кэш сақталды.")
                val rows = page.objects.orEmpty()
                if (rows.isEmpty()) return@withLock RefreshResult.Failure("API бос тізім қайтарды. Кэш сақталды.")
                val mapped = rows.mapNotNull { it?.toCountry(now()) }
                if (mapped.size != rows.size) return@withLock RefreshResult.Failure("API деректерін оқу мүмкін болмады. Кэш сақталды.")
                demo = page.demo != null
                // A demo response cannot finish a partly loaded personal-key catalog.
                if (demo && offset != 0) return@withLock RefreshResult.Failure("API толық каталогтың орнына демо жауап берді. Кэш сақталды.")
                collected += mapped
                if (demo) { complete = true; break }
                val meta = page.meta
                if (meta?.more == null) return@withLock RefreshResult.Failure("Жауапта беттер туралы ақпарат жоқ. Кэш сақталды.")
                if ((meta.offset != null && meta.offset != offset) ||
                    (meta.count != null && meta.count != rows.size))
                    return@withLock RefreshResult.Failure("API бетінің нөмірі немесе жазбалар саны сәйкес емес. Кэш сақталды.")
                meta.total?.let { total ->
                    if (total <= 0 || (expectedTotal != null && total != expectedTotal))
                        return@withLock RefreshResult.Failure("API каталогының көлемі жүктеу кезінде өзгерді. Қайта жаңартыңыз. Кэш сақталды.")
                    expectedTotal = total
                }
                if (!meta.more) {
                    if (expectedTotal != null && collected.size != expectedTotal)
                        return@withLock RefreshResult.Failure("API каталогы толық жүктелмеді. Кэш сақталды.")
                    complete = true
                    break
                }
                if (expectedTotal != null && collected.size >= expectedTotal!!)
                    return@withLock RefreshResult.Failure("API беттерінің саны сәйкес емес. Кэш сақталды.")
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
