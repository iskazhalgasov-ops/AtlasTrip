package kz.atlastrip.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kz.atlastrip.data.*
import java.text.DateFormat
import java.util.Date

@Composable fun AtlasTheme(content: @Composable () -> Unit) {
    val colors = if(isSystemInDarkTheme()) darkColorScheme(primary=Color(0xFF82D3D8),secondary=Color(0xFFFFCC80))
    else lightColorScheme(primary=Color(0xFF006D77),secondary=Color(0xFF98661C),background=Color(0xFFF5F8F8),surface=Color.White)
    MaterialTheme(colorScheme=colors,content=content)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun AtlasApp(model: TravelViewModel) {
    val state by model.state.collectAsStateWithLifecycle()
    val selected by model.selected.collectAsStateWithLifecycle()
    val query by model.query.collectAsStateWithLifecycle()
    val tab by model.tab.collectAsStateWithLifecycle()
    var settings by rememberSaveable { mutableStateOf(false) }
    var deleteTrip by rememberSaveable { mutableStateOf<String?>(null) }
    val country = state.countries.find { it.code == selected }
    BackHandler(selected != null) { model.open(null) }
    Scaffold(
        topBar = { TopAppBar(title={ Column {
            Text(if(country!=null) "Ел туралы" else "AtlasTrip", fontWeight=FontWeight.Bold)
            if(country==null) Text("Әлемді таныңыз. Сапарды жоспарлаңыз.",style=MaterialTheme.typography.labelMedium)
        } },navigationIcon={ if(selected!=null) IconButton(onClick={model.open(null)}) { Icon(Icons.AutoMirrored.Filled.ArrowBack,"Артқа") } },
            actions={
                IconButton(onClick=model::refresh,enabled=!state.loading) { Icon(Icons.Default.Refresh,"Жаңарту") }
                IconButton(onClick={settings=true}) { Icon(Icons.Default.Settings,"Баптаулар") }
            }) },
        bottomBar={ NavigationBar {
            NavigationBarItem(selected=tab==0,onClick={model.setTab(0)},icon={Icon(Icons.Default.Home,null)},label={Text("Елдер")})
            NavigationBarItem(selected=tab==1,onClick={model.setTab(1)},icon={Icon(Icons.Default.List,null)},label={Text("Сапарларым")})
        } }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).imePadding(), contentAlignment=Alignment.TopCenter) {
            Column(Modifier.widthIn(max=760.dp).fillMaxWidth()) {
                if(state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                Surface(color=MaterialTheme.colorScheme.secondaryContainer) {
                    Text(state.status,Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=8.dp),style=MaterialTheme.typography.bodySmall)
                }
                if(country!=null) {
                    CountryDetail(country,state,model,onRemove={deleteTrip=country.code})
                } else {
                    val savedCodes=state.trips.map { it.countryCode }.toSet()
                    val countries=filterCountries(state.countries.filter { tab==0 || it.code in savedCodes },query)
                    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                        item {
                            Text(if(tab==0) "Қайда барамыз?" else "Сапар жоспарлары",style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold)
                            Text(if(tab==0) "Анықтамалықта ${state.countries.size} ел мен аумақ бар" else "${savedCodes.size} бағыт сақталды",color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        item { OutlinedTextField(value=query,onValueChange=model::search,label={Text("Ел, астана немесе код")},
                            leadingIcon={Icon(Icons.Default.Search,null)},trailingIcon={ if(query.isNotEmpty()) IconButton(onClick={model.search("")}) {Icon(Icons.Default.Close,"Іздеуді тазарту")} },
                            singleLine=true,modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(16.dp)) }
                        if(countries.isEmpty()&&!state.loading) item {
                            Text(if(tab==1&&savedCodes.isEmpty()) "Сапарларыңыз осында көрінеді. Елді ашып, «Сапарға қосу» батырмасын басыңыз." else "Ештеңе табылмады. Басқа атауды енгізіңіз.",Modifier.padding(vertical=24.dp))
                        }
                        items(countries,key={it.code}) { c ->
                            ElevatedCard(onClick={model.open(c.code)},modifier=Modifier.fillMaxWidth()) {
                                Row(Modifier.padding(16.dp),verticalAlignment=Alignment.CenterVertically) {
                                    Text(c.flag.ifBlank { "◎" },fontSize=34.sp,modifier=Modifier.padding(end=14.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(c.name,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
                                        Text(c.capital,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                                        if(tab==1) {
                                            val tasks=state.items.filter {it.countryCode==c.code}
                                            Text("Орындалды: ${tasks.count {it.done}} / ${tasks.size}",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                    if(c.code in savedCodes) Icon(Icons.Default.Star,"Сапар сақталды",tint=MaterialTheme.colorScheme.primary)
                                    else Icon(Icons.Default.KeyboardArrowRight,null)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if(settings) SettingsDialog(model,onDismiss={settings=false})
    if(deleteTrip!=null) AlertDialog(onDismissRequest={deleteTrip=null},title={Text("Сапар жойылсын ба?")},
        text={Text("Осы сапардың чек-парағы да жойылады. Ел анықтамалықта қалады.")},
        confirmButton={TextButton(onClick={model.removeTrip(deleteTrip!!);deleteTrip=null}) {Text("Жою")}},
        dismissButton={TextButton(onClick={deleteTrip=null}) {Text("Бас тарту")}})
}

@Composable private fun CountryDetail(c:Country,state:TravelState,model:TravelViewModel,onRemove:()->Unit) {
    val saved=state.trips.any {it.countryCode==c.code}
    val tasks=state.items.filter {it.countryCode==c.code}
    var title by rememberSaveable(c.code) {mutableStateOf("")}
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        item { Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primaryContainer,RoundedCornerShape(24.dp)).padding(22.dp)) {
            Text(c.flag,fontSize=48.sp)
            Text(c.name,style=MaterialTheme.typography.headlineLarge,fontWeight=FontWeight.Bold)
            val identifier = if (c.code.startsWith("rest:")) "ISO коды жоқ" else c.code
            Text("${c.englishName} · $identifier",style=MaterialTheme.typography.bodyLarge)
        } }
        item { Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Detail("Астана",c.capital); Detail("Валюта",c.currencies); Detail("Тілдер",c.languages)
            Detail("Аймақ",when(c.region){"Asia"->"Азия";"Europe"->"Еуропа";"Africa"->"Африка";"Americas"->"Америка";"Oceania"->"Мұхит аралдары";else->c.region})
            Text(if(c.source=="api") "REST Countries v5 • ${DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(Date(c.updatedAt))}"
                else "REST Countries кірістірілген көшірмесі. Ақпарат ескірген болуы мүмкін.",style=MaterialTheme.typography.bodySmall)
        } } }
        item {
            if(!saved) Button(onClick={model.saveTrip(c.code)},modifier=Modifier.fillMaxWidth()) {Icon(Icons.Default.Add,null);Spacer(Modifier.width(8.dp));Text("Сапарға қосу")}
            else OutlinedButton(onClick=onRemove,modifier=Modifier.fillMaxWidth()) {Text("Сапарлардан жою")}
        }
        if(saved) {
            item {
                Text("Сапар чек-парағы",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
                Text("Орындалды: ${tasks.count {it.done}} / ${tasks.size}. Өзгерістер автоматты түрде сақталады.",style=MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(progress={if(tasks.isEmpty())0f else tasks.count {it.done}.toFloat()/tasks.size},modifier=Modifier.fillMaxWidth())
            }
            items(tasks,key={it.id}) {item ->
                Card(Modifier.fillMaxWidth()) { Row(Modifier.padding(start=6.dp,end=4.dp),verticalAlignment=Alignment.CenterVertically) {
                    Checkbox(checked=item.done,onCheckedChange={model.checkItem(item.id,it)})
                    Text(item.title,modifier=Modifier.weight(1f).padding(vertical=12.dp))
                    IconButton(onClick={model.deleteItem(item.id)}) {Icon(Icons.Default.Close,"Тармақты жою: ${item.title}")}
                } }
            }
            item {
                OutlinedTextField(value=title,onValueChange={title=it.take(80)},label={Text("Жаңа тармақ")},
                    supportingText={Text("${title.length}/80")},modifier=Modifier.fillMaxWidth(),singleLine=true)
                Button(onClick={model.addItem(c.code,title);title=""},enabled=validItemTitle(title)!=null,modifier=Modifier.fillMaxWidth()) {Text("Тармақ қосу")}
            }
        }
        item { Text("Кіру талаптарын консулдықтың ресми сайтынан тексеріңіз. Қосымша дайындық тізімін сақтайды, визалық режимді анықтамайды.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
@Composable private fun Detail(label:String,value:String) {Column { Text(label,style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary);Text(value.ifBlank {"Көрсетілмеген"},style=MaterialTheme.typography.bodyLarge) }}

@Composable private fun SettingsDialog(model:TravelViewModel,onDismiss:()->Unit) {
    var key by remember {mutableStateOf("")}
    AlertDialog(onDismissRequest=onDismiss,title={Text("Деректер көзі")},text={Column {
        Text("REST Countries v5. Жеке кілтсіз API тек Канада мысалын қайтарады. Кірістірілген анықтамалық пен тізімдер әрдайым қолжетімді.")
        Spacer(Modifier.height(12.dp))
        Text(if(model.hasKey()) "Жеке кілт осы құрылғыда сақталған." else "Қазір демо қолжетімділік пайдаланылады.",style=MaterialTheme.typography.bodySmall)
        OutlinedTextField(value=key,onValueChange={key=it},label={Text("Жеке API кілті")},visualTransformation=PasswordVisualTransformation(),singleLine=true,modifier=Modifier.fillMaxWidth())
        Text("Кілтті restcountries.com/sign-up сайтынан алыңыз. Ол қосымшаның жеке баптауларында сақталады. Бос өріс демо режимін қосады.",style=MaterialTheme.typography.bodySmall)
    }},confirmButton={TextButton(onClick={model.saveKey(key);onDismiss()}) {Text("Сақтау")}},dismissButton={TextButton(onClick=onDismiss) {Text("Жабу")}})
}

