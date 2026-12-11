package com.videofox.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Bg = Color(0xFF090B12)
private val Panel = Color(0xFF151A27)
private val Accent = Color(0xFF8B5CF6)
private val Muted = Color(0xFF9AA4B8)

class MainActivity : ComponentActivity() {
    private lateinit var api: VideoFoxApi
    private lateinit var sourceEngine: SourceEngine

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        api = VideoFoxApi()
        sourceEngine = SourceEngine(applicationContext)
        setContent { VideoFoxApp(api, sourceEngine) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VideoFoxApp(api: VideoFoxApi, sourceEngine: SourceEngine) {
    val scope = rememberCoroutineScope()
    var isArabic by remember { mutableStateOf(true) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("all") }
    var results by remember { mutableStateOf<List<Work>>(emptyList()) }
    var selectedWork by remember { mutableStateOf<Work?>(null) }
    var selectedEpisode by remember { mutableStateOf<Episode?>(null) }
    var selectedServer by remember { mutableStateOf<VideoServer?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var page by remember { mutableIntStateOf(1) }
    var total by remember { mutableIntStateOf(0) }
    var showSources by remember { mutableStateOf(false) }
    var sourceUrl by remember { mutableStateOf("") }
    var sources by remember { mutableStateOf(sourceEngine.savedSources()) }
    var inspections by remember { mutableStateOf<Map<String, SourceInspection>>(emptyMap()) }
    var sourceBusy by remember { mutableStateOf<String?>(null) }
    var sourceError by remember { mutableStateOf<String?>(null) }

    fun text(ar: String, en: String) = if (isArabic) ar else en
    fun runSearch(nextPage: Int = 1) {
        if (query.isBlank()) { error = text("اكتب اسم الفيلم أو المسلسل أولاً", "Enter a movie or series title first"); return }
        loading = true; error = null
        scope.launch {
            try {
                val response = withContext(Dispatchers.IO) { api.search(query.trim(), filter.takeIf { it != "all" }, nextPage) }
                results = if (nextPage == 1) response.results else results + response.results
                total = response.total; page = nextPage
                if (response.results.isEmpty() && nextPage == 1) notice = text("لم يتم العثور على نتائج", "No results found")
            } catch (e: Exception) { error = e.message ?: text("تعذر الاتصال بالخادم", "Could not reach the server") }
            finally { loading = false }
        }
    }
    fun loadWork(id: Long, type: String? = null) {
        loading = true; error = null
        scope.launch {
            try {
                val list = withContext(Dispatchers.IO) {
                    if (type == null) api.workById(id) else listOf(api.work(id, type))
                }
                if (list.size == 1) selectedWork = list.first() else results = list
            } catch (e: Exception) { error = e.message ?: "API error" }
            finally { loading = false }
        }
    }
    fun loadEpisode(id: Long) {
        loading = true; error = null
        scope.launch {
            try { selectedEpisode = withContext(Dispatchers.IO) { api.episode(id) } }
            catch (e: Exception) { error = e.message ?: "API error" }
            finally { loading = false }
        }
    }

    BackHandler(enabled = showSources || selectedServer != null || selectedEpisode != null || selectedWork != null) {
        when { showSources -> showSources = false; selectedServer != null -> selectedServer = null; selectedEpisode != null -> selectedEpisode = null; else -> selectedWork = null }
    }

    CompositionLocalProvider(LocalLayoutDirection provides if (isArabic) LayoutDirection.Rtl else LayoutDirection.Ltr) {
    MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Bg, surface = Panel)) {
        Scaffold(containerColor = Bg, topBar = {
            TopAppBar(
                title = { Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(painter = painterResource(R.drawable.video_fox_mark), contentDescription = "Video Fox",
                        modifier = Modifier.size(38.dp))
                    Spacer(Modifier.width(10.dp)); Column {
                        Text("VIDEO FOX", fontWeight = FontWeight.Black, letterSpacing = 1.4.sp, fontSize = 17.sp)
                        Text(text("اكتشف عالم الأفلام", "Discover movies & series"), color = Muted, fontSize = 10.sp)
                    }
                } }, actions = {
                    IconButton(onClick = { showSources = true }) { Icon(Icons.Default.AddLink, contentDescription = text("المصادر", "Sources"), tint = Color.White) }
                    TextButton(onClick = { isArabic = !isArabic }) { Text(if (isArabic) "EN" else "عربي", color = Color.White) }
                }, colors = TopAppBarDefaults.topAppBarColors(containerColor = Bg)
            )
        }) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
                Spacer(Modifier.height(8.dp))
                if (showSources) {
                    SourceManagerScreen(
                        ar = isArabic, url = sourceUrl, onUrl = { sourceUrl = it }, sources = sources,
                        inspections = inspections, busyUrl = sourceBusy, error = sourceError,
                        onAdd = {
                            try {
                                val added = sourceEngine.addSource(sourceUrl)
                                sources = sourceEngine.savedSources(); sourceUrl = ""; sourceError = null
                                sourceBusy = added.url
                                scope.launch {
                                    try { val result = withContext(Dispatchers.IO) { sourceEngine.inspect(added) }; inspections = inspections + (added.url to result) }
                                    catch (e: Exception) { sourceError = e.message ?: "تعذر تحليل الموقع" }
                                    finally { sourceBusy = null }
                                }
                            } catch (e: Exception) { sourceError = e.message }
                        },
                        onInspect = { item ->
                            sourceBusy = item.url; sourceError = null
                            scope.launch {
                                try { val result = withContext(Dispatchers.IO) { sourceEngine.inspect(item) }; inspections = inspections + (item.url to result) }
                                catch (e: Exception) { sourceError = e.message ?: "تعذر تحليل الموقع" }
                                finally { sourceBusy = null }
                            }
                        },
                        onRemove = { item -> sourceEngine.removeSource(item.url); sources = sourceEngine.savedSources(); inspections = inspections - item.url },
                        onBack = { showSources = false }
                    )
                } else if (selectedServer != null) {
                    VideoPlayer(selectedServer!!, isArabic, onBack = { selectedServer = null })
                } else if (selectedEpisode != null) {
                    DetailHeader(text("الحلقة", "Episode"), selectedEpisode!!.label, selectedEpisode!!.season)
                    ServerList(selectedEpisode!!.servers, isArabic) { selectedServer = it }
                    Button(onClick = { selectedEpisode = null }, modifier = Modifier.fillMaxWidth()) { Text(text("عودة", "Back")) }
                } else if (selectedWork != null) {
                    WorkDetails(selectedWork!!, isArabic, onEpisode = { loadEpisode(it) }, onPlay = { selectedServer = it }, onBack = { selectedWork = null })
                } else {
                    OutlinedButton(onClick = { showSources = true }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Link, null); Spacer(Modifier.width(8.dp))
                        Text(text("مصادر المواقع (${sources.size})", "Website sources (${sources.size})"))
                    }
                    Spacer(Modifier.height(8.dp))
                    HomeContent(isArabic, query, { query = it }, filter, { filter = it }, loading, error, results,
                        page, total, onSearch = { runSearch(1) }, onMore = { runSearch(page + 1) },
                        onOpen = { work -> loadWork(work.id, work.type) }, onOpenId = { id -> loadWork(id) }, onEpisodeId = { id -> loadEpisode(id) })
                }
                error?.let { Spacer(Modifier.height(8.dp)); Text(it, color = Color(0xFFFF7373), fontSize = 12.sp) }
                notice?.let { Text(it, color = Muted); notice = null }
            }
        }


    }
    }
}

