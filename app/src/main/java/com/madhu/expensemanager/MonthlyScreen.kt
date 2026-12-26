package com.madhu.expensemanager

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val monthYearFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.forLanguageTag("en-IN"))
private val shortMonthFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM yy", Locale.forLanguageTag("en-IN"))
private val txDayFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("en-IN"))

private data class MonthSummary(
    val month: YearMonth,
    val income: Double,
    val expense: Double,
    val incomeCount: Int,
    val expenseCount: Int,
)

private data class CategoryTotal(
    val cat: Cat,
    val total: Double,
    val count: Int,
    val items: List<Tx>,
)

private fun monthOf(t: Tx): YearMonth =
    YearMonth.from(Instant.ofEpochMilli(t.dateMillis).atZone(zone))

private fun buildMonthlySummaries(list: List<Tx>): List<MonthSummary> {
    val grouped = list.groupBy(::monthOf)
    return grouped.entries
        .map { (ym, txs) ->
            val incomes = txs.filter { it.type == TxType.INCOME }
            val expenses = txs.filter { it.type == TxType.EXPENSE }
            MonthSummary(
                month = ym,
                income = incomes.sumOf { it.amount },
                expense = expenses.sumOf { it.amount },
                incomeCount = incomes.size,
                expenseCount = expenses.size,
            )
        }
        .sortedByDescending { it.month }
}

private fun buildCategoryTotals(list: List<Tx>, cats: List<Cat>, type: TxType): List<CategoryTotal> {
    val map = LinkedHashMap<String, MutableList<Tx>>()
    val catByName = LinkedHashMap<String, Cat>()
    list.filter { it.type == type }.forEach { t ->
        val c = parseCat(t.category, cats)
        catByName.putIfAbsent(c.name, c)
        map.getOrPut(c.name) { mutableListOf() }.add(t)
    }
    return map.entries
        .map { (name, txs) ->
            val sorted = txs.sortedByDescending { it.dateMillis }
            CategoryTotal(
                cat = catByName.getValue(name),
                total = sorted.sumOf { it.amount },
                count = sorted.size,
                items = sorted,
            )
        }
        .sortedByDescending { it.total }
}

