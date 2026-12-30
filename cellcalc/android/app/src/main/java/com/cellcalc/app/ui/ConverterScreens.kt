package com.cellcalc.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.cellcalc.app.core.AreaUnits
import com.cellcalc.app.core.ExpressionText
import com.cellcalc.app.core.LengthUnits
import com.cellcalc.app.core.NumberFormatter
import com.cellcalc.app.core.UnitConverter
import com.cellcalc.app.core.UnitDef
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/** 변환 결과 표시: 1 이상은 소수 4자리, 1 미만은 유효숫자 6자리 */
fun formatSmart(v: BigDecimal): String {
    if (v.signum() == 0) return "0"
    val rounded = if (v.abs() >= BigDecimal.ONE) v.setScale(4, RoundingMode.HALF_UP) else v.round(MathContext(6, RoundingMode.HALF_UP))
    return NumberFormatter.format(rounded)
}

fun groupedInput(text: String) = if (text.isEmpty()) "0" else ExpressionText.groupDigits(text).text

@Composable
fun LengthScreen(vm: UnitsViewModel) {
    UnitConverterLayout(
        input = vm.lengthInput,
        units = LengthUnits.all,
        selected = vm.lengthUnit,
        onSelect = { vm.lengthUnit = it },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AreaScreen(vm: UnitsViewModel) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !vm.rectMode, onClick = { vm.rectMode = false }, label = { Text("면적 직접 입력") })
            FilterChip(selected = vm.rectMode, onClick = { vm.rectMode = true }, label = { Text("가로 × 세로 계산") })
        }
        if (vm.rectMode) {
            RectAreaLayout(vm)
        } else {
            UnitConverterLayout(
                input = vm.areaInput,
                units = AreaUnits.all,
                selected = vm.areaUnit,
                onSelect = { vm.areaUnit = it },
            )
        }
    }
}

@Composable
private fun UnitConverterLayout(
    input: SimpleExprInput,
    units: List<UnitDef>,
    selected: UnitDef,
    onSelect: (UnitDef) -> Unit,
) {
    val value = input.value
    Column(Modifier.fillMaxSize()) {
        InputCard(
            text = groupedInput(input.text),
            sub = if (input.isExpression && value != null) "= ${formatSmart(value)} ${selected.symbol}" else selected.name,
            active = true,
            trailing = { UnitPicker(selected, units, onSelect) },
            modifier = Modifier.padding(12.dp),
        )
        ResultList(
            units = units,
            selected = selected,
            valueOf = { u -> value?.let { UnitConverter.convert(it, selected, u) } },
            onPick = { u, converted ->
                input.set(converted)
                onSelect(u)
            },
            modifier = Modifier.weight(1f),
        )
        MiniKeypad(onKey = input::key)
    }
}

@Composable
private fun RectAreaLayout(vm: UnitsViewModel) {
    val w = vm.widthInput.value
    val h = vm.heightInput.value
    val unit = vm.rectUnit
    val areaM2 = if (w != null && h != null) UnitConverter.rectangleArea(w, h, unit) else null
    val m2 = AreaUnits.byId("m2")

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            InputCard(
                text = groupedInput(vm.widthInput.text), sub = "가로", active = vm.activeRectField == 0,
                modifier = Modifier.weight(1f).clickable { vm.activeRectField = 0 },
            )
            Text("×", style = MaterialTheme.typography.headlineMedium)
            InputCard(
                text = groupedInput(vm.heightInput.text), sub = "세로", active = vm.activeRectField == 1,
                modifier = Modifier.weight(1f).clickable { vm.activeRectField = 1 },
            )
            UnitPicker(unit, LengthUnits.all, { vm.rectUnit = it })
        }
        Text(
            "칸을 눌러 가로/세로를 선택하세요. 결과를 누르면 면적 직접 입력으로 이어집니다.",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        ResultList(
            units = AreaUnits.all,
            selected = null,
            valueOf = { u -> areaM2?.let { UnitConverter.convert(it, m2, u) } },
            onPick = { u, converted ->
                vm.areaInput.set(converted)
                vm.areaUnit = u
                vm.rectMode = false
            },
            modifier = Modifier.weight(1f),
        )
        MiniKeypad(onKey = { k -> (if (vm.activeRectField == 0) vm.widthInput else vm.heightInput).key(k) })
    }
}

@Composable
fun InputCard(
    text: String,
    sub: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(cs.surfaceVariant.copy(alpha = 0.5f))
            .border(if (active) 2.dp else 0.dp, if (active) cs.primary else cs.surfaceVariant, RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
            Text(
                text, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.End, maxLines = 2,
            )
            Text(sub, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
        }
        if (trailing != null) {
            Column(Modifier.padding(start = 10.dp)) { trailing() }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ResultList(
    units: List<UnitDef>,
    selected: UnitDef?,
    valueOf: (UnitDef) -> BigDecimal?,
    onPick: (UnitDef, BigDecimal) -> Unit,
    modifier: Modifier,
) {
    val context = LocalContext.current
    LazyColumn(modifier) {
        items(units, key = { it.id }) { u ->
            val v = valueOf(u)
            val shown = v?.let { formatSmart(it) } ?: "-"
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(if (u == selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surface)
                    .combinedClickable(
                        onClick = { if (v != null) onPick(u, v) },
                        onLongClick = { if (v != null) copyToClipboard(context, shown.replace(",", "")) },
                    )
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(u.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Text(shown, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(" ${u.symbol}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        }
    }
}
