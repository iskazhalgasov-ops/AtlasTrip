package kz.atlastrip.data

import com.google.gson.annotations.SerializedName
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

data class NameDto(val common: String? = null, val translations: Map<String, NameDto>? = null)
data class CodesDto(@SerializedName("alpha_3") val alpha3: String? = null, @SerializedName("alpha_2") val alpha2: String? = null)
data class CapitalDto(val name: String? = null)
data class CurrencyDto(val code: String? = null, val name: String? = null)
data class LanguageDto(val name: String? = null)
data class FlagDto(val emoji: String? = null)
data class CountryDto(
    val names: NameDto? = null, val codes: CodesDto? = null,
    val capitals: List<CapitalDto?>? = null, val currencies: List<CurrencyDto?>? = null,
    val languages: List<LanguageDto?>? = null, val flag: FlagDto? = null, val region: String? = null,
    val uuid: String? = null
)
data class MetaDto(
    val more: Boolean? = null, val total: Int? = null,
    val count: Int? = null, val offset: Int? = null
)
data class PageData(
    val objects: List<CountryDto?>? = null, val meta: MetaDto? = null,
    @SerializedName("_demo") val demo: Map<String, String>? = null
)
data class ApiEnvelope(val data: PageData? = null)

interface CountriesApi {
    @GET("countries/v5")
    suspend fun countries(
        @Header("Authorization") authorization: String,
        @Query("offset") offset: Int = 0,
        @Query("limit") limit: Int = 100,
        @Query("response_fields") fields: String = "uuid,names,codes,capitals,currencies,languages,region,flag"
    ): ApiEnvelope
}

fun createCountriesApi(baseUrl: String = "https://api.restcountries.com/"): CountriesApi {
    val client = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS).callTimeout(25, TimeUnit.SECONDS).build()
    return Retrofit.Builder().baseUrl(baseUrl).client(client)
        .addConverterFactory(GsonConverterFactory.create()).build().create(CountriesApi::class.java)
}

fun CountryDto.toCountry(now: Long): Country? {
    val isoCode = codes?.alpha3?.trim().orEmpty()
    val code = if (isoCode.isNotEmpty()) {
        isoCode.uppercase().takeIf { it.matches(Regex("[A-Z]{3}")) } ?: return null
    } else {
        // Some provider records have no ISO code. Namespace their stable UUID so
        // existing ISO-based trip and checklist references remain unchanged.
        val id = uuid?.trim()?.lowercase()?.takeIf {
            it.matches(Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"))
        } ?: return null
        "rest:$id"
    }
    val english = names?.common?.trim()?.takeIf { it.isNotBlank() } ?: return null
    val localized = codes?.alpha2?.takeIf { it.length == 2 }?.let {
        java.util.Locale("", it).getDisplayCountry(java.util.Locale.forLanguageTag("kk")).takeIf { name -> name != it && name.isNotBlank() }
    } ?: english
    return Country(code, localized,
        english, capitals.orEmpty().mapNotNull { it?.name }.filter { it.isNotBlank() }.joinToString().ifBlank { "Көрсетілмеген" },
        currencies.orEmpty().filterNotNull().map { listOfNotNull(it.code, it.name).joinToString(" — ") }.filter { it.isNotBlank() }.joinToString().ifBlank { "Көрсетілмеген" },
        languages.orEmpty().mapNotNull { it?.name }.filter { it.isNotBlank() }.joinToString().ifBlank { "Көрсетілмеген" },
        region.orEmpty(), flag?.emoji.orEmpty(), "api", now)
}