@Composable
fun MonthlyScreen(
    vm: ExpenseViewModel,
    dark: Boolean,
    onEditTx: (Long) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)

    val cs = MaterialTheme.colorScheme
    val currentMonth = remember { YearMonth.now() }
    var selectedMonth by remember { mutableStateOf(currentMonth) }
    // 0 = Expenses, 1 = Income, 2 = All months
    var tab by remember { mutableIntStateOf(0) }
    var expandedCat by remember { mutableStateOf<String?>(null) }

    val monthlySummaries = remember(vm.transactions) { buildMonthlySummaries(vm.transactions) }
    val monthChips = remember(monthlySummaries, currentMonth) {
        val all = linkedSetOf(currentMonth)
        monthlySummaries.forEach { all.add(it.month) }
        all.sortedByDescending { it }
    }

    val monthTxs = remember(vm.transactions, selectedMonth) {
        vm.transactions.filter { monthOf(it) == selectedMonth }
    }
    val monthIncome = remember(monthTxs) { monthTxs.filter { it.type == TxType.INCOME }.sumOf { it.amount } }
    val monthExpense = remember(monthTxs) { monthTxs.filter { it.type == TxType.EXPENSE }.sumOf { it.amount } }
    val incomeCount = remember(monthTxs) { monthTxs.count { it.type == TxType.INCOME } }
    val expenseCount = remember(monthTxs) { monthTxs.count { it.type == TxType.EXPENSE } }

    val expenseCats = remember(monthTxs, vm.categories) {
        buildCategoryTotals(monthTxs, vm.categories, TxType.EXPENSE)
    }
    val incomeCats = remember(monthTxs, vm.categories) {
        buildCategoryTotals(monthTxs, vm.categories, TxType.INCOME)
    }

    val headerBg = if (dark) Color(0xFF1E40AF) else Color(0xFF2563EB)
    val soft = Color(0xFFDBEAFE)
    val canGoNext = selectedMonth < currentMonth

    Scaffold(
        containerColor = cs.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = 32.dp),
        ) {
            item {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp))
                        .background(headerBg)
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp)
                        .padding(top = 8.dp, bottom = 20.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(
                                painter = painterResource(R.drawable.ic_arrow_back),
                                contentDescription = "Back",
                                tint = Color.White,
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "Monthly Report",
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    if (tab != 2) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.2f))
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            IconButton(onClick = {
                                selectedMonth = selectedMonth.minusMonths(1)
                                expandedCat = null
                            }) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_chevron_left),
                                    contentDescription = "Previous month",
                                    tint = Color.White,
                                )
                            }
                            Text(
                                selectedMonth.format(monthYearFmt),
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            IconButton(
                                onClick = {
                                    selectedMonth = selectedMonth.plusMonths(1)
                                    expandedCat = null
                                },
                                enabled = canGoNext,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_chevron_right),
                                    contentDescription = "Next month",
                                    tint = Color.White.copy(alpha = if (canGoNext) 1f else 0.35f),
                                )
                            }
                        }

                        if (monthChips.size > 1) {
                            Spacer(Modifier.height(10.dp))
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                monthChips.forEach { ym ->
                                    val selected = ym == selectedMonth
                                    Box(
                                        Modifier
                                            .clip(CircleShape)
                                            .background(if (selected) Color.White else Color.White.copy(alpha = 0.18f))
                                            .clickable {
                                                selectedMonth = ym
                                                expandedCat = null
                                            }
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                    ) {
                                        Text(
                                            ym.format(shortMonthFmt),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (selected) Color(0xFF1D4ED8) else soft,
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(14.dp))
                        val net = monthIncome - monthExpense
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.2f))
                                .padding(14.dp)
                        ) {
                            Text("Net for ${selectedMonth.format(shortMonthFmt)}", color = soft, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                (if (net < 0) "-" else "") + fmt(abs(net)),
                                color = Color.White,
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }

                        Spacer(Modifier.height(10.dp))
                        Row(
                            Modifier.padding(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            MiniStat(
                                arrow = "↓ ",
                                arrowColor = Color(0xFF86EFAC),
                                label = "Income",
                                value = fmt(monthIncome),
                                sub = "$incomeCount txn${if (incomeCount == 1) "" else "s"}",
                                modifier = Modifier.weight(1f),
                            )
                            MiniStat(
                                arrow = "↑ ",
                                arrowColor = Color(0xFFFCA5A5),
                                label = "Expense",
                                value = fmt(monthExpense),
                                sub = "$expenseCount txn${if (expenseCount == 1) "" else "s"}",
                                modifier = Modifier.weight(1f),
                            )
                        }
                    } else {
                        Spacer(Modifier.height(8.dp))
                        val allInc = monthlySummaries.sumOf { it.income }
                        val allExp = monthlySummaries.sumOf { it.expense }
                        val net = allInc - allExp
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.2f))
                                .padding(14.dp)
                        ) {
                            Text(
                                "${monthlySummaries.size} month${if (monthlySummaries.size == 1) "" else "s"} recorded",
                                color = soft,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                (if (net < 0) "-" else "") + fmt(abs(net)),
                                color = Color.White,
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                Text("↓ ${fmt(allInc)}", color = Color(0xFF86EFAC), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text("↑ ${fmt(allExp)}", color = Color(0xFFFCA5A5), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            item {
                Box(Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 12.dp)) {
                    SegmentedControl(
                        items = listOf("Expenses", "Income", "All months"),
                        selectedIndex = tab,
                        onSelect = {
                            tab = it
                            expandedCat = null
                        },
                        track = cs.onSurface.copy(alpha = 0.08f),
                        selectedBg = cs.surface,
                        selectedFg = cs.primary,
                        unselectedFg = cs.onSurfaceVariant,
                        selectedFgFor = { i ->
                            when (i) {
                                0 -> ExpenseRed
                                1 -> IncomeGreen
                                else -> cs.primary
                            }
                        },
                    )
                }
            }

            if (tab == 2) {
                if (monthlySummaries.isEmpty()) {
                    item {
                        EmptyMonthState("📅", "No monthly history yet.")
                    }
                } else {
                    items(monthlySummaries, key = { it.month.toString() }) { ms ->
                        MonthSummaryCard(
                            summary = ms,
                            onClick = {
                                selectedMonth = ms.month
                                tab = 0
                                expandedCat = null
                            },
                        )
                    }
                }
            } else {
                val isExpense = tab == 0
                val catTotals = if (isExpense) expenseCats else incomeCats
                val grandTotal = if (isExpense) monthExpense else monthIncome
                val accent = if (isExpense) ExpenseRed else IncomeGreen
                val sign = if (isExpense) "-" else "+"

                if (catTotals.isEmpty()) {
                    item {
                        EmptyMonthState(
                            emoji = if (isExpense) "🧾" else "💰",
                            message = "No ${if (isExpense) "expenses" else "income"} in ${selectedMonth.format(monthYearFmt)}.",
                        )
                    }
                } else {
                    item {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "${if (isExpense) "Expenses" else "Income"} by category",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = cs.onSurface,
                            )
                            Text(
                                sign + fmt(grandTotal),
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = accent,
                            )
                        }
                    }

                    items(catTotals, key = { "${tab}_${it.cat.name}" }) { ct ->
                        val isOpen = expandedCat == ct.cat.name
                        CategoryTotalCard(
                            row = ct,
                            grandTotal = grandTotal,
                            isExpense = isExpense,
                            expanded = isOpen,
                            onToggle = { expandedCat = if (isOpen) null else ct.cat.name },
                            onEditTx = onEditTx,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniStat(
    arrow: String,
    arrowColor: Color,
    label: String,
    value: String,
    sub: String,
    modifier: Modifier,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.2f))
            .padding(12.dp)
    ) {
        Row {
            Text(arrow, color = arrowColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text(label, color = Color(0xFFDBEAFE), fontSize = 12.sp)
        }
        Text(
            value,
            color = Color.White,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(sub, color = Color(0xFFDBEAFE).copy(alpha = 0.85f), fontSize = 11.sp)
    }
}

@Composable
private fun EmptyMonthState(emoji: String, message: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(emoji, fontSize = 40.sp)
        Spacer(Modifier.height(8.dp))
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
    }
}

@Composable
private fun CategoryTotalCard(
    row: CategoryTotal,
    grandTotal: Double,
    isExpense: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
    onEditTx: (Long) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val frac = if (grandTotal > 0) (row.total / grandTotal).toFloat().coerceIn(0f, 1f) else 0f
    val pct = (frac * 100).roundToInt()
    val accent = if (isExpense) ExpenseRed else IncomeGreen
    val sign = if (isExpense) "-" else "+"

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp),
        shape = RoundedCornerShape(12.dp),
        color = cs.surfaceVariant,
        border = BorderStroke(1.dp, cs.outline.copy(alpha = 0.5f)),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(cs.background)
                        .border(2.5.dp, Color(row.cat.color), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(row.cat.emoji, fontSize = 18.sp)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        row.cat.name,
                        fontWeight = FontWeight.Bold,
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${row.count} transaction${if (row.count == 1) "" else "s"} · $pct%",
                        fontSize = 12.sp,
                        color = cs.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        sign + fmt(row.total),
                        fontWeight = FontWeight.Bold,
                        color = accent,
                        fontSize = 15.sp,
                    )
                    Text(
                        if (expanded) "Hide ▴" else "Show ▾",
                        fontSize = 11.sp,
                        color = cs.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(cs.onSurface.copy(alpha = 0.1f))
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(frac)
                        .fillMaxHeight()
                        .background(Color(row.cat.color))
                )
            }

            if (expanded) {
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = cs.outline.copy(alpha = 0.6f))
                row.items.forEachIndexed { i, tx ->
                    val date = Instant.ofEpochMilli(tx.dateMillis).atZone(zone).toLocalDate().format(txDayFmt)
                    val meta = date +
                        (if (tx.method.isNotEmpty()) " • ${tx.method}" else "") +
                        (if (tx.note.isNotEmpty()) " • ${tx.note}" else "")
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onEditTx(tx.id) }
                            .padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            meta,
                            fontSize = 13.sp,
                            color = cs.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            sign + fmt(tx.amount),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = accent,
                        )
                    }
                    if (i != row.items.lastIndex) {
                        HorizontalDivider(color = cs.outline.copy(alpha = 0.3f))
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthSummaryCard(summary: MonthSummary, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val net = summary.income - summary.expense
    val maxVal = maxOf(summary.income, summary.expense, 1.0)
    val incFrac = (summary.income / maxVal).toFloat().coerceIn(0f, 1f)
    val expFrac = (summary.expense / maxVal).toFloat().coerceIn(0f, 1f)
    val totalCount = summary.incomeCount + summary.expenseCount

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp),
        shape = RoundedCornerShape(12.dp),
        color = cs.surfaceVariant,
        border = BorderStroke(1.dp, cs.outline.copy(alpha = 0.5f)),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(16.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        summary.month.format(monthYearFmt),
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = cs.onSurface,
                    )
                    Text(
                        "$totalCount transaction${if (totalCount == 1) "" else "s"} · Tap for categories",
                        fontSize = 12.sp,
                        color = cs.onSurfaceVariant,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("Net", fontSize = 11.sp, color = cs.onSurfaceVariant)
                    Text(
                        (if (net < 0) "-" else "") + fmt(abs(net)),
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = if (net < 0) ExpenseRed else IncomeGreen,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            BarLine("Income", fmt(summary.income), incFrac, IncomeGreen)
            Spacer(Modifier.height(8.dp))
            BarLine("Expense", fmt(summary.expense), expFrac, ExpenseRed)
        }
    }
}

@Composable
private fun BarLine(label: String, value: String, frac: Float, color: Color) {
    val cs = MaterialTheme.colorScheme
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, fontSize = 12.sp, color = cs.onSurfaceVariant)
            Text(value, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = color)
        }
        Spacer(Modifier.height(3.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(50))
                .background(cs.onSurface.copy(alpha = 0.08f))
        ) {
            Box(
                Modifier
                    .fillMaxWidth(frac)
                    .fillMaxHeight()
                    .background(color)
            )
        }
    }
}
