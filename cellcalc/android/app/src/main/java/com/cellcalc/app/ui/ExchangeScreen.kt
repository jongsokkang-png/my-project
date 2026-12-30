package com.cellcalc.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cellcalc.app.core.Currencies
import com.cellcalc.app.core.Currency
import com.cellcalc.app.core.NumberFormatter
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ExchangeScreen(vm: ExchangeViewModel) {
    val table = vm.table
    val base = Currencies.byCode(vm.base)
    val amount = vm.input.value
    val updated = remember(table.updatedAt) {
        if (table.updatedAt > 0) SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.KOREAN).format(Date(table.updatedAt)) else null
    }
    val others = Currencies.all.filter { it.code != base.code && table.rates.containsKey(it.code) }
    val favorites = others.filter { it.code in vm.favorites }
    val rest = others.filter { it.code !in vm.favorites }

    Column(Modifier.fillMaxSize()) {
        if (vm.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        InputCard(
            text = groupedInput(vm.input.text),
            sub = if (vm.input.isExpression && amount != null) {
                "= ${NumberFormatter.format(amount, base.fractionDigits)} ${base.code}"
            } else base.name,
            active = true,
            trailing = { CurrencyPicker(base) { vm.selectBase(it.code) } },
            modifier = Modifier.padding(12.dp),
        )
        Text(
            when {
                table.offline -> "⚠ 예시 환율(참고용)입니다. 인터넷 연결 후 새로고침하세요."
                updated != null -> "기준 시각 $updated · 매매기준율 근사치 (실제 은행 환율과 차이가 있을 수 있음)"
                else -> ""
            },
            style = MaterialTheme.typography.labelSmall,
            color = if (table.offline) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        vm.message?.let {
            Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp))
        }
        LazyColumn(Modifier.weight(1f)) {
            if (favorites.isNotEmpty()) {
                item { SectionLabel("즐겨찾기") }
                items(favorites, key = { "f-" + it.code }) { c -> CurrencyRow(vm, c, base, amount, true) }
            }
            item { SectionLabel("다른 통화") }
            items(rest, key = { "o-" + it.code }) { c -> CurrencyRow(vm, c, base, amount, false) }
        }
        MiniKeypad(onKey = vm.input::key)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CurrencyRow(vm: ExchangeViewModel, c: Currency, base: Currency, amount: BigDecimal?, favorite: Boolean) {
    val context = LocalContext.current
    val rates = vm.table.rates
    val converted = amount?.let { Currencies.convert(it, base.code, c.code, rates) }
    val unitRate = Currencies.convert(BigDecimal.ONE, base.code, c.code, rates)
    val shown = converted?.let { NumberFormatter.format(it, c.fractionDigits) } ?: "-"

    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = { if (converted != null) vm.selectBase(c.code, converted) },
                onLongClick = { if (converted != null) copyToClipboard(context, shown.replace(",", "")) },
            )
            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(c.flag, fontSize = 26.sp)
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(c.code, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(c.name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(shown, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            if (unitRate != null) {
                Text(
                    "1 ${base.code} = ${formatSmart(unitRate)} ${c.code}",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        IconButton(onClick = { vm.toggleFavorite(c.code) }) {
            Icon(
                Icons.Default.Star,
                contentDescription = if (favorite) "즐겨찾기 해제" else "즐겨찾기",
                tint = if (favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
            )
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
}

@Composable
private fun CurrencyPicker(selected: Currency, onSelect: (Currency) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }) { Text("${selected.flag} ${selected.code} ▾", fontSize = 16.sp) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Currencies.all.forEach { c ->
                DropdownMenuItem(text = { Text("${c.flag} ${c.code}  ${c.name}") }, onClick = { onSelect(c); open = false })
            }
        }
    }
}
