package com.unograce.ksqlite

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.unograce.ksqlite.ui.theme.KsqliteDemoTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            KsqliteDemoTheme {
                val context = LocalContext.current
                val scope = rememberCoroutineScope()
                var tableBrowserMode by remember { mutableStateOf<Boolean?>(null) } // null = home, false = local, true = remote
                var showMetaTable by remember { mutableStateOf(false) }
                var showMultipartTest by remember { mutableStateOf(false) }

                var selectedCodec by remember { mutableStateOf(DbCodecKind.ZSTD) }
                var useDictionary by remember { mutableStateOf(true) }
                var useHttpsStack by remember { mutableStateOf(false) }
                var remoteUrlInput by remember { mutableStateOf("") }
                var chunkSize by remember { mutableIntStateOf(EncryptedCompressedDbContainer.DEFAULT_REMOTE_CHUNK_SIZE) }
                var useDiskCache by remember { mutableStateOf(false) }
                var throttle by remember { mutableStateOf(NetworkThrottleProfile.NONE) }

                val selection = remember(selectedCodec, useDictionary) {
                    DbSelection(
                        codec = selectedCodec,
                        useDictionary = selectedCodec.supportsDictionary && useDictionary
                    )
                }

                var isBootstrapping by remember { mutableStateOf(!ChinookBootstrapper.isBootstrapped(context)) }
                var bootstrapStatus by remember { mutableStateOf("Bootstrapping Chinook DBs...") }
                var isLoading by remember { mutableStateOf(false) }
                var sizeComparison by remember { mutableStateOf<DbSizeComparison?>(null) }
                var chinookStats by remember { mutableStateOf<ChinookDbStats?>(null) }
                var error by remember { mutableStateOf<String?>(null) }

                LaunchedEffect(selection, useHttpsStack, chunkSize, useDiskCache, throttle) {
                    isLoading = false
                    chinookStats = null
                    error = null
                    try {
                        withContext(Dispatchers.IO) {
                            if (!ChinookBootstrapper.isBootstrapped(context)) {
                                isBootstrapping = true
                                ChinookBootstrapper.ensureBootstrapped(context) { msg ->
                                    bootstrapStatus = msg
                                }
                                isBootstrapping = false
                            }
                            sizeComparison = ChinookRepository.loadSizeComparison(context, selection)
                        }
                    } catch (t: Throwable) {
                        isBootstrapping = false
                        Log.e("CompressedDbDemo", "Bootstrap / size comparison failed", t)
                        error = t.stackTraceToString()
                    }
                }

                val loadStatsAction: () -> Unit = {
                    if (!isLoading && !isBootstrapping) {
                        isLoading = true
                        error = null
                        scope.launch {
                            try {
                                val source = if (useHttpsStack) {
                                    DbSource.RemoteHttps(remoteUrlInput.trim().ifEmpty { null })
                                } else {
                                    DbSource.LocalAsset
                                }
                                chinookStats = withContext(Dispatchers.IO) {
                                    ChinookRepository.loadStats(
                                        context = context,
                                        selection = selection,
                                        source = source,
                                        chunkSize = chunkSize,
                                        useDiskCache = useDiskCache,
                                        throttle = throttle
                                    )
                                }
                            } catch (t: Throwable) {
                                Log.e("CompressedDbDemo", "Failed loading DB stats for ${selection.assetFileName}", t)
                                error = t.stackTraceToString()
                            } finally {
                                isLoading = false
                            }
                        }
                    }
                }

                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    val useRemoteTables = tableBrowserMode
                    if (showMultipartTest) {
                        MultipartTestScreen(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                                .padding(16.dp),
                            selection = selection,
                            useHttps = useHttpsStack,
                            remoteUrl = remoteUrlInput.trim().ifEmpty { null },
                            chunkSize = chunkSize,
                            useDiskCache = useDiskCache,
                            throttle = throttle,
                            onBack = { showMultipartTest = false }
                        )
                    } else if (showMetaTable) {
                        MetaTableScreen(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                                .padding(16.dp),
                            selection = selection,
                            onBack = { showMetaTable = false }
                        )
                    } else if (useRemoteTables != null) {
                        ChinookTablesScreen(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                                .padding(16.dp),
                            selection = selection,
                            useHttps = useRemoteTables,
                            remoteUrl = remoteUrlInput.trim().ifEmpty { null },
                            chunkSize = chunkSize,
                            useDiskCache = useDiskCache,
                            throttle = throttle,
                            onBack = { tableBrowserMode = null }
                        )
                    } else {
                        HomeScreen(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                                .padding(16.dp),
                            selectedCodec = selectedCodec,
                            useDictionary = useDictionary,
                            useHttpsStack = useHttpsStack,
                            remoteUrlInput = remoteUrlInput,
                            chunkSize = chunkSize,
                            useDiskCache = useDiskCache,
                            throttle = throttle,
                            isBootstrapping = isBootstrapping,
                            bootstrapStatus = bootstrapStatus,
                            isLoading = isLoading,
                            sizeComparison = sizeComparison,
                            chinookStats = chinookStats,
                            error = error,
                            onSelectCodec = { selectedCodec = it },
                            onToggleDictionary = { useDictionary = it },
                            onRemoteUrlChange = { remoteUrlInput = it },
                            onSelectChunkSize = { chunkSize = it },
                            onToggleDiskCache = { useDiskCache = it },
                            onSelectThrottle = { throttle = it },
                            onClearDiskCache = { DiskCachedRemoteRangeClient.clearCache(context) },
                            onSelectMode = { useHttpsStack = it },
                            onLoadStats = loadStatsAction,
                            onOpenTables = { tableBrowserMode = useHttpsStack },
                            onOpenMetaTable = { showMetaTable = true },
                            onOpenMultipartTest = { showMultipartTest = true }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    selectedCodec: DbCodecKind,
    useDictionary: Boolean,
    useHttpsStack: Boolean,
    remoteUrlInput: String,
    chunkSize: Int,
    useDiskCache: Boolean,
    throttle: NetworkThrottleProfile,
    isBootstrapping: Boolean,
    bootstrapStatus: String,
    isLoading: Boolean,
    sizeComparison: DbSizeComparison?,
    chinookStats: ChinookDbStats?,
    error: String?,
    onSelectCodec: (DbCodecKind) -> Unit,
    onToggleDictionary: (Boolean) -> Unit,
    onRemoteUrlChange: (String) -> Unit,
    onSelectChunkSize: (Int) -> Unit,
    onToggleDiskCache: (Boolean) -> Unit,
    onSelectThrottle: (NetworkThrottleProfile) -> Unit,
    onClearDiskCache: () -> Unit,
    onSelectMode: (Boolean) -> Unit,
    onLoadStats: () -> Unit,
    onOpenTables: () -> Unit,
    onOpenMetaTable: () -> Unit,
    onOpenMultipartTest: () -> Unit
) {
    val context = LocalContext.current

    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "ksqlite Chinook Benchmark",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )

        if (isBootstrapping) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator()
                    Text(bootstrapStatus)
                }
            }
            return@Column
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Select Database Codec", fontWeight = FontWeight.Bold)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    DbCodecKind.entries.forEach { codec ->
                        FilterChip(
                            selected = selectedCodec == codec,
                            onClick = { onSelectCodec(codec) },
                            label = { Text(codec.label) }
                        )
                    }
                }

                if (selectedCodec.supportsDictionary) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Use Dictionary (_dic.db)", fontWeight = FontWeight.Medium)
                            Text(
                                text = "Implicitly loaded from outer dicts table",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Switch(
                            checked = useDictionary,
                            onCheckedChange = onToggleDictionary
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Mode", fontWeight = FontWeight.Medium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !useHttpsStack,
                            onClick = { onSelectMode(false) },
                            label = { Text("Local") }
                        )
                        FilterChip(
                            selected = useHttpsStack,
                            onClick = { onSelectMode(true) },
                            label = { Text("Remote") }
                        )
                    }
                }
            }
        }

        if (isLoading) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator()
                Text("Opening Chinook DB & querying Room stats...")
            }
        } else if (error != null) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "STATUS: FAILED",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        OutlinedButton(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("Error", error))
                            }
                        ) {
                            Text("Copy Error")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    SelectionContainer {
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }
        } else if (chinookStats != null) {
            val savedBytes = chinookStats.uncompressedSizeBytes - chinookStats.compressedSizeBytes
            val savedPercent = if (chinookStats.uncompressedSizeBytes > 0) {
                100.0 * savedBytes / chinookStats.uncompressedSizeBytes
            } else 0.0

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "${chinookStats.displayName} (${chinookStats.dbFileName})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text("Stack: ${chinookStats.transportLabel}")
                    Text("Cipher: ${chinookStats.cipherName}")
                    Text("Uncompressed DB: ${formatBytes(chinookStats.uncompressedSizeBytes)} (${chinookStats.uncompressedSizeBytes} B)")
                    Text("Selected DB size: ${formatBytes(chinookStats.compressedSizeBytes)} (${chinookStats.compressedSizeBytes} B)")
                    if (savedBytes > 0) {
                        Text(
                            text = "Saved: ${formatBytes(savedBytes)} (${"%.1f".format(savedPercent)}% smaller)",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (chinookStats.outerPageCount > 0) {
                        Text("Outer pages: ${chinookStats.outerPageCount} pages @ ${chinookStats.pageSize} B")
                    }
                    Text(
                        text = if (chinookStats.dictSizeBytes > 0) {
                            "Dictionary: ${formatBytes(chinookStats.dictSizeBytes)} (${chinookStats.dictSizeBytes} B)"
                        } else {
                            "Dictionary: None"
                        }
                    )
                    Text("Tables: ${chinookStats.tableCounts.size} • Total rows: ${chinookStats.totalRows}")
                    Text(
                        text = chinookStats.tableCounts.entries.joinToString(" • ") { "${it.key}=${it.value}" },
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text("Room stats query: ${chinookStats.queryTimeMs} ms • ${chinookStats.decompressCount} decompressions")
                    if (chinookStats.httpRangeRequests > 0 || chinookStats.diskCacheHits > 0) {
                        Text("HTTP requests: ${chinookStats.httpRangeRequests} (${chinookStats.httpRangesCount} ranges) • Disk cache hits: ${chinookStats.diskCacheHits}")
                    }
                }
            }
        } else if (sizeComparison != null) {
            val savedBytes = sizeComparison.uncompressedSizeBytes - sizeComparison.compressedSizeBytes
            val savedPercent = if (sizeComparison.uncompressedSizeBytes > 0) {
                100.0 * savedBytes / sizeComparison.uncompressedSizeBytes
            } else 0.0

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "${sizeComparison.displayName} (${sizeComparison.dbFileName})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text("Uncompressed DB: ${formatBytes(sizeComparison.uncompressedSizeBytes)} (${sizeComparison.uncompressedSizeBytes} B)")
                    Text("Selected DB size: ${formatBytes(sizeComparison.compressedSizeBytes)} (${sizeComparison.compressedSizeBytes} B)")
                    if (savedBytes > 0) {
                        Text(
                            text = "Saved: ${formatBytes(savedBytes)} (${"%.1f".format(savedPercent)}% smaller)",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Button(
                        onClick = onLoadStats,
                        enabled = !isLoading,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Load Stats")
                    }
                }
            }
        }

        if (useHttpsStack) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Remote Range Settings", fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = remoteUrlInput,
                        onValueChange = onRemoteUrlChange,
                        label = { Text("Optional HTTPS URL (blank = local HTTP Range)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Remote Chunk Size", style = MaterialTheme.typography.labelMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(
                            16 * 1024 to "16 KB",
                            32 * 1024 to "32 KB",
                            64 * 1024 to "64 KB",
                            128 * 1024 to "128 KB",
                            256 * 1024 to "256 KB"
                        ).forEach { (bytes, label) ->
                            FilterChip(
                                selected = chunkSize == bytes,
                                onClick = { onSelectChunkSize(bytes) },
                                label = { Text(label) }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Disk Chunk Cache")
                            Switch(
                                checked = useDiskCache,
                                onCheckedChange = onToggleDiskCache
                            )
                        }
                        OutlinedButton(onClick = onClearDiskCache) {
                            Text("Clear Cache")
                        }
                    }
                    Text("Local Server Throttle", style = MaterialTheme.typography.labelMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        NetworkThrottleProfile.entries.forEach { profile ->
                            FilterChip(
                                selected = throttle == profile,
                                onClick = { onSelectThrottle(profile) },
                                label = { Text(profile.label) }
                            )
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onOpenTables,
                enabled = !isLoading,
                modifier = Modifier.weight(1f)
            ) {
                Text("Tables (${if (useHttpsStack) "Remote" else "Local"})")
            }
            OutlinedButton(
                onClick = onOpenMetaTable,
                enabled = !isLoading,
                modifier = Modifier.weight(1f)
            ) {
                Text("Meta Table")
            }
        }
        OutlinedButton(
            onClick = onOpenMultipartTest,
            enabled = !isLoading,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Test Multipart IN (${if (useHttpsStack) "Remote" else "Local"})")
        }
    }
}

@Composable
fun ChinookTablesScreen(
    modifier: Modifier = Modifier,
    selection: DbSelection,
    useHttps: Boolean,
    remoteUrl: String?,
    chunkSize: Int,
    useDiskCache: Boolean,
    throttle: NetworkThrottleProfile,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pageSizes = listOf(60, 250, 500, 750, 1000, 1250)

    var selectedTable by remember { mutableStateOf<String?>(ChinookRepository.CHINOOK_TABLES.first()) }
    var selectedJoin by remember { mutableStateOf<ChinookJoinQuery?>(null) }
    var rowPageSize by remember { mutableIntStateOf(60) }
    var isLoading by remember { mutableStateOf(true) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var columns by remember { mutableStateOf<List<String>>(emptyList()) }
    var rows by remember { mutableStateOf<List<TableRowItem>>(emptyList()) }
    var totalInTable by remember { mutableStateOf(0L) }
    var offset by remember { mutableIntStateOf(0) }
    var hasMore by remember { mutableStateOf(false) }
    var lastQueryMs by remember { mutableStateOf(0L) }
    var lastDecompressCount by remember { mutableIntStateOf(0) }
    var lastHttpRangeRequests by remember { mutableIntStateOf(0) }
    var lastHttpRangesCount by remember { mutableIntStateOf(0) }
    var lastDiskCacheHits by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }

    val activeLabel = selectedJoin?.label ?: selectedTable ?: ""

    LaunchedEffect(selectedTable, selectedJoin, rowPageSize, selection, useHttps, remoteUrl, chunkSize, useDiskCache, throttle) {
        isLoading = true
        error = null
        try {
            val page = withContext(Dispatchers.IO) {
                val source = if (useHttps) DbSource.RemoteHttps(remoteUrl) else DbSource.LocalAsset
                val join = selectedJoin
                if (join != null) {
                    ChinookRepository.loadJoinQueryRows(
                        context = context,
                        selection = selection,
                        source = source,
                        joinQuery = join,
                        limit = rowPageSize,
                        offset = 0,
                        chunkSize = chunkSize,
                        useDiskCache = useDiskCache,
                        throttle = throttle
                    )
                } else {
                    ChinookRepository.loadTableRows(
                        context = context,
                        selection = selection,
                        source = source,
                        tableName = selectedTable ?: ChinookRepository.CHINOOK_TABLES.first(),
                        limit = rowPageSize,
                        offset = 0,
                        chunkSize = chunkSize,
                        useDiskCache = useDiskCache,
                        throttle = throttle
                    )
                }
            }
            columns = page.columns
            rows = page.rows
            totalInTable = page.totalRowsInTable
            offset = page.rows.size
            hasMore = page.rows.size == rowPageSize
            lastQueryMs = page.queryTimeMs
            lastDecompressCount = page.decompressCount
            lastHttpRangeRequests = page.httpRangeRequests
            lastHttpRangesCount = page.httpRangesCount
            lastDiskCacheHits = page.diskCacheHits
        } catch (t: Throwable) {
            Log.e("CompressedDbDemo", "Failed to query $activeLabel", t)
            error = t.stackTraceToString()
        } finally {
            isLoading = false
        }
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(onClick = onBack) {
                Text("Back")
            }
            Text(
                text = "${selection.displayName} (${if (useHttps) "REMOTE" else "LOCAL"})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ChinookRepository.CHINOOK_TABLES.forEach { table ->
                FilterChip(
                    selected = selectedJoin == null && selectedTable == table,
                    onClick = {
                        selectedJoin = null
                        selectedTable = table
                    },
                    label = { Text(table) }
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Joins:", style = MaterialTheme.typography.labelMedium)
            ChinookJoinQuery.entries.forEach { join ->
                FilterChip(
                    selected = selectedJoin == join,
                    onClick = { selectedJoin = join },
                    label = { Text(join.label) }
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Page size:", style = MaterialTheme.typography.labelMedium)
            pageSizes.forEach { size ->
                FilterChip(
                    selected = rowPageSize == size,
                    onClick = { rowPageSize = size },
                    label = { Text("$size") }
                )
            }
        }

        if (isLoading) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator()
                Text("Querying $activeLabel...")
            }
        } else if (error != null) {
            SelectionContainer {
                Text(
                    text = error ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        } else {
            val httpSuffix = if (useHttps) " • $lastHttpRangeRequests HTTP requests ($lastHttpRangesCount ranges) • $lastDiskCacheHits disk hits" else ""
            val summaryText = "$activeLabel: ${rows.size} rows • ${lastQueryMs} ms • $lastDecompressCount decompressions$httpSuffix"
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SelectionContainer(modifier = Modifier.weight(1f)) {
                    Text(
                        text = summaryText,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                }
                OutlinedButton(
                    onClick = {
                        val details = buildString {
                            appendLine("DB: ${selection.displayName} (${selection.assetFileName})")
                            appendLine("Mode: ${if (useHttps) "Remote" else "Local"} | Chunk: ${chunkSize / 1024}KB | DiskCache: $useDiskCache | Throttle: ${throttle.label}")
                            appendLine(summaryText)
                            rows.take(5).forEach { r ->
                                appendLine("- ${r.header}: ${r.body}")
                            }
                        }
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("Table Details", details))
                    }
                ) {
                    Text("Copy")
                }
            }
            val tableHorizontalScroll = rememberScrollState()
            Column(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .horizontalScroll(tableHorizontalScroll)
                ) {
                    if (columns.isNotEmpty()) {
                        Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
                            Row {
                                columns.forEach { colName ->
                                    Text(
                                        text = colName,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .width(140.dp)
                                            .padding(horizontal = 10.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                        HorizontalDivider()
                    }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 12.dp)
                    ) {
                        itemsIndexed(
                            items = rows,
                            key = { _, row -> row.key }
                        ) { index, row ->
                            val rowBg = if (index % 2 == 0) {
                                MaterialTheme.colorScheme.surface
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                            }
                            val cellValues = if (row.values.isNotEmpty()) row.values else listOf(row.body)
                            Row(modifier = Modifier.background(rowBg)) {
                                cellValues.forEach { cell ->
                                    Text(
                                        text = cell,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .width(140.dp)
                                            .padding(horizontal = 10.dp, vertical = 8.dp)
                                    )
                                }
                            }
                            HorizontalDivider(thickness = 0.5.dp)
                        }
                    }
                }

                if (hasMore) {
                    Button(
                        onClick = {
                            if (!isLoadingMore) {
                                isLoadingMore = true
                                scope.launch {
                                    try {
                                        val nextPage = withContext(Dispatchers.IO) {
                                            val source = if (useHttps) DbSource.RemoteHttps(remoteUrl) else DbSource.LocalAsset
                                            val join = selectedJoin
                                            if (join != null) {
                                                ChinookRepository.loadJoinQueryRows(
                                                    context = context,
                                                    selection = selection,
                                                    source = source,
                                                    joinQuery = join,
                                                    limit = rowPageSize,
                                                    offset = offset,
                                                    chunkSize = chunkSize,
                                                    useDiskCache = useDiskCache,
                                                    throttle = throttle
                                                )
                                            } else {
                                                ChinookRepository.loadTableRows(
                                                    context = context,
                                                    selection = selection,
                                                    source = source,
                                                    tableName = selectedTable ?: ChinookRepository.CHINOOK_TABLES.first(),
                                                    limit = rowPageSize,
                                                    offset = offset,
                                                    chunkSize = chunkSize,
                                                    useDiskCache = useDiskCache,
                                                    throttle = throttle
                                                )
                                            }
                                        }
                                        if (columns.isEmpty()) {
                                            columns = nextPage.columns
                                        }
                                        rows = rows + nextPage.rows
                                        offset += nextPage.rows.size
                                        hasMore = nextPage.rows.size == rowPageSize
                                        lastQueryMs = nextPage.queryTimeMs
                                        lastDecompressCount = nextPage.decompressCount
                                        lastHttpRangeRequests = nextPage.httpRangeRequests
                                        lastHttpRangesCount = nextPage.httpRangesCount
                                        lastDiskCacheHits = nextPage.diskCacheHits
                                    } catch (t: Throwable) {
                                        Log.e("CompressedDbDemo", "Failed to load more rows", t)
                                        error = t.stackTraceToString()
                                    } finally {
                                        isLoadingMore = false
                                    }
                                }
                            }
                        },
                        enabled = !isLoadingMore,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                    ) {
                        Text(if (isLoadingMore) "Loading..." else "Load +$rowPageSize more rows")
                    }
                }
            }
        }
    }
}

@Composable
fun MetaTableScreen(
    modifier: Modifier = Modifier,
    selection: DbSelection,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pageSize = 100

    var isLoading by remember { mutableStateOf(true) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var tableExists by remember { mutableStateOf(true) }
    var totalRows by remember { mutableStateOf(0L) }
    var queryMs by remember { mutableStateOf(0L) }
    var rows by remember { mutableStateOf<List<MetaTrackRow>>(emptyList()) }
    var offset by remember { mutableIntStateOf(0) }
    var hasMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(selection) {
        isLoading = true
        error = null
        try {
            val page = withContext(Dispatchers.IO) {
                ChinookRepository.loadMetaTrack(context, selection, limit = pageSize, offset = 0)
            }
            tableExists = page.tableExists
            totalRows = page.totalRows
            queryMs = page.queryTimeMs
            rows = page.rows
            offset = page.rows.size
            hasMore = page.rows.size == pageSize
        } catch (t: Throwable) {
            Log.e("CompressedDbDemo", "Failed to load meta_Track", t)
            error = t.stackTraceToString()
        } finally {
            isLoading = false
        }
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(onClick = onBack) {
                Text("Back")
            }
            Text(
                text = "meta_Track (${selection.displayName})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }

        if (isLoading) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator()
                Text("Reading outer meta_Track...")
            }
        } else if (error != null) {
            SelectionContainer {
                Text(
                    text = error ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        } else if (!tableExists) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "meta_Track is not present in ${selection.assetFileName}.",
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            Text(
                text = "Total rows: $totalRows (1 row per inner page) • Loaded in $queryMs ms",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(
                    items = rows,
                    key = { "${it.firstTrackId}:${it.innerPageNo}" }
                ) { row ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = "firstTrackId=${row.firstTrackId} -> innerPage=${row.innerPageNo}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "outer_offset=${row.outerOffset} B • outer_length=${row.outerLength} B",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }

                if (hasMore) {
                    item(key = "load_more_meta") {
                        Button(
                            onClick = {
                                if (!isLoadingMore) {
                                    isLoadingMore = true
                                    scope.launch {
                                        try {
                                            val next = withContext(Dispatchers.IO) {
                                                ChinookRepository.loadMetaTrack(context, selection, limit = pageSize, offset = offset)
                                            }
                                            rows = rows + next.rows
                                            offset += next.rows.size
                                            hasMore = next.rows.size == pageSize
                                        } catch (t: Throwable) {
                                            error = t.stackTraceToString()
                                        } finally {
                                            isLoadingMore = false
                                        }
                                    }
                                }
                            },
                            enabled = !isLoadingMore,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (isLoadingMore) "Loading..." else "Load +$pageSize more rows")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MultipartTestScreen(
    modifier: Modifier = Modifier,
    selection: DbSelection,
    useHttps: Boolean,
    remoteUrl: String?,
    chunkSize: Int,
    useDiskCache: Boolean,
    throttle: NetworkThrottleProfile,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val countOptions = listOf(4, 8, 16, 32, 64, 128)
    val maxRangeOptions = listOf(16, 64, 250, 500)

    var itemCount by remember { mutableIntStateOf(4) }
    var maxMultipartRanges by remember { mutableIntStateOf(EncryptedCompressedDbContainer.DEFAULT_MAX_MULTIPART_RANGES) }
    var spreadMode by remember { mutableStateOf(MultipartSpreadMode.EVENLY_SPACED) }
    var isRunning by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<MultipartTestResult?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(onClick = onBack) {
                Text("Back")
            }
            Text(
                text = "Multipart IN (${if (useHttps) "REMOTE" else "LOCAL"})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "${selection.displayName} (${selection.assetFileName})",
                    fontWeight = FontWeight.SemiBold
                )
                Text("Scattered Tracks Count", style = MaterialTheme.typography.labelMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    countOptions.forEach { count ->
                        FilterChip(
                            selected = itemCount == count,
                            onClick = { itemCount = count },
                            label = { Text("$count") }
                        )
                    }
                }
                Text("Distribution", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MultipartSpreadMode.entries.forEach { mode ->
                        FilterChip(
                            selected = spreadMode == mode,
                            onClick = { spreadMode = mode },
                            label = { Text(mode.label) }
                        )
                    }
                }
                if (useHttps) {
                    Text("Max Ranges / Request (Cloudflare cap = 500)", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        maxRangeOptions.forEach { cap ->
                            FilterChip(
                                selected = maxMultipartRanges == cap,
                                onClick = { maxMultipartRanges = cap },
                                label = { Text("$cap") }
                            )
                        }
                    }
                }
                Button(
                    onClick = {
                        if (!isRunning) {
                            isRunning = true
                            error = null
                            scope.launch {
                                try {
                                    val source = if (useHttps) DbSource.RemoteHttps(remoteUrl) else DbSource.LocalAsset
                                    result = withContext(Dispatchers.IO) {
                                        ChinookRepository.runMultipartInTest(
                                            context = context,
                                            selection = selection,
                                            source = source,
                                            itemCount = itemCount,
                                            spreadMode = spreadMode,
                                            chunkSize = chunkSize,
                                            maxMultipartRanges = maxMultipartRanges,
                                            useDiskCache = useDiskCache,
                                            throttle = throttle
                                        )
                                    }
                                } catch (t: Throwable) {
                                    Log.e("CompressedDbDemo", "Multipart IN test failed", t)
                                    error = t.stackTraceToString()
                                } finally {
                                    isRunning = false
                                }
                            }
                        }
                    },
                    enabled = !isRunning,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (isRunning) "Running query..." else "Run Multipart IN ($itemCount items)")
                }
            }
        }

        if (isRunning) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator()
                Text("Resolving ranges & querying $itemCount scattered tracks...")
            }
        } else if (error != null) {
            SelectionContainer {
                Text(
                    text = error ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        } else {
            result?.let { res ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = "Stack: ${res.modeLabel}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${res.elapsedMs} ms • ${res.items.size} tracks • ${res.decompressCount} decompressions",
                            fontWeight = FontWeight.Bold
                        )
                        if (useHttps) {
                            Text(
                                text = "HTTP requests: ${res.httpRequests} • Disk hits: ${res.diskCacheHits} • ${res.rangesCount} ranges (${formatBytes(res.bytesEstimated)})",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(
                        items = res.items,
                        key = { "${it.trackId}:${it.innerPageNo}" }
                    ) { item ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = "Track #${item.trackId}: ${item.trackName} (page ${item.innerPageNo})",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "outer_offset=${item.outerOffset} B • len=${item.outerLength} B",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> "${"%.1f".format(bytes / 1024.0)} KB"
        else -> "${"%.2f".format(bytes / (1024.0 * 1024.0))} MB"
    }
}
