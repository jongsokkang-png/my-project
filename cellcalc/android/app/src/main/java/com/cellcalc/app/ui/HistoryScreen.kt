package com.cellcalc.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.cellcalc.app.data.HistoryEntry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryScreen(vm: CalcViewModel, onGoToCalculator: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var memoTarget by remember { mutableStateOf<HistoryEntry?>(null) }
    val dayFormat = remember { SimpleDateFormat("yyyy년 M월 d일 (E)", Locale.KOREAN) }
    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.KOREAN) }

    val list = vm.history.filter {
        query.isBlank() || it.expression.contains(query, ignoreCase = true) ||
            it.memo.contains(query, ignoreCase = true) || it.result.contains(query.replace(",", "")) ||
            "#${it.id}" == query.trim()
    }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("수식 · 결과 · 메모 · #번호 검색") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        )
        Text(
            "탭: 수식 불러오기 · ⋮: 결과/참조(#번호) 입력, 메모, 복사, 삭제",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        if (list.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    if (vm.history.isEmpty()) "계산 기록이 없습니다" else "검색 결과가 없습니다",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@Column
        }
        LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            var lastDay = ""
            list.forEach { entry ->
                val day = dayFormat.format(Date(entry.timestamp))
                if (day != lastDay) {
                    lastDay = day
                    item(key = "day-$day") {
                        Text(day, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 4.dp))
                    }
                }
                item(key = entry.id) {
                    HistoryItem(
                        entry = entry,
                        time = timeFormat.format(Date(entry.timestamp)),
                        vm = vm,
                        onLoad = { vm.loadExpression(entry); onGoToCalculator() },
                        onInsertValue = { vm.insertValue(entry); onGoToCalculator() },
                        onInsertRef = { vm.insertReference(entry); onGoToCalculator() },
                        onMemo = { memoTarget = entry },
                    )
                }
            }
        }
    }

    memoTarget?.let { target ->
        var text by remember(target.id) { mutableStateOf(target.memo) }
        AlertDialog(
            onDismissRequest = { memoTarget = null },
            title = { Text("메모 (#${target.id})") },
            text = {
                OutlinedTextField(value = text, onValueChange = { text = it }, placeholder = { Text("예: 3월 관리비") }, singleLine = true)
            },
            confirmButton = { TextButton(onClick = { vm.updateMemo(target, text); memoTarget = null }) { Text("저장") } },
            dismissButton = { TextButton(onClick = { memoTarget = null }) { Text("취소") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HistoryItem(
    entry: HistoryEntry,
    time: String,
    vm: CalcViewModel,
    onLoad: () -> Unit,
    onInsertValue: () -> Unit,
    onInsertRef: () -> Unit,
    onMemo: () -> Unit,
) {
    val context = LocalContext.current
    val colors = expressionColors()
    var menu by remember { mutableStateOf(false) }
    val result = vm.formatStored(entry.result)

    Card(
        onClick = onLoad,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(start = 14.dp, top = 6.dp, end = 4.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("#${entry.id}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.tertiary)
                Spacer(Modifier.width(8.dp))
                Text(time, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (entry.memo.isNotEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    Text("📝 ${entry.memo}", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                } else {
                    Spacer(Modifier.weight(1f))
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, contentDescription = "더보기") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("수식 불러오기") }, onClick = { menu = false; onLoad() })
                        DropdownMenuItem(text = { Text("결과값 입력 ($result)") }, onClick = { menu = false; onInsertValue() })
                        DropdownMenuItem(text = { Text("참조 입력 (#${entry.id})") }, onClick = { menu = false; onInsertRef() })
                        HorizontalDivider()
                        DropdownMenuItem(text = { Text("결과 복사") }, onClick = {
                            menu = false; copyToClipboard(context, result.replace(",", ""))
                        })
                        DropdownMenuItem(text = { Text("수식 복사") }, onClick = {
                            menu = false; copyToClipboard(context, "${entry.expression} = $result", "수식과 결과를 복사했습니다")
                        })
                        DropdownMenuItem(text = { Text(if (entry.memo.isEmpty()) "메모 추가" else "메모 수정") }, onClick = { menu = false; onMemo() })
                        DropdownMenuItem(text = { Text("삭제", color = MaterialTheme.colorScheme.error) }, onClick = {
                            menu = false; vm.deleteEntry(entry)
                        })
                    }
                }
            }
            Text(
                displayExpression(entry.expression, vm.settings.grouping, colors),
                style = MaterialTheme.typography.bodyLarge, modifier = Modifier.fillMaxWidth().padding(end = 10.dp),
                textAlign = TextAlign.End,
            )
            Text(
                "= $result", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxWidth().padding(end = 10.dp), textAlign = TextAlign.End,
            )
        }
    }
}
