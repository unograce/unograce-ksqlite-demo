package com.unograce.ksqlite

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ksqlite.kapi.compress.CipherAlgorithm
import ksqlite.kapi.compress.CryptoRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private enum class DemoScreen {
    HOME,
    CHINOOK_TABLES,
    GENERIC_TABLES,
    META_TABLE,
    MULTIPART_TEST
}

private enum class RemoteChunkOption(val label: String, val bytes: Int) {
    KB_64("64 KB", 64 * 1024),
    KB_128("128 KB", 128 * 1024),
    KB_256("256 KB", 256 * 1024),
    KB_512("512 KB", 512 * 1024),
    MB_1("1 MB", 1024 * 1024)
}

@Composable
fun DemoApp(env: PlatformDbEnvironment) {
    var assets by remember { mutableStateOf<List<AssetDbEntry>>(emptyList()) }
    var selectedAsset by remember { mutableStateOf<AssetDbEntry?>(null) }
    var prepMode by remember { mutableStateOf(DbPrepMode.COMPRESSED_AND_ENCRYPTED) }
    var selectedCodec by remember { mutableStateOf(DbCodecKind.ZSTD) }
    val availableAlgorithms = remember { CryptoRegistry.availableAlgorithms() }
    var selectedCipherAlgorithm by remember {
        mutableStateOf(availableAlgorithms.firstOrNull() ?: CipherAlgorithm.AES_GCM_256)
    }
    var useDictionary by remember { mutableStateOf(true) }
    var isRemoteMode by remember { mutableStateOf(false) }
    var chunkOption by remember { mutableStateOf(RemoteChunkOption.KB_256) }
    var useDiskCache by remember { mutableStateOf(false) }
    var throttleProfile by remember { mutableStateOf(NetworkThrottleProfile.NONE) }
    var screen by remember { mutableStateOf(DemoScreen.HOME) }
    var initialChinookTab by remember { mutableIntStateOf(0) }

    LaunchedEffect(env) {
        val discovered = withContext(Dispatchers.IO) {
            DbAssetScanner.discoverAssets(env)
        }
        assets = discovered
        if (selectedAsset == null && discovered.isNotEmpty()) {
            selectedAsset = discovered.firstOrNull { it.isChinook } ?: discovered.first()
        }
    }

    val selection = remember(
        selectedAsset,
        prepMode,
        selectedCodec,
        selectedCipherAlgorithm,
        useDictionary
    ) {
        DbSelection(
            codec = selectedCodec,
            useDictionary = useDictionary,
            dbName = selectedAsset?.name ?: "Chinook",
            prepMode = prepMode,
            cipherAlgorithm = selectedCipherAlgorithm
        )
    }

    val source: DbSource = if (isRemoteMode) DbSource.RemoteHttps() else DbSource.LocalAsset

    when (screen) {
        DemoScreen.HOME -> HomeScreen(
            env = env,
            assets = assets,
            selectedAsset = selectedAsset,
            onSelectAsset = { selectedAsset = it },
            prepMode = prepMode,
            onSelectPrepMode = { prepMode = it },
            availableAlgorithms = availableAlgorithms,
            selectedCodec = selectedCodec,
            onSelectCodec = { selectedCodec = it },
            selectedCipherAlgorithm = selectedCipherAlgorithm,
            onSelectCipherAlgorithm = { selectedCipherAlgorithm = it },
            useDictionary = useDictionary,
            onToggleDictionary = { useDictionary = it },
            isRemoteMode = isRemoteMode,
            onToggleRemoteMode = { isRemoteMode = it },
            chunkOption = chunkOption,
            onSelectChunkOption = { chunkOption = it },
            useDiskCache = useDiskCache,
            onToggleDiskCache = { useDiskCache = it },
            throttleProfile = throttleProfile,
            onSelectThrottle = { throttleProfile = it },
            selection = selection,
            source = source,
            onOpenChinookTables = { tab ->
                initialChinookTab = tab
                screen = DemoScreen.CHINOOK_TABLES
            },
            onOpenGenericTables = { screen = DemoScreen.GENERIC_TABLES },
            onOpenMetaTable = { screen = DemoScreen.META_TABLE },
            onOpenMultipartTest = { screen = DemoScreen.MULTIPART_TEST }
        )

        DemoScreen.CHINOOK_TABLES -> ChinookTablesScreen(
            env = env,
            selection = selection,
            source = source,
            chunkSize = chunkOption.bytes,
            useDiskCache = useDiskCache,
            throttle = throttleProfile,
            initialTab = initialChinookTab,
            onBack = { screen = DemoScreen.HOME }
        )

        DemoScreen.GENERIC_TABLES -> GenericTablesScreen(
            env = env,
            selection = selection,
            source = source,
            chunkSize = chunkOption.bytes,
            useDiskCache = useDiskCache,
            throttle = throttleProfile,
            onBack = { screen = DemoScreen.HOME }
        )

        DemoScreen.META_TABLE -> MetaTableScreen(
            env = env,
            selection = selection,
            source = source,
            chunkSize = chunkOption.bytes,
            useDiskCache = useDiskCache,
            throttle = throttleProfile,
            onBack = { screen = DemoScreen.HOME }
        )

        DemoScreen.MULTIPART_TEST -> MultipartTestScreen(
            env = env,
            selection = selection,
            source = source,
            chunkSize = chunkOption.bytes,
            useDiskCache = useDiskCache,
            throttle = throttleProfile,
            onBack = { screen = DemoScreen.HOME }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeScreen(
    env: PlatformDbEnvironment,
    assets: List<AssetDbEntry>,
    selectedAsset: AssetDbEntry?,
    onSelectAsset: (AssetDbEntry) -> Unit,
    prepMode: DbPrepMode,
    onSelectPrepMode: (DbPrepMode) -> Unit,
    availableAlgorithms: List<CipherAlgorithm>,
    selectedCodec: DbCodecKind,
    onSelectCodec: (DbCodecKind) -> Unit,
    selectedCipherAlgorithm: CipherAlgorithm,
    onSelectCipherAlgorithm: (CipherAlgorithm) -> Unit,
    useDictionary: Boolean,
    onToggleDictionary: (Boolean) -> Unit,
    isRemoteMode: Boolean,
    onToggleRemoteMode: (Boolean) -> Unit,
    chunkOption: RemoteChunkOption,
    onSelectChunkOption: (RemoteChunkOption) -> Unit,
    useDiskCache: Boolean,
    onToggleDiskCache: (Boolean) -> Unit,
    throttleProfile: NetworkThrottleProfile,
    onSelectThrottle: (NetworkThrottleProfile) -> Unit,
    selection: DbSelection,
    source: DbSource,
    onOpenChinookTables: (Int) -> Unit,
    onOpenGenericTables: () -> Unit,
    onOpenMetaTable: () -> Unit,
    onOpenMultipartTest: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val isChinook = selectedAsset?.isChinook == true
    var sizeComparison by remember { mutableStateOf<DbSizeComparison?>(null) }
    var chinookStats by remember { mutableStateOf<ChinookDbStats?>(null) }
    var genericStats by remember { mutableStateOf<GenericDbStats?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var cacheNotice by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(selection) {
        chinookStats = null
        genericStats = null
        errorText = null
        if (selectedAsset != null) {
            runCatchingCancellable {
                withContext(Dispatchers.IO) {
                    ChinookRepository.loadSizeComparison(env, selection)
                }
            }.onSuccess {
                sizeComparison = it
            }.onFailure { err ->
                sizeComparison = null
                errorText = err.stackTraceToString()
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Ksqlite Demo (${env.platformName})") }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (assets.isNotEmpty() && selectedAsset != null) {
                OptionDropdown(
                    label = "Database Asset",
                    selectedLabel = "${selectedAsset.name} (${selectedAsset.assetFileName})",
                    options = assets,
                    optionLabel = { "${it.name} (${it.assetFileName})" },
                    onSelect = onSelectAsset
                )
            }

            OptionDropdown(
                label = "Prep Mode",
                selectedLabel = prepMode.label,
                options = DbPrepMode.entries,
                optionLabel = { it.label },
                onSelect = onSelectPrepMode
            )

            if (selection.usesCompression) {
                val codecs = DbCodecKind.entries.filter { it != DbCodecKind.DEFAULT }
                OptionDropdown(
                    label = "Compression",
                    selectedLabel = selection.effectiveCodec.label,
                    options = codecs,
                    optionLabel = { it.label },
                    onSelect = onSelectCodec
                )
            }

            if (selection.usesEncryption) {
                if (availableAlgorithms.isEmpty()) {
                    Text(
                        text = "No encryption algorithms reported available on ${env.platformName}.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    OptionDropdown(
                        label = "Encryption (${availableAlgorithms.size} on ${env.platformName})",
                        selectedLabel = selectedCipherAlgorithm.label,
                        options = availableAlgorithms,
                        optionLabel = { it.label },
                        onSelect = onSelectCipherAlgorithm
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (selection.usesCompression && selection.effectiveCodec.supportsDictionary) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Dictionary", style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.width(8.dp))
                        Switch(checked = useDictionary, onCheckedChange = onToggleDictionary)
                    }
                } else {
                    Spacer(Modifier.width(1.dp))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (isRemoteMode) "Remote" else "Local", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.width(8.dp))
                    Switch(checked = isRemoteMode, onCheckedChange = onToggleRemoteMode)
                }
            }

            if (isRemoteMode) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Remote Range Settings", style = MaterialTheme.typography.titleSmall)
                        OptionDropdown(
                            label = "Remote Chunk Size",
                            selectedLabel = chunkOption.label,
                            options = RemoteChunkOption.entries,
                            optionLabel = { it.label },
                            onSelect = onSelectChunkOption
                        )
                        OptionDropdown(
                            label = "Network Throttle",
                            selectedLabel = throttleProfile.label,
                            options = NetworkThrottleProfile.entries,
                            optionLabel = { it.label },
                            onSelect = onSelectThrottle
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Disk Sparse Cache", style = MaterialTheme.typography.bodyMedium)
                                Spacer(Modifier.width(8.dp))
                                Switch(checked = useDiskCache, onCheckedChange = onToggleDiskCache)
                            }
                            OutlinedButton(onClick = {
                                EncryptedCompressedDbContainer.clearRemoteRangeCache(env)
                                cacheNotice = "Cleared remote sparse cache"
                            }) {
                                Text("Clear Cache")
                            }
                        }
                        if (cacheNotice != null) {
                            Text(cacheNotice!!, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            sizeComparison?.let { cmp ->
                val savedPct = if (cmp.uncompressedSizeBytes > 0) {
                    100.0 * (1.0 - cmp.compressedSizeBytes.toDouble() / cmp.uncompressedSizeBytes.toDouble())
                } else 0.0
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "Container File: ${cmp.dbFileName}",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Plain: ${formatBytes(cmp.uncompressedSizeBytes)}  ->  Selected: ${formatBytes(cmp.compressedSizeBytes)} (${String.format(Locale.US, "%.1f", savedPct)}% saved)",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            Button(
                onClick = {
                    isLoading = true
                    errorText = null
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runCatchingCancellable {
                                if (isChinook) {
                                    ChinookRepository.loadStats(
                                        env = env,
                                        selection = selection,
                                        source = source,
                                        chunkSize = chunkOption.bytes,
                                        useDiskCache = useDiskCache,
                                        throttle = throttleProfile
                                    ) to null
                                } else {
                                    null to GenericDbRepository.loadStats(
                                        env = env,
                                        selection = selection,
                                        source = source,
                                        chunkSize = chunkOption.bytes,
                                        useDiskCache = useDiskCache,
                                        throttle = throttleProfile
                                    )
                                }
                            }
                        }
                        isLoading = false
                        result.onSuccess { (cStats, gStats) ->
                            chinookStats = cStats
                            genericStats = gStats
                        }.onFailure { err ->
                            errorText = err.stackTraceToString()
                        }
                    }
                },
                enabled = !isLoading && selectedAsset != null,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.height(20.dp).width(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Text("Load Stats (${if (isRemoteMode) "Remote" else "Local"})")
            }

            if (errorText != null) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Error",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            OutlinedButton(onClick = { env.copyToClipboard("ksqlite-error", errorText!!) }) {
                                Text("Copy")
                            }
                        }
                        Text(
                            text = errorText!!.take(600),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            chinookStats?.let { stats ->
                StatsSummaryCard(
                    title = "${stats.displayName} (${stats.dbFileName})",
                    lines = listOf(
                        "Plain: ${formatBytes(stats.uncompressedSizeBytes)} | Packed: ${formatBytes(stats.compressedSizeBytes)}",
                        "PageSize: ${stats.pageSize} | OuterPages: ${stats.outerPageCount} | Dict: ${formatBytes(stats.dictSizeBytes)}",
                        "Cipher: ${stats.cipherName} | Transport: ${stats.transportLabel}",
                        "Total Rows: ${stats.totalRows} | Time: ${stats.queryTimeMs} ms | Decompressions: ${stats.decompressCount}",
                        "HTTP Requests: ${stats.httpRangeRequests} | Ranges: ${stats.httpRangesCount} | Disk Hits: ${stats.diskCacheHits}",
                        "Tables: " + stats.tableCounts.entries.joinToString(", ") { "${it.key}=${it.value}" }
                    ),
                    onCopy = { text -> env.copyToClipboard("ksqlite-stats", text) }
                )
            }

            genericStats?.let { stats ->
                StatsSummaryCard(
                    title = "${stats.displayName} (${stats.dbFileName})",
                    lines = listOf(
                        "Plain: ${formatBytes(stats.uncompressedSizeBytes)} | Packed: ${formatBytes(stats.compressedSizeBytes)}",
                        "PageSize: ${stats.pageSize} | OuterPages: ${stats.outerPageCount} | Dict: ${formatBytes(stats.dictSizeBytes)}",
                        "Cipher: ${stats.cipherName} | Transport: ${stats.transportLabel}",
                        "Total Rows: ${stats.totalRows} | Time: ${stats.queryTimeMs} ms | Decompressions: ${stats.decompressCount}",
                        "HTTP Requests: ${stats.httpRangeRequests} | Ranges: ${stats.httpRangesCount} | Disk Hits: ${stats.diskCacheHits}",
                        "Tables (${stats.tables.size}): " + stats.tableCounts.entries.joinToString(", ") { "${it.key}=${it.value}" }
                    ),
                    onCopy = { text -> env.copyToClipboard("ksqlite-stats", text) }
                )
            }

            if (isChinook) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(onClick = { onOpenChinookTables(0) }, modifier = Modifier.weight(1f)) {
                        Text("Explore Tables")
                    }
                    OutlinedButton(onClick = { onOpenChinookTables(1) }, modifier = Modifier.weight(1f)) {
                        Text("Join Queries")
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(onClick = onOpenMetaTable, modifier = Modifier.weight(1f)) {
                        Text("Meta Table")
                    }
                    OutlinedButton(onClick = onOpenMultipartTest, modifier = Modifier.weight(1f)) {
                        Text("Test Multipart IN")
                    }
                }
            } else if (selectedAsset != null) {
                OutlinedButton(onClick = onOpenGenericTables, modifier = Modifier.fillMaxWidth()) {
                    Text("Explore ${selectedAsset.name} Tables")
                }
            }
        }
    }
}

@Composable
private fun StatsSummaryCard(
    title: String,
    lines: List<String>,
    onCopy: (String) -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { onCopy((listOf(title) + lines).joinToString("\n")) }) {
                    Text("Copy")
                }
            }
            lines.forEach { line ->
                Text(line, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChinookTablesScreen(
    env: PlatformDbEnvironment,
    selection: DbSelection,
    source: DbSource,
    chunkSize: Int,
    useDiskCache: Boolean,
    throttle: NetworkThrottleProfile,
    initialTab: Int,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var modeTab by remember { mutableIntStateOf(initialTab) }
    var selectedTable by remember { mutableStateOf("Track") }
    var selectedJoin by remember { mutableStateOf(ChinookJoinQuery.SALES_BY_COUNTRY_GENRE) }
    var limit by remember { mutableIntStateOf(60) }
    var offset by remember { mutableIntStateOf(0) }
    var page by remember { mutableStateOf<ChinookTablePage?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    fun load() {
        isLoading = true
        errorText = null
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatchingCancellable {
                    if (modeTab == 0) {
                        ChinookRepository.loadTableRows(
                            env = env,
                            selection = selection,
                            source = source,
                            tableName = selectedTable,
                            limit = limit,
                            offset = offset,
                            chunkSize = chunkSize,
                            useDiskCache = useDiskCache,
                            throttle = throttle
                        )
                    } else {
                        ChinookRepository.loadJoinQueryRows(
                            env = env,
                            selection = selection,
                            source = source,
                            joinQuery = selectedJoin,
                            limit = limit,
                            offset = offset,
                            chunkSize = chunkSize,
                            useDiskCache = useDiskCache,
                            throttle = throttle
                        )
                    }
                }
            }
            isLoading = false
            res.onSuccess { page = it }.onFailure { errorText = it.message ?: it.toString() }
        }
    }

    LaunchedEffect(modeTab, selectedTable, selectedJoin, limit, offset) {
        load()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Chinook Explorer") },
                navigationIcon = {
                    OutlinedButton(onClick = onBack, modifier = Modifier.padding(start = 8.dp)) {
                        Text("Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                listOf("Tables", "Join Queries").forEachIndexed { idx, label ->
                    SegmentedButton(
                        selected = modeTab == idx,
                        onClick = {
                            modeTab = idx
                            offset = 0
                        },
                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = 2),
                        label = { Text(label) }
                    )
                }
            }

            if (modeTab == 0) {
                OptionDropdown(
                    label = "Table",
                    selectedLabel = selectedTable,
                    options = ChinookRepository.CHINOOK_TABLES,
                    optionLabel = { it },
                    onSelect = {
                        selectedTable = it
                        offset = 0
                    }
                )
            } else {
                OptionDropdown(
                    label = "Join Query",
                    selectedLabel = selectedJoin.label,
                    options = ChinookJoinQuery.entries,
                    optionLabel = { it.label },
                    onSelect = {
                        selectedJoin = it
                        offset = 0
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OptionDropdown(
                    label = "Rows",
                    selectedLabel = limit.toString(),
                    options = listOf(60, 250, 500, 750, 1000, 1250),
                    optionLabel = { "$it rows" },
                    onSelect = {
                        limit = it
                        offset = 0
                    },
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = { if (offset >= limit) offset -= limit },
                    enabled = offset > 0 && !isLoading
                ) { Text("Prev") }
                OutlinedButton(
                    onClick = { offset += limit },
                    enabled = !isLoading && (page?.let { offset + limit < it.totalRowsInTable } ?: false)
                ) { Text("Next") }
            }

            if (isLoading) {
                CircularProgressIndicator()
            }
            if (errorText != null) {
                Text(errorText!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            page?.let { p ->
                val summary = "${p.tableName}: ${p.rows.size}/${p.totalRowsInTable} rows • ${p.queryTimeMs} ms • ${p.decompressCount} decomp • ${p.httpRangeRequests} HTTP req (${p.httpRangesCount} ranges) • ${p.diskCacheHits} disk hits"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(summary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = { env.copyToClipboard("query-metrics", summary) }) {
                        Text("Copy")
                    }
                }
                TableGrid(columns = p.columns, rows = p.rows, modifier = Modifier.weight(1f))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GenericTablesScreen(
    env: PlatformDbEnvironment,
    selection: DbSelection,
    source: DbSource,
    chunkSize: Int,
    useDiskCache: Boolean,
    throttle: NetworkThrottleProfile,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var tables by remember { mutableStateOf<List<String>>(emptyList()) }
    var selectedTable by remember { mutableStateOf<String?>(null) }
    var limit by remember { mutableIntStateOf(60) }
    var offset by remember { mutableIntStateOf(0) }
    var page by remember { mutableStateOf<ChinookTablePage?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(selection) {
        isLoading = true
        val res = withContext(Dispatchers.IO) {
            runCatchingCancellable {
                GenericDbRepository.loadStats(
                    env = env,
                    selection = selection,
                    source = source,
                    chunkSize = chunkSize,
                    useDiskCache = useDiskCache,
                    throttle = throttle
                )
            }
        }
        isLoading = false
        res.onSuccess { stats ->
            tables = stats.tables
            if (selectedTable == null && stats.tables.isNotEmpty()) {
                selectedTable = stats.tables.first()
            }
        }.onFailure { errorText = it.message ?: it.toString() }
    }

    LaunchedEffect(selectedTable, limit, offset) {
        val table = selectedTable ?: return@LaunchedEffect
        isLoading = true
        errorText = null
        val res = withContext(Dispatchers.IO) {
            runCatchingCancellable {
                GenericDbRepository.loadTableRows(
                    env = env,
                    selection = selection,
                    source = source,
                    tableName = table,
                    limit = limit,
                    offset = offset,
                    chunkSize = chunkSize,
                    useDiskCache = useDiskCache,
                    throttle = throttle
                )
            }
        }
        isLoading = false
        res.onSuccess { page = it }.onFailure { errorText = it.message ?: it.toString() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("${selection.dbName} Browser") },
                navigationIcon = {
                    OutlinedButton(onClick = onBack, modifier = Modifier.padding(start = 8.dp)) {
                        Text("Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (tables.isNotEmpty() && selectedTable != null) {
                OptionDropdown(
                    label = "Table",
                    selectedLabel = selectedTable!!,
                    options = tables,
                    optionLabel = { it },
                    onSelect = {
                        selectedTable = it
                        offset = 0
                    }
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OptionDropdown(
                    label = "Rows",
                    selectedLabel = limit.toString(),
                    options = listOf(60, 250, 500, 1000),
                    optionLabel = { "$it rows" },
                    onSelect = {
                        limit = it
                        offset = 0
                    },
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = { if (offset >= limit) offset -= limit },
                    enabled = offset > 0 && !isLoading
                ) { Text("Prev") }
                OutlinedButton(
                    onClick = { offset += limit },
                    enabled = !isLoading && (page?.let { offset + limit < it.totalRowsInTable } ?: false)
                ) { Text("Next") }
            }

            if (isLoading) CircularProgressIndicator()
            if (errorText != null) {
                Text(errorText!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            page?.let { p ->
                val summary = "${p.tableName}: ${p.rows.size}/${p.totalRowsInTable} rows • ${p.queryTimeMs} ms • ${p.decompressCount} decomp"
                Text(summary, style = MaterialTheme.typography.bodySmall)
                TableGrid(columns = p.columns, rows = p.rows, modifier = Modifier.weight(1f))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MetaTableScreen(
    env: PlatformDbEnvironment,
    selection: DbSelection,
    source: DbSource,
    chunkSize: Int,
    useDiskCache: Boolean,
    throttle: NetworkThrottleProfile,
    onBack: () -> Unit
) {
    var metaPage by remember { mutableStateOf<MetaTrackPage?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(selection, source) {
        val res = withContext(Dispatchers.IO) {
            runCatchingCancellable {
                ChinookRepository.loadMetaTrack(
                    env = env,
                    selection = selection
                )
            }
        }
        res.onSuccess { metaPage = it }.onFailure { errorText = it.message ?: it.toString() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("meta_Track") },
                navigationIcon = {
                    OutlinedButton(onClick = onBack, modifier = Modifier.padding(start = 8.dp)) {
                        Text("Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (errorText != null) {
                Text(errorText!!, color = MaterialTheme.colorScheme.error)
            } else if (metaPage == null) {
                CircularProgressIndicator()
            } else {
                val p = metaPage!!
                Text(
                    "tableExists=${p.tableExists}, rows=${p.totalRows}, queryTime=${p.queryTimeMs} ms",
                    style = MaterialTheme.typography.bodyMedium
                )
                LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(p.rows) { row ->
                        Text(
                            text = "TrackId >= ${row.firstTrackId} | innerPage=${row.innerPageNo} | offset=${row.outerOffset} | len=${row.outerLength}",
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MultipartTestScreen(
    env: PlatformDbEnvironment,
    selection: DbSelection,
    source: DbSource,
    chunkSize: Int,
    useDiskCache: Boolean,
    throttle: NetworkThrottleProfile,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var itemCount by remember { mutableIntStateOf(6) }
    var spreadMode by remember { mutableStateOf(MultipartSpreadMode.EVENLY_SPACED) }
    var maxRanges by remember { mutableIntStateOf(16) }
    var result by remember { mutableStateOf<MultipartTestResult?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Multipart IN Test") },
                navigationIcon = {
                    OutlinedButton(onClick = onBack, modifier = Modifier.padding(start = 8.dp)) {
                        Text("Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OptionDropdown(
                label = "Item Count",
                selectedLabel = "$itemCount tracks",
                options = listOf(4, 6, 12, 24, 50),
                optionLabel = { "$it tracks" },
                onSelect = { itemCount = it }
            )
            OptionDropdown(
                label = "Spread Mode",
                selectedLabel = spreadMode.label,
                options = MultipartSpreadMode.entries,
                optionLabel = { it.label },
                onSelect = { spreadMode = it }
            )
            OptionDropdown(
                label = "Max Multipart Ranges",
                selectedLabel = maxRanges.toString(),
                options = listOf(4, 16, 64, 256, 500),
                optionLabel = { "$it ranges" },
                onSelect = { maxRanges = it }
            )
            Button(
                onClick = {
                    isLoading = true
                    errorText = null
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            runCatchingCancellable {
                                ChinookRepository.runMultipartInTest(
                                    env = env,
                                    selection = selection,
                                    source = source,
                                    itemCount = itemCount,
                                    spreadMode = spreadMode,
                                    chunkSize = chunkSize,
                                    maxMultipartRanges = maxRanges,
                                    useDiskCache = useDiskCache,
                                    throttle = throttle
                                )
                            }
                        }
                        isLoading = false
                        res.onSuccess { result = it }.onFailure { errorText = it.message ?: it.toString() }
                    }
                },
                enabled = !isLoading,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Run Multipart IN Query")
            }

            if (isLoading) CircularProgressIndicator()
            if (errorText != null) Text(errorText!!, color = MaterialTheme.colorScheme.error)

            result?.let { r ->
                Text(
                    "${r.modeLabel}: ${r.elapsedMs} ms | HTTP req=${r.httpRequests} | ranges=${r.rangesCount} | diskHits=${r.diskCacheHits} | decomp=${r.decompressCount} | estBytes=${r.bytesEstimated}",
                    style = MaterialTheme.typography.bodySmall
                )
                LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(r.items) { item ->
                        Text(
                            "#${item.trackId} ${item.trackName} (page=${item.innerPageNo}, off=${item.outerOffset}, len=${item.outerLength})",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TableGrid(
    columns: List<String>,
    rows: List<TableRowItem>,
    modifier: Modifier = Modifier
) {
    val hScroll = rememberScrollState()
    val colCount = maxOf(columns.size, rows.firstOrNull()?.values?.size ?: 0).coerceAtLeast(1)
    val colWidth = 140.dp

    Surface(
        modifier = modifier.fillMaxWidth(),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.horizontalScroll(hScroll)) {
            if (columns.isNotEmpty()) {
                Row(modifier = Modifier.padding(vertical = 6.dp, horizontal = 8.dp)) {
                    columns.forEach { col ->
                        Text(
                            text = col,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.width(colWidth).padding(end = 8.dp)
                        )
                    }
                }
                HorizontalDivider()
            }
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(rows, key = { it.key }) { row ->
                    val vals = if (row.values.isNotEmpty()) row.values else listOf(row.header, row.body)
                    Row(modifier = Modifier.padding(vertical = 6.dp, horizontal = 8.dp)) {
                        for (i in 0 until colCount) {
                            Text(
                                text = vals.getOrElse(i) { "" },
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.width(colWidth).padding(end = 8.dp)
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> OptionDropdown(
    label: String,
    selectedLabel: String,
    options: List<T>,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = modifier.fillMaxWidth()
    ) {
        OutlinedTextField(
            value = selectedLabel,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth()
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option)) },
                    onClick = {
                        onSelect(option)
                        expanded = false
                    }
                )
            }
        }
    }
}

private inline fun <T> runCatchingCancellable(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (c: kotlinx.coroutines.CancellationException) {
        throw c
    } catch (t: Throwable) {
        Result.failure(t)
    }

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.2f MB", mb)
}
