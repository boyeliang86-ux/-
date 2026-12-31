package com.scarletia.feiyuefanlu.usagelog

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class UsageLogMessageType { INFO, SUCCESS, ERROR }

/**
 * 可放入设置页的使用日志管理区域。
 * useTextExtension 为 true 时建议使用 .txt 文件名，适合偏好文本扩展名的文件管理器。
 */
@Composable
fun UsageLogExportSection(
    modifier: Modifier = Modifier,
    useTextExtension: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var stats by remember { mutableStateOf<UsageLogStats?>(null) }
    var busy by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var awaitingPicker by rememberSaveable { mutableStateOf(false) }
    var showClearDialog by rememberSaveable { mutableStateOf(false) }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    var messageType by rememberSaveable { mutableStateOf(UsageLogMessageType.INFO) }

    // 防止较早发起的刷新覆盖操作完成后的新统计。
    val statsGeneration = remember { intArrayOf(0) }

    fun showMessage(text: String, type: UsageLogMessageType = UsageLogMessageType.INFO) {
        message = text
        messageType = type
    }

    fun refresh(reportError: Boolean = true) {
        val generation = ++statsGeneration[0]
        refreshing = true
        UsageLogger.getStats { result ->
            if (generation == statsGeneration[0]) {
                refreshing = false
                result.fold(
                    onSuccess = { stats = it },
                    onFailure = { error ->
                        if (reportError) {
                            showMessage("读取日志失败：" + errorText(error), UsageLogMessageType.ERROR)
                        }
                    }
                )
            }
        }
    }

    fun runOperation(action: suspend () -> Pair<String, UsageLogMessageType>) {
        busy = true
        ++statsGeneration[0]
        refreshing = false
        scope.launch {
            try {
                val result = action()
                showMessage(result.first, result.second)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showMessage("操作失败：" + errorText(e), UsageLogMessageType.ERROR)
            } finally {
                busy = false
                refresh(reportError = false)
            }
        }
    }

    val createDocument = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(UsageLogExporter.MIME_TYPE)
    ) { uri: Uri? ->
        awaitingPicker = false
        if (uri == null) {
            showMessage("已取消导出")
        } else {
            showMessage("正在保存日志…")
            runOperation {
                UsageLogExporter.saveToUri(context.applicationContext ?: context, uri)
                "导出成功，日志已保存到所选位置" to UsageLogMessageType.SUCCESS
            }
        }
    }

    LaunchedEffect(Unit) { refresh() }

    DisposableEffect(Unit) {
        onDispose {
            ++statsGeneration[0]
        }
    }

    val enabled = !busy && !awaitingPicker

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = "使用日志", style = MaterialTheme.typography.titleMedium)
            TextButton(
                onClick = { refresh() },
                enabled = enabled && !refreshing
            ) {
                Text("刷新")
            }
        }

        val current = stats
        if (current != null) {
            Text(
                text = "共 ${current.logCount} 条日志，占用 ${current.formattedSize}（${current.fileCount} 个文件）",
                style = MaterialTheme.typography.bodyMedium
            )
            if (current.droppedEvents > 0L) {
                Text(
                    text = "有 ${current.droppedEvents} 条日志因队列繁忙而未记录",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            if (current.lastWriteError != null) {
                Text(
                    text = "最近一次日志写入失败，请检查设备存储空间",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        } else {
            Text(
                text = if (refreshing) "正在读取日志…" else "暂无法获取日志统计",
                style = MaterialTheme.typography.bodyMedium
            )
        }

        Text(
            text = "日志仅保存在本机。写入和导出时会隐藏常见凭据及联系方式，分享前仍请检查内容。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Button(
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
            onClick = {
                try {
                    awaitingPicker = true
                    message = null
                    createDocument.launch(UsageLogExporter.defaultFileName(useTextExtension))
                } catch (e: Exception) {
                    awaitingPicker = false
                    showMessage(
                        "无法打开文件保存界面：" + errorText(e) + "。可尝试「系统分享导出」。",
                        UsageLogMessageType.ERROR
                    )
                }
            }
        ) {
            Text("导出使用日志")
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                modifier = Modifier.weight(1f),
                enabled = enabled,
                onClick = {
                    showMessage("正在准备分享…")
                    runOperation {
                        UsageLogExporter.share(context)
                        "已打开系统分享面板" to UsageLogMessageType.INFO
                    }
                }
            ) {
                Text("系统分享导出")
            }
            OutlinedButton(
                modifier = Modifier.weight(1f),
                enabled = enabled,
                onClick = { showClearDialog = true }
            ) {
                Text("清空日志", color = MaterialTheme.colorScheme.error)
            }
        }

        if (busy) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Text(text = message ?: "正在处理…", style = MaterialTheme.typography.bodySmall)
            }
        } else {
            val text = message
            if (text != null) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    color = when (messageType) {
                        UsageLogMessageType.INFO -> MaterialTheme.colorScheme.onSurfaceVariant
                        UsageLogMessageType.SUCCESS -> MaterialTheme.colorScheme.primary
                        UsageLogMessageType.ERROR -> MaterialTheme.colorScheme.error
                    }
                )
            }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("清空使用日志？") },
            text = {
                Text("将删除本机保存的使用日志和临时分享文件，此操作无法撤销。已经导出到其他位置或发送给他人的文件不会被删除。")
            },
            confirmButton = {
                TextButton(
                    enabled = enabled,
                    onClick = {
                        showClearDialog = false
                        showMessage("正在清空日志…")
                        runOperation {
                            UsageLogExporter.awaitCallback<Unit> { callback ->
                                UsageLogger.clearLogs(callback)
                            }
                            "日志已清空" to UsageLogMessageType.SUCCESS
                        }
                    }
                ) {
                    Text("确认清空", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showClearDialog = false
                        showMessage("已取消清空")
                    }
                ) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
fun UsageLogExportCard(
    modifier: Modifier = Modifier,
    useTextExtension: Boolean = false
) {
    Card(modifier = modifier.fillMaxWidth()) {
        UsageLogExportSection(
            modifier = Modifier.padding(16.dp),
            useTextExtension = useTextExtension
        )
    }
}

/** 从顶部菜单打开时使用的弹窗。 */
@Composable
fun UsageLogExportDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("使用日志管理") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                UsageLogExportSection()
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}

private fun errorText(error: Throwable): String {
    val text = try {
        error.message
    } catch (ignored: Exception) {
        null
    }
    return if (text.isNullOrBlank()) {
        error.javaClass.simpleName
    } else {
        UsageLogFormat.escape(UsageLogFormat.limited(UsageLogFormat.redact(text), 200))
    }
}
