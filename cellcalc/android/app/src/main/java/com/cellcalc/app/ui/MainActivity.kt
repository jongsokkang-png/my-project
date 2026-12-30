package com.cellcalc.app.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cellcalc.app.core.PercentMode
import com.cellcalc.app.data.Settings

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CellCalcTheme {
                App()
            }
        }
    }
}

enum class Tab(val label: String, val glyph: String, val title: String) {
    CALC("계산기", "🧮", "셀계산기"),
    HISTORY("기록", "🕘", "계산 기록"),
    LENGTH("거리", "📏", "거리 변환"),
    AREA("넓이", "📐", "넓이 변환"),
    EXCHANGE("환율", "💱", "환율 계산"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App() {
    val calcVm: CalcViewModel = viewModel()
    val unitsVm: UnitsViewModel = viewModel()
    val exchangeVm: ExchangeViewModel = viewModel()

    var tab by rememberSaveable { mutableStateOf(Tab.CALC) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showHelp by rememberSaveable { mutableStateOf(false) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }

    CompositionLocalProvider(LocalHaptics provides calcVm.settings.haptics) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(tab.title, fontWeight = FontWeight.Bold) },
                    actions = {
                        when (tab) {
                            Tab.CALC -> {
                                IconButton(onClick = { showHelp = true }) { Icon(Icons.Default.Info, "사용법") }
                                IconButton(onClick = { showSettings = true }) { Icon(Icons.Default.Settings, "설정") }
                            }
                            Tab.HISTORY -> if (calcVm.history.isNotEmpty()) {
                                IconButton(onClick = { confirmClear = true }) { Icon(Icons.Default.Delete, "전체 삭제") }
                            }
                            Tab.EXCHANGE -> IconButton(onClick = { exchangeVm.refresh() }) { Icon(Icons.Default.Refresh, "새로고침") }
                            else -> {}
                        }
                    },
                )
            },
            bottomBar = {
                NavigationBar {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(
                            selected = tab == t,
                            onClick = { tab = t },
                            icon = { Text(t.glyph, fontSize = 20.sp) },
                            label = { Text(t.label) },
                        )
                    }
                }
            },
        ) { padding ->
            Box(Modifier.padding(padding).fillMaxSize()) {
                when (tab) {
                    Tab.CALC -> CalculatorScreen(calcVm)
                    Tab.HISTORY -> HistoryScreen(calcVm, onGoToCalculator = { tab = Tab.CALC })
                    Tab.LENGTH -> LengthScreen(unitsVm)
                    Tab.AREA -> AreaScreen(unitsVm)
                    Tab.EXCHANGE -> ExchangeScreen(exchangeVm)
                }
            }
        }
    }

    if (showSettings) SettingsDialog(calcVm.settings, onChange = calcVm::updateSettings, onDismiss = { showSettings = false })
    if (showHelp) HelpDialog(onDismiss = { showHelp = false })
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("기록 전체 삭제") },
            text = { Text("계산 기록 ${calcVm.history.size}개를 모두 삭제할까요?") },
            confirmButton = { TextButton(onClick = { calcVm.clearHistory(); confirmClear = false }) { Text("삭제") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("취소") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun SettingsDialog(settings: Settings, onChange: (Settings) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("설정") },
        confirmButton = { TextButton(onClick = onDismiss) { Text("닫기") } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("소수점 자릿수", fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val options = listOf<Int?>(null, 0, 1, 2, 3, 4, 6, 8)
                    options.forEach { d ->
                        FilterChip(
                            selected = settings.decimals == d,
                            onClick = { onChange(settings.copy(decimals = d)) },
                            label = { Text(d?.toString() ?: "자동") },
                        )
                    }
                }
                Text("퍼센트(%) 계산 방식", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
                PercentOption(
                    "엑셀식", "10% = 0.1  →  100+10% = 100.1",
                    settings.percentMode == PercentMode.EXCEL,
                ) { onChange(settings.copy(percentMode = PercentMode.EXCEL)) }
                PercentOption(
                    "일반 계산기식", "100+10% = 110, 100−10% = 90",
                    settings.percentMode == PercentMode.CALCULATOR,
                ) { onChange(settings.copy(percentMode = PercentMode.CALCULATOR)) }
                SwitchRow("천 단위 구분 기호 (1,000)", settings.grouping) { onChange(settings.copy(grouping = it)) }
                SwitchRow("버튼 진동", settings.haptics) { onChange(settings.copy(haptics = it)) }
            }
        },
    )
}

@Composable
private fun PercentOption(title: String, example: String, selected: Boolean, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onClick)
        Column {
            Text(title)
            Text(example, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun HelpDialog(onDismiss: () -> Unit) {
    val items = listOf(
        "한 줄 수식" to "{[(1+2)×3]+4}÷2 처럼 ( ) [ ] { } 를 섞어 쓸 수 있습니다. 괄호 색으로 짝을 확인하세요.",
        "괄호 자동 닫기" to "괄호를 덜 닫아도 = 을 누르면 엑셀처럼 자동으로 닫힙니다. ) ] } 길게 누르기 = 모두 닫기.",
        "엑셀 함수" to "SUM(1,2,3)  AVERAGE  MIN  MAX  PRODUCT  ROUND(x,자릿수)  ROUNDUP  ROUNDDOWN  INT  ABS  MOD  SQRT\n(함수 버튼 길게 누르기 = 설명)",
        "선택 영역 감싸기" to "수식 일부를 길게 눌러 선택한 뒤 SUM 이나 ( 를 누르면 선택한 부분이 감싸집니다.",
        "이전 결과 / 기록 참조" to "ANS = 직전 결과, #12 = 기록 12번 결과. 예) #3+#5, ANS×1.1\n빈 칸에서 연산자를 누르면 ANS 에 이어서 계산합니다.",
        "곱셈 생략" to "2(3+4) = 14, (1+2)(3+4) = 21",
        "빠른 계산" to "부가세 포함/공급가/부가세액, ±10%, 반올림, 천원 절사를 한 번에 적용합니다.",
        "정확한 소수 계산" to "0.1+0.2 = 0.3 처럼 34자리 정밀도로 계산합니다.",
        "기록" to "검색, 메모, 결과 복사, 수식 다시 불러오기를 지원합니다. ⌫ 길게 = 전체 지우기, ◀ ▶ = 커서 이동.",
        "단위·환율" to "거리·넓이·환율 입력칸에도 3+4.5 같은 수식을 쓸 수 있습니다. 결과 줄을 누르면 그 단위로 전환, 길게 누르면 복사.",
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("사용법") },
        confirmButton = { TextButton(onClick = onDismiss) { Text("확인") } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                items.forEach { (t, d) ->
                    Text(t, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
                    Text(d, style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
    )
}
