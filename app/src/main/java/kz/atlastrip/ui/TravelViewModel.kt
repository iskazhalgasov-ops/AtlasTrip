package kz.atlastrip.ui

import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kz.atlastrip.AtlasApplication
import kz.atlastrip.data.*

data class TravelState(
    val countries: List<Country> = emptyList(), val trips: List<Trip> = emptyList(),
    val items: List<ChecklistItem> = emptyList(), val loading: Boolean = true,
    val status: String = "Сақталған анықтамалық жүктелуде…"
)

class TravelViewModel(application: android.app.Application, private val saved: SavedStateHandle) : AndroidViewModel(application) {
    private val app = application as AtlasApplication
    private val dao = app.database.travelDao()
    private val loading = MutableStateFlow(true)
    private val status = MutableStateFlow("Құрылғыдағы анықтамалық")
    val query = saved.getStateFlow("query", "")
    val selected = saved.getStateFlow<String?>("selected", null)
    val tab = saved.getStateFlow("tab", 0)
    private val local = combine(dao.countries(), dao.trips(), dao.checklist()) { c,t,i -> TravelState(c,t,i) }
        .catch { status.value = "Дерекқорды оқу қатесі. Қосымшаны қайта ашыңыз."; emit(TravelState()) }
    val state: StateFlow<TravelState> = combine(local, loading, status) { s,l,m -> s.copy(loading=l,status=m) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), TravelState())

    init { viewModelScope.launch {
        try { app.repository.initialize(); refreshInternal() }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { status.value = "Деректер жүктелмеді. Жаңартып көріңіз." }
        finally { loading.value = false }
    } }
    fun search(text: String) { saved["query"] = text }
    fun open(code: String?) { saved["selected"] = code }
    fun setTab(value: Int) { saved["tab"] = value; saved["query"] = ""; saved["selected"] = null }
    fun hasKey() = !app.preferences.getString("api_key", "").isNullOrBlank()
    fun saveKey(key: String) { app.preferences.edit().putString("api_key", key.trim()).apply(); refresh() }
    fun refresh() {
        if (loading.value) return
        loading.value = true
        viewModelScope.launch {
            try { app.repository.initialize(); refreshInternal() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { status.value = "Деректер жаңартылмады. Сақталған жазбалар қолжетімді." }
            finally { loading.value = false }
        }
    }
    private suspend fun refreshInternal() {
        status.value = "Деректер жаңартылуда…"
        status.value = when(val result = app.repository.refresh(app.preferences.getString("api_key", "").orEmpty())) {
            is RefreshResult.Success -> if(result.demo) "API демосы: Канада жаңартылды. Қалған елдер — кірістірілген көшірме." else "Жаңартылған елдер: ${result.count}. Деректер құрылғыда сақталды."
            is RefreshResult.Failure -> result.message
        }
    }
    private fun write(action: suspend () -> Unit) { viewModelScope.launch {
        try { action() }
        catch(e: CancellationException) { throw e }
        catch(e: Exception) { status.value = "Өзгеріс сақталмады. Әрекетті қайталаңыз." }
    } }
    fun saveTrip(code: String) = write { dao.saveTrip(code) }
    fun removeTrip(code: String) = write { dao.deleteTrip(code) }
    fun addItem(code: String, raw: String) {
        val title = validItemTitle(raw) ?: return
        write { dao.insertItems(listOf(ChecklistItem(countryCode=code,title=title))) }
    }
    fun checkItem(id: Long, done: Boolean) = write { dao.markDone(id,done) }
    fun deleteItem(id: Long) = write { dao.deleteItem(id) }
}