@Composable
private fun SourceManagerScreen(
    ar: Boolean, url: String, onUrl: (String) -> Unit, sources: List<VideoSource>,
    inspections: Map<String, SourceInspection>, busyUrl: String?, error: String?,
    onAdd: () -> Unit, onInspect: (VideoSource) -> Unit, onRemove: (VideoSource) -> Unit, onBack: () -> Unit
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, null, tint = Color.White) }
                Text(if (ar) "إدارة مصادر المواقع" else "Website Sources", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
        }
        item {
            SectionCard(if (ar) "إضافة موقع" else "Add a website") {
                Text(if (ar) "أدخل رابط موقع تملك حق استخدام محتواه أو يسمح بعرض بياناته." else "Enter a website you are authorized to use or whose metadata is publicly available.", color = Muted, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = url, onValueChange = onUrl, modifier = Modifier.fillMaxWidth(), singleLine = true,
                    placeholder = { Text("https://example.com") }, leadingIcon = { Icon(Icons.Default.Link, null) })
                Spacer(Modifier.height(8.dp))
                Button(onClick = onAdd, enabled = url.isNotBlank() && busyUrl == null, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text(if (ar) "إضافة وفحص الموقع" else "Add and inspect")
                }
                if (error != null) Text(error, color = Color(0xFFFF7777), fontSize = 12.sp)
            }
        }
        item { Text(if (ar) "المصادر المضافة (${sources.size})" else "Added sources (${sources.size})", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp) }
        if (sources.isEmpty()) item { Text(if (ar) "لم تضف أي موقع بعد." else "No websites added yet.", color = Muted) }
        items(sources, key = { it.url }) { source ->
            SectionCard(runCatching { java.net.URI(source.url).host }.getOrNull() ?: source.url) {
                Text(source.url, color = Muted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val inspection = inspections[source.url]
                if (busyUrl == source.url) { Spacer(Modifier.height(8.dp)); LinearProgressIndicator(Modifier.fillMaxWidth()) }
                if (inspection != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(inspection.message, color = if (inspection.media.isEmpty()) Color(0xFFFFC36B) else Color(0xFF7DDFA2), fontSize = 12.sp)
                    inspection.media.take(20).forEach { media ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Movie, null, tint = Accent)
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(media.title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(media.kind, color = Muted, fontSize = 10.sp)
                            }
                            if (media.url != null) Icon(Icons.Default.OpenInNew, null, tint = Muted)
                        }
                    }
                    if (inspection.media.isEmpty()) Text(if (ar) "لن تظهر مكتبة هذا الموقع تلقائياً حتى يتوفر محلل متوافق معه." else "This site needs a compatible extractor before its catalog can be displayed.", color = Muted, fontSize = 11.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onInspect(source) }, enabled = busyUrl == null, modifier = Modifier.weight(1f)) { Text(if (ar) "فحص" else "Inspect") }
                    TextButton(onClick = { onRemove(source) }) { Text(if (ar) "حذف" else "Remove", color = Color(0xFFFF7777)) }
                }
            }
        }
        item {
            Text(if (ar) "ملاحظة: يدعم الفحص التلقائي حالياً بيانات Schema.org JSON-LD العامة. المواقع التي لا توفر هذه البيانات تحتاج إلى محلل مخصص. لا يتجاوز التطبيق تسجيل الدخول أو الحماية أو DRM." else "Automatic discovery currently supports public Schema.org JSON-LD. Other sites require a dedicated extractor. The app does not bypass login, protection, or DRM.", color = Muted, fontSize = 11.sp, lineHeight = 17.sp)
        }
    }
}

