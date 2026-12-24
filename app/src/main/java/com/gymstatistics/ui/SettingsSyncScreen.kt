package com.gymstatistics.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gymstatistics.BuildConfig
import com.gymstatistics.GymViewModel
import com.gymstatistics.data.AppReleaseInfo
import com.gymstatistics.data.BackupBundle
import com.gymstatistics.data.GITHUB_RELEASES_PAGE_URL
import com.gymstatistics.data.ImportMode
import com.gymstatistics.data.UpdateCheckResult
import com.gymstatistics.data.WorkoutMode
import com.gymstatistics.data.checkLatestRelease
import com.gymstatistics.data.findAiProviderPreset
import com.gymstatistics.data.formatApkSize
import com.gymstatistics.data.parseBackupJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsPage(
    viewModel: GymViewModel,
    snackbarHostState: SnackbarHostState,
    selectedWorkoutMode: WorkoutMode,
    onWorkoutModeChange: (WorkoutMode) -> Unit,
    onBack: () -> Unit,
    onSync: () -> Unit,
) {
    val foodState = viewModel.foodState
    val keyConfigured = foodState.deepSeekKeyConfigured
    var showKeyDialog by remember { mutableStateOf(false) }
    var exportBusy by remember { mutableStateOf(false) }
    var checkingUpdate by remember { mutableStateOf(false) }
    var updateStatusText by remember { mutableStateOf<String?>(null) }
    var updateError by remember { mutableStateOf<String?>(null) }
    var availableRelease by remember { mutableStateOf<AppReleaseInfo?>(null) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val localImport = rememberBackupImportController(viewModel)
    fun openExternalUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure {
            viewModel.showMessage("未找到可用的浏览器应用")
        }
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        exportBusy = true
        scope.launch {
            try {
                val payload = viewModel.exportBackupJson()
                withContext(Dispatchers.IO) {
                    val out = context.contentResolver.openOutputStream(uri)
                        ?: throw IllegalStateException("无法打开目标文件")
                    out.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                }
                viewModel.showMessage("已导出本机 JSON 备份")
            } catch (e: Exception) {
                viewModel.showMessage("导出 JSON 失败：${e.message ?: "请重试"}")
            } finally {
                exportBusy = false
            }
        }
    }

    val exportCsvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        exportBusy = true
        scope.launch {
            try {
                val csv = viewModel.exportWorkoutsCsv()
                withContext(Dispatchers.IO) {
                    val out = context.contentResolver.openOutputStream(uri)
                        ?: throw IllegalStateException("无法打开目标文件")
                    out.use { it.write(csv.toByteArray(Charsets.UTF_8)) }
                }
                viewModel.showMessage("已导出训练 CSV 表格")
            } catch (e: Exception) {
                viewModel.showMessage("导出 CSV 失败：${e.message ?: "请重试"}")
            } finally {
                exportBusy = false
            }
        }
    }

    BackHandler { onBack() }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("设置", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回") }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            Text("训练模式", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            WorkoutModeSwitch(
                selected = selectedWorkoutMode,
                onSelected = onWorkoutModeChange,
                horizontalPadding = 0.dp,
            )
            Spacer(Modifier.height(10.dp))
            val confirmExitOnPlanComplete = viewModel.confirmExitTrainingOnPlanComplete
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { viewModel.setConfirmExitTrainingOnPlanComplete(!confirmExitOnPlanComplete) },
                shape = RoundedCornerShape(16.dp),
                colors = gymCardColors(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("计划完成后退出前询问", fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            if (confirmExitOnPlanComplete) {
                                "计划模式下完成当天最后一个动作后，先弹窗询问是否退出训练模式"
                            } else {
                                "计划模式下完成当天最后一个动作后，直接退出训练模式"
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = confirmExitOnPlanComplete,
                        onCheckedChange = viewModel::setConfirmExitTrainingOnPlanComplete,
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
            Text("AI 食物分析", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = gymCardColors(),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    val providerLabel = findAiProviderPreset(foodState.aiEndpoint)?.label ?: "自定义"
                    Text("AI 接口与模型", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (keyConfigured) "已配置 · $providerLabel · 模型：${foodState.aiModel}" else "尚未配置 API Key · $providerLabel · 默认模型：${foodState.aiModel}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = { showKeyDialog = true },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (keyConfigured) "修改 AI 配置" else "配置 API Key")
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
            Text("数据与同步", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = gymCardColors(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("本机备份与恢复", fontWeight = FontWeight.SemiBold)
                    Text(
                        "无需电脑，导出或恢复包含训练记录、训练计划、身体数据、疲劳预警设置、营养库收藏与 AI 食物分析历史的完整备份。",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                    )
                    Button(
                        enabled = !exportBusy,
                        onClick = { exportJsonLauncher.launch(backupFileName("json")) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("导出本机 JSON 备份")
                    }
                    OutlinedButton(
                        enabled = !exportBusy,
                        onClick = { exportCsvLauncher.launch(backupFileName("csv")) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("导出训练 CSV 表格")
                    }
                    OutlinedButton(
                        enabled = !exportBusy,
                        onClick = localImport.launchPicker,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("从本机文件恢复备份")
                    }
                    localImport.error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
                }
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = onSync,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("局域网同步") }
            Spacer(Modifier.height(24.dp))
            Text("应用与更新", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = gymCardColors(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("检查更新", fontWeight = FontWeight.SemiBold)
                    Text(
                        "当前版本：v${BuildConfig.VERSION_NAME}（构建号 ${BuildConfig.VERSION_CODE}）",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                    )
                    Text(
                        updateStatusText ?: "仅在你主动点击时从 GitHub 检查最新版本，不在后台自动联网。",
                        color = if (availableRelease != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                    )
                    updateError?.let { errorText ->
                        Text(errorText, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                    }
                    Spacer(Modifier.height(2.dp))
                    OutlinedButton(
                        enabled = !checkingUpdate,
                        onClick = {
                            checkingUpdate = true
                            updateError = null
                            scope.launch {
                                val result = checkLatestRelease(currentVersion = BuildConfig.VERSION_NAME)
                                checkingUpdate = false
                                result
                                    .onSuccess { checkResult ->
                                        when (checkResult) {
                                            is UpdateCheckResult.UpdateAvailable -> {
                                                availableRelease = checkResult.release
                                                updateStatusText = "发现新版本 v${checkResult.release.versionName}，点击下方可查看更新内容与下载"
                                                showUpdateDialog = true
                                            }
                                            is UpdateCheckResult.UpToDate -> {
                                                availableRelease = null
                                                updateStatusText = "当前已是最新版本（v${checkResult.currentVersion}）"
                                                viewModel.showMessage("当前已是最新版本")
                                            }
                                        }
                                    }
                                    .onFailure { error ->
                                        val msg = error.message ?: "检查更新失败，请稍后重试"
                                        updateError = msg
                                        viewModel.showMessage(msg)
                                    }
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (checkingUpdate) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("正在检查更新...")
                        } else {
                            Text("检查更新")
                        }
                    }
                    if (availableRelease != null) {
                        Button(
                            onClick = { showUpdateDialog = true },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("查看新版本 v${availableRelease!!.versionName}")
                        }
                    } else if (updateError != null) {
                        TextButton(
                            onClick = { openExternalUrl(GITHUB_RELEASES_PAGE_URL) },
                            modifier = Modifier.align(Alignment.End),
                        ) {
                            Text("打开 GitHub 发布页")
                        }
                    }
                }
            }
        }
    }

    if (showUpdateDialog && availableRelease != null) {
        val release = availableRelease!!
        val apkSizeText = formatApkSize(release.apkSizeBytes)
        AlertDialog(
            onDismissRequest = { showUpdateDialog = false },
            title = { Text("发现新版本 v${release.versionName}") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "当前版本：v${BuildConfig.VERSION_NAME} -> 最新版本：v${release.versionName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium,
                    )
                    if (release.apkName != null) {
                        val sizePart = apkSizeText?.let { "（$it）" }.orEmpty()
                        Text(
                            "安装包：${release.apkName}$sizePart",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        release.notes.ifBlank { "请前往发布页查看本次更新的详细变更说明。" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showUpdateDialog = false
                        openExternalUrl(release.apkDownloadUrl ?: release.htmlUrl)
                    },
                ) {
                    Text(if (release.apkDownloadUrl != null) "下载 APK" else "前往下载")
                }
            },
            dismissButton = {
                Row {
                    if (release.apkDownloadUrl != null) {
                        TextButton(
                            onClick = {
                                showUpdateDialog = false
                                openExternalUrl(release.htmlUrl)
                            },
                        ) { Text("查看发布页") }
                    }
                    TextButton(onClick = { showUpdateDialog = false }) { Text("稍后") }
                }
            },
        )
    }

    if (showKeyDialog) {
        DeepSeekApiKeyDialog(
            configured = keyConfigured,
            endpoint = foodState.aiEndpoint,
            model = foodState.aiModel,
            onSave = viewModel::saveAiSettings,
            onDelete = viewModel::clearDeepSeekApiKey,
            onDismiss = { showKeyDialog = false },
            onFetchModels = viewModel::fetchAiModels,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SyncPage(viewModel: GymViewModel, onBack: () -> Unit) {
    val syncState = viewModel.syncState
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(syncState.syncUrl) { copied = false }

    val localImport = rememberBackupImportController(viewModel)

    BackHandler { onBack() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text("局域网同步", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回") }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize().padding(16.dp)) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = gymCardColors(),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("局域网同步", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Switch(checked = syncState.syncEnabled, onCheckedChange = { viewModel.setSync(it) })
                    }
                    Text(
                        if (syncState.syncEnabled) "开启中" else "已关闭",
                        fontSize = 12.sp,
                        color = if (syncState.syncEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            val url = syncState.syncUrl
            val token = syncState.syncToken
            if (syncState.syncEnabled && url != null) {
                Text("电脑浏览器访问(同一 WiFi/局域网):", fontSize = 12.sp, color = MaterialTheme.colorScheme.outline)
                Spacer(Modifier.height(6.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = gymCardColors(),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            url,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                        )
                        if (!token.isNullOrBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "本次配对码：$token",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        clipboard.setText(AnnotatedString(url))
                        copied = true
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (copied) "已复制链接" else "复制链接")
                }
            } else {
                Text(
                    "开启后,同一局域网内的电脑可在浏览器查看并导出训练数据",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.outline,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    "需与手机处于同一 WiFi/局域网",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.outline,
                )
            }

            Spacer(Modifier.height(16.dp))
            OutlinedButton(
                onClick = localImport.launchPicker,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("从文件导入数据")
            }
            localImport.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}

private class BackupImportController(
    val launchPicker: () -> Unit,
    val error: String?,
)

@Composable
private fun rememberBackupImportController(viewModel: GymViewModel): BackupImportController {
    val context = LocalContext.current
    var pendingImport by remember { mutableStateOf<BackupBundle?>(null) }
    var showImportDialog by remember { mutableStateOf(false) }
    var importMode by remember { mutableStateOf<ImportMode>(ImportMode.ALL) }
    var importDate by remember { mutableStateOf(LocalDate.now().toString()) }
    var showDupDialog by remember { mutableStateOf(false) }
    var importError by remember { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }
    val importScope = rememberCoroutineScope()

    fun startImport(overwrite: Boolean) {
        val bundle = pendingImport ?: return
        val mode = if (importMode is ImportMode.ALL) ImportMode.ALL else ImportMode.DATE(importDate)
        importing = true
        importError = null
        importScope.launch {
            try {
                viewModel.importBackup(bundle, mode, overwrite)
                showImportDialog = false
                showDupDialog = false
                pendingImport = null
            } catch (e: Exception) {
                importError = e.message ?: "导入失败，请检查文件后重试"
            } finally {
                importing = false
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val json = try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    input.readBytes().toString(Charsets.UTF_8).removePrefix("\uFEFF")
                } ?: ""
            } catch (_: Exception) { "" }
            try {
                val parsed = parseBackupJson(json)
                require(parsed.hasAnyData) { "文件中没有可导入的数据" }
                pendingImport = parsed
                importMode = ImportMode.ALL
                importDate = LocalDate.now().toString()
                importError = null
                showImportDialog = true
            } catch (e: Exception) {
                importError = e.message ?: "无法读取导入文件"
            }
        }
    }

    if (showImportDialog) {
        ImportDialog(
            bundle = pendingImport ?: BackupBundle(),
            error = importError,
            busy = importing,
            mode = importMode,
            onModeChange = { importMode = it },
            date = importDate,
            onDateChange = { importDate = it },
            onDismiss = { if (!importing) { showImportDialog = false; pendingImport = null } },
            onImport = {
                val bundle = pendingImport ?: return@ImportDialog
                val mode = if (importMode is ImportMode.ALL) ImportMode.ALL else ImportMode.DATE(importDate)
                val dup = viewModel.importPreview(bundle, mode)
                if (dup > 0) {
                    showImportDialog = false
                    showDupDialog = true
                } else {
                    startImport(false)
                }
            },
        )
    }

    if (showDupDialog) {
        AlertDialog(
            onDismissRequest = { if (!importing) { showDupDialog = false; pendingImport = null } },
            title = { Text("检测到重复") },
            text = {
                Column {
                    Text("已有日期或记录：训练记录可合并，身体数据与食物分析可覆盖，也可跳过重复。")
                    importError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(enabled = !importing, onClick = { startImport(true) }) { Text("合并/覆盖") }
            },
            dismissButton = {
                TextButton(enabled = !importing, onClick = { startImport(false) }) { Text("跳过重复") }
            },
        )
    }

    return BackupImportController(
        launchPicker = { filePicker.launch(arrayOf("application/json", "*/*")) },
        error = importError,
    )
}

private fun backupFileName(ext: String): String {
    val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
    return "gymstatistics_$stamp.$ext"
}

@Composable
private fun ImportDialog(
    bundle: BackupBundle,
    error: String?,
    busy: Boolean,
    mode: ImportMode,
    onModeChange: (ImportMode) -> Unit,
    date: String,
    onDateChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onImport: () -> Unit,
) {
    val dates = (bundle.sessions.map { it.date } + bundle.bodyData?.records.orEmpty().map { it.date }).distinct()
    val summaryParts = buildList {
        add("${dates.size} 个日期")
        add("${bundle.sessions.size} 条训练记录")
        add("${bundle.bodyData?.records?.size ?: 0} 天身体数据")
        val foodCount = bundle.foodAnalyses?.size ?: 0
        if (foodCount > 0) add("$foodCount 条食物分析")
        val favCount = bundle.nutritionFavorites?.size ?: 0
        if (favCount > 0) add("$favCount 项营养收藏")
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("导入数据") },
        text = {
            Column {
                Text("文件含 ${summaryParts.joinToString(" / ")}", fontSize = 13.sp, color = MaterialTheme.colorScheme.outline)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(enabled = !busy, onClick = { onModeChange(ImportMode.ALL) }, modifier = Modifier.weight(1f)) {
                        Text("全部导入", fontWeight = if (mode is ImportMode.ALL) FontWeight.Bold else FontWeight.Normal)
                    }
                    OutlinedButton(enabled = !busy, onClick = { onModeChange(ImportMode.DATE(date)) }, modifier = Modifier.weight(1f)) {
                        Text("按日期导入", fontWeight = if (mode is ImportMode.DATE) FontWeight.Bold else FontWeight.Normal)
                    }
                }
                if (mode is ImportMode.DATE) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = date,
                        enabled = !busy,
                        onValueChange = onDateChange,
                        label = { Text("导入日期 (YYYY-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                onModeChange(if (mode is ImportMode.ALL) ImportMode.ALL else ImportMode.DATE(date))
                onImport()
            }) { Text("开始导入") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("取消") } },
    )
}