@Composable
private fun HomeContent(ar: Boolean, query: String, onQuery: (String) -> Unit, filter: String, onFilter: (String) -> Unit,
    loading: Boolean, error: String?, results: List<Work>, page: Int, total: Int, onSearch: () -> Unit,
    onMore: () -> Unit, onOpen: (Work) -> Unit, onOpenId: (Long) -> Unit, onEpisodeId: (Long) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF20133D), Color(0xFF101B2C))), RoundedCornerShape(22.dp)).padding(18.dp)) {
            Column {
                Text(if (ar) "عالمك الترفيهي يبدأ هنا" else "Your entertainment universe starts here", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(5.dp))
                Text(if (ar) "ابحث عن فيلمك أو مسلسلك المفضل" else "Find your next movie or series", color = Color(0xFFC5C9D7), fontSize = 12.sp)
                Spacer(Modifier.height(15.dp))
                OutlinedTextField(value = query, onValueChange = onQuery, modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(if (ar) "اسم الفيلم أو المسلسل..." else "Movie or series title...") }, singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Search, null) }, trailingIcon = {
                        IconButton(onClick = onSearch, enabled = !loading) { Icon(Icons.Default.ArrowForward, null, tint = Accent) }
                    }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Accent, unfocusedBorderColor = Color(0xFF42445B)))
            }
        }
        Spacer(Modifier.height(13.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("all" to if (ar) "الكل" else "All", "movie" to if (ar) "أفلام" else "Movies", "series" to if (ar) "مسلسلات" else "Series").forEach { (id, label) ->
                FilterChip(selected = filter == id, onClick = { onFilter(id) }, label = { Text(label) })
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(if (ar) "نتائج البحث" else "Search results", color = Color.White, fontWeight = FontWeight.Bold)
            if (total > 0) Text("${results.size} / $total", color = Muted, fontSize = 11.sp)
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 8.dp), color = Accent)
        if (results.isEmpty() && !loading) Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.LocalMovies, null, tint = Color(0xFF444B60), modifier = Modifier.size(54.dp))
                Text(if (ar) "ابحث لتظهر النتائج هنا" else "Search to see results here", color = Muted, fontSize = 13.sp)
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.weight(1f)) {
                items(results, key = { "${it.type}-${it.id}" }) { work ->
                    WorkCard(work, ar) { onOpen(work) }
                }
                if (results.size < total) item { OutlinedButton(onClick = onMore, modifier = Modifier.fillMaxWidth()) { Text(if (ar) "تحميل المزيد" else "Load more") } }
            }
        }
        var idText by remember { mutableStateOf("") }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(value = idText, onValueChange = { idText = it.filter(Char::isDigit).take(12) }, modifier = Modifier.weight(1f),
                label = { Text(if (ar) "فتح باستخدام ID" else "Open by ID") }, singleLine = true)
            Spacer(Modifier.width(8.dp))
            Button(onClick = { idText.toLongOrNull()?.let(onOpenId) }, enabled = idText.isNotBlank()) { Text(if (ar) "فتح" else "Open") }
        }
        var episodeIdText by remember { mutableStateOf("") }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(value = episodeIdText, onValueChange = { episodeIdText = it.filter(Char::isDigit).take(12) },
                modifier = Modifier.weight(1f), label = { Text(if (ar) "فتح حلقة باستخدام ID" else "Open episode by ID") }, singleLine = true)
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = { episodeIdText.toLongOrNull()?.let(onEpisodeId) }, enabled = episodeIdText.isNotBlank()) {
                Text(if (ar) "فتح" else "Open")
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun WorkCard(work: Work, ar: Boolean, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(width = 62.dp, height = 82.dp).background(Brush.linearGradient(listOf(Accent.copy(.55f), Color(0xFF172C49))), RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                Icon(if (work.type == "series") Icons.Default.Tv else Icons.Default.Movie, null, tint = Color.White, modifier = Modifier.size(27.dp))
            }
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text(work.title.ifBlank { if (ar) "بدون عنوان" else "Untitled" }, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(5.dp))
                Text("${if (work.type == "series") if (ar) "مسلسل" else "Series" else if (ar) "فيلم" else "Movie"}  •  ${work.year}", color = Muted, fontSize = 11.sp)
                work.rating?.let { Text("★ $it", color = Color(0xFFFBBF24), fontSize = 12.sp) }
                Text(work.genres.joinToString(" • "), color = Muted, fontSize = 10.sp, maxLines = 1)
            }
            Icon(Icons.Default.ChevronRight, null, tint = Muted)
        }
    }
}

@Composable
private fun WorkDetails(work: Work, ar: Boolean, onEpisode: (Long) -> Unit, onPlay: (VideoServer) -> Unit, onBack: () -> Unit) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { TextButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, null); Text(if (ar) "رجوع" else "Back") } }
        item { DetailHeader(if (work.type == "series") if (ar) "مسلسل" else "Series" else if (ar) "فيلم" else "Movie", work.title, "${work.year}  •  ${work.rating?.let { "★ $it" } ?: "—"}") }
        if (work.genres.isNotEmpty()) item { Text(work.genres.joinToString("  •  "), color = Accent, fontSize = 12.sp) }
        if (work.description.isNotBlank()) item { SectionCard(if (ar) "القصة" else "Overview") { Text(work.description, color = Color(0xFFD4D8E2), lineHeight = 21.sp) } }
        if (work.runtime != null) item { Text("${work.runtime} ${if (ar) "دقيقة" else "min"}", color = Muted) }
        if (work.trailer.startsWith("https://") || work.trailer.startsWith("http://")) item {
            val context = LocalContext.current
            OutlinedButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(work.trailer))) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.PlayCircle, null); Text(if (ar) "مشاهدة الإعلان" else "Watch trailer")
            }
        }
        if (work.type == "movie") item { SectionCard(if (ar) "سيرفرات التشغيل" else "Playback servers") { ServerList(work.servers, ar, onPlay) } }
        else {
            item { Text(if (ar) "المواسم" else "Seasons", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp) }
            if (work.seasons.isEmpty()) item { Text(if (ar) "لا توجد مواسم متاحة" else "No seasons available", color = Muted) }
            work.seasons.forEach { season ->
                item { SectionCard("${season.name}  •  ${season.episodesCount} ${if (ar) "حلقة" else "episodes"}") {
                    if (season.episodes.isEmpty()) Text(if (ar) "لا توجد حلقات في الاستجابة" else "No episodes in response", color = Muted)
                    season.episodes.forEach { ep ->
                        Row(Modifier.fillMaxWidth().clickable { onEpisode(ep.id) }.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.PlayCircleOutline, null, tint = Accent); Spacer(Modifier.width(8.dp))
                            Text(ep.label.ifBlank { "Episode ${ep.id}" }, color = Color.White, modifier = Modifier.weight(1f))
                            Icon(Icons.Default.ChevronRight, null, tint = Muted)
                        }
                        HorizontalDivider(color = Color(0xFF30364A))
                    }
                } }
            }
        }
    }
}

@Composable
private fun DetailHeader(kind: String, title: String, subtitle: String?) {
    Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF251847), Panel)), RoundedCornerShape(20.dp)).padding(18.dp)) {
        Text(kind.uppercase(), color = Color(0xFFB9A1FF), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
        Spacer(Modifier.height(7.dp)); Text(title, color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
        if (!subtitle.isNullOrBlank()) { Spacer(Modifier.height(6.dp)); Text(subtitle, color = Muted, fontSize = 12.sp) }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) { Text(title, color = Color.White, fontWeight = FontWeight.Bold); Spacer(Modifier.height(9.dp)); content() }
    }
}

@Composable
private fun ServerList(servers: List<VideoServer>, ar: Boolean, onPlay: (VideoServer) -> Unit) {
    if (servers.isEmpty()) { Text(if (ar) "لا توجد سيرفرات في استجابة API" else "No servers returned by API", color = Muted, fontSize = 12.sp); return }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        servers.forEach { server ->
            Row(Modifier.fillMaxWidth().background(Color(0xFF20283A), RoundedCornerShape(12.dp)).clickable { onPlay(server) }.padding(11.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.PlayCircleFilled, null, tint = Accent); Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(server.name.ifBlank { if (ar) "سيرفر" else "Server" }, color = Color.White, fontWeight = FontWeight.Medium)
                    if (server.quality.isNotBlank()) Text(server.quality, color = Muted, fontSize = 11.sp)
                }
                Text(if (ar) "تشغيل" else "Play", color = Accent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun VideoPlayer(server: VideoServer, ar: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    val player = remember(server.url) { ExoPlayer.Builder(context).build().apply { setMediaItem(MediaItem.fromUri(server.url)); prepare(); playWhenReady = true } }
    DisposableEffect(player) { onDispose { player.release() } }
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, null, tint = Color.White) }
            Column {
                Text(server.name, color = Color.White, fontWeight = FontWeight.Bold)
                Text(server.quality.ifBlank { server.url.hostSafe() }, color = Muted, fontSize = 10.sp)
            }
        }
        AndroidView(factory = { ctx -> PlayerView(ctx).apply { this.player = player; useController = true } }, modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f))
        Text("${server.url.hostSafe()}", color = Muted, fontSize = 10.sp, modifier = Modifier.padding(top = 8.dp))
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(server.url))) }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.OpenInNew, null); Spacer(Modifier.width(8.dp)); Text(if (ar) "فتح بمشغل خارجي" else "Open in external player")
        }
    }
}

private fun String.hostSafe(): String = try { Uri.parse(this).host ?: this.take(60) } catch (_: Exception) { take(60) }