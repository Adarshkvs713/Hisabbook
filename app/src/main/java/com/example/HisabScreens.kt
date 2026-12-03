```kotlin
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.example

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ============================================================================
// FINTECH THEME PALETTE (LIGHT & DARK)
// ============================================================================

private val EmeraldPrimary = Color(0xFF0F8A5F)
private val EmeraldContainer = Color(0xFFD8F5E9)
private val NavyAccent = Color(0xFF1D4ED8)
private val PendingCoral = Color(0xFFDC2626)
private val PendingAmber = Color(0xFFD97706)
private val SoftBgLight = Color(0xFFF6F8FA)
private val CardBgLight = Color(0xFFFFFFFF)
private val SoftBgDark = Color(0xFF0F172A)
private val CardBgDark = Color(0xFF1E293B)

@Composable
fun HisabBookTheme(themeMode: String, content: @Composable () -> Unit) {
    val useDark = when (themeMode) {
        "Dark" -> true
        "Light" -> false
        else -> isSystemInDarkTheme()
    }
    val colors = if (useDark) {
        darkColorScheme(
            primary = Color(0xFF34D399),
            onPrimary = Color(0xFF052E16),
            primaryContainer = Color(0xFF065F46),
            onPrimaryContainer = Color(0xFFD1FAE5),
            secondary = Color(0xFF60A5FA),
            background = SoftBgDark,
            surface = CardBgDark,
            surfaceVariant = Color(0xFF334155),
            error = Color(0xFFF87171)
        )
    } else {
        lightColorScheme(
            primary = EmeraldPrimary,
            onPrimary = Color.White,
            primaryContainer = EmeraldContainer,
            onPrimaryContainer = Color(0xFF064E3B),
            secondary = NavyAccent,
            background = SoftBgLight,
            surface = CardBgLight,
            surfaceVariant = Color(0xFFE2E8F0),
            error = PendingCoral
        )
    }
    MaterialTheme(colorScheme = colors, content = content)
}

// ============================================================================
// ROOT APP SHELL WITH BOTTOM NAVIGATION
// ============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HisabBookApp(
    viewModel: HisabViewModel,
    onShareText: (title: String, body: String) -> Unit
) {
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.snackbarMessage) {
        state.snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
            viewModel.clearMessage()
        }
    }

    HisabBookTheme(themeMode = state.settings.themeMode) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 4.dp
                ) {
                    BottomTab.values().forEach { tab ->
                        val icon = when (tab) {
                            BottomTab.HOME -> Icons.Default.Home
                            BottomTab.LEDGER -> Icons.Default.Person
                            BottomTab.ADD -> Icons.Default.AddCircle
                            BottomTab.REPORTS -> Icons.Default.DateRange
                            BottomTab.SETTINGS -> Icons.Default.Settings
                        }
                        NavigationBarItem(
                            selected = state.currentTab == tab,
                            onClick = { viewModel.selectTab(tab) },
                            icon = { Icon(icon, contentDescription = tab.label) },
                            label = { Text(tab.label, fontSize = 11.sp, maxLines = 1) }
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when (state.currentTab) {
                    BottomTab.HOME -> HomeDashboardScreen(state, viewModel)
                    BottomTab.LEDGER -> {
                        val selectedVendor = state.vendors.find { it.id == state.selectedVendorId }
                        if (selectedVendor != null) {
                            VendorDetailLedgerScreen(selectedVendor, state, viewModel, onShareText)
                        } else {
                            VendorsListScreen(state, viewModel)
                        }
                    }
                    BottomTab.ADD -> AddEntryScreen(state, viewModel)
                    BottomTab.REPORTS -> ReportsAndCalendarScreen(state, viewModel, onShareText)
                    BottomTab.SETTINGS -> SettingsScreen(state, viewModel, onShareText)
                }
            }
        }
    }
}

// ============================================================================
// 1. HOME DASHBOARD SCREEN
// ============================================================================

@Composable
fun HomeDashboardScreen(state: HisabUiState, viewModel: HisabViewModel) {
    val sym = state.settings.currencySymbol
    var showAddVendorDialog by remember { mutableStateOf(false) }
    var showQuickPaymentDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header + Month Switcher
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "HisabBook",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "${state.settings.userName} • ${HisabFormat.formatDateDisplay(HisabFormat.todayIso())}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                MonthSelectorChip(
                    yearMonth = state.selectedMonth,
                    onPrev = { viewModel.shiftSelectedMonth(-1) },
                    onNext = { viewModel.shiftSelectedMonth(1) }
                )
            }
        }

        // 2x2 Financial Overview Grid
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricCard(
                        modifier = Modifier.weight(1f),
                        title = "Monthly Expenses",
                        value = HisabFormat.formatMoney(state.totalExpensesThisMonthPaise, sym),
                        subtitle = "Vendors + General",
                        accent = NavyAccent
                    )
                    MetricCard(
                        modifier = Modifier.weight(1f),
                        title = "Outstanding Due",
                        value = HisabFormat.formatMoney(state.totalOutstandingPaise, sym),
                        subtitle = "Pending credit",
                        accent = if (state.totalOutstandingPaise > 0) PendingCoral else EmeraldPrimary
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricCard(
                        modifier = Modifier.weight(1f),
                        title = "Paid This Month",
                        value = HisabFormat.formatMoney(state.totalPaidThisMonthPaise, sym),
                        subtitle = "Settled amount",
                        accent = EmeraldPrimary
                    )
                    MetricCard(
                        modifier = Modifier.weight(1f),
                        title = "Active Vendors",
                        value = "${state.activeVendorsCount}",
                        subtitle = "${state.reminders.count { !it.isCompleted }} reminders",
                        accent = PendingAmber
                    )
                }
            }
        }

        // Quick Actions Row
        item {
            Text("Quick Actions", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AssistChip(
                    onClick = { viewModel.selectTab(BottomTab.ADD) },
                    label = { Text("Daily Entry") },
                    leadingIcon = { Icon(Icons.Default.Add, null, Modifier.size(16.dp)) }
                )
                AssistChip(
                    onClick = { showAddVendorDialog = true },
                    label = { Text("Add Vendor") },
                    leadingIcon = { Icon(Icons.Default.Person, null, Modifier.size(16.dp)) }
                )
                AssistChip(
                    onClick = { showQuickPaymentDialog = true },
                    label = { Text("Record Payment") },
                    leadingIcon = { Icon(Icons.Default.CheckCircle, null, Modifier.size(16.dp)) }
                )
                AssistChip(
                    onClick = { viewModel.selectTab(BottomTab.REPORTS) },
                    label = { Text("Monthly Report") },
                    leadingIcon = { Icon(Icons.Default.DateRange, null, Modifier.size(16.dp)) }
                )
            }
        }

        // Today's One-Tap Quick Entry Cards (Core Milkman Workflow)
        if (state.vendors.any { it.isActive }) {
            item {
                Text(
                    "Today's One-Tap Entry (${HisabFormat.formatDateDisplay(HisabFormat.todayIso())})",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp
                )
            }
            items(state.vendors.filter { it.isActive }.take(4), key = { "quick_${it.id}" }) { vendor ->
                val todayEntries = state.dailyEntries.filter {
                    it.vendorId == vendor.id && it.entryDate == HisabFormat.todayIso()
                }
                val outstanding = viewModel.getVendorOutstanding(vendor)
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { viewModel.openVendorLedger(vendor.id) }
                            ) {
                                Text(vendor.name, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Text(
                                    "${vendor.defaultProduct} • ${HisabFormat.formatMoney(vendor.defaultPricePaise, sym)}/${vendor.unit}",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    HisabFormat.formatMoney(outstanding, sym),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = if (outstanding > 0) PendingCoral else EmeraldPrimary
                                )
                                Text(
                                    if (todayEntries.isNotEmpty()) "Logged today" else "Not logged",
                                    fontSize = 11.sp,
                                    color = if (todayEntries.isNotEmpty()) EmeraldPrimary else PendingAmber
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(0.5, 1.0, 1.5, 2.0).forEach { qty ->
                                OutlinedButton(
                                    onClick = { viewModel.addQuickDailyEntry(vendor, qty) },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text(HisabFormat.formatQty(qty), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            TextButton(
                                onClick = { viewModel.addQuickDailyEntry(vendor, 0.0, isSkipped = true) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Text("Skip", fontSize = 12.sp, color = PendingAmber)
                            }
                        }
                    }
                }
            }
        }

        // Spending Breakdown Chart Card
        item {
            SpendingBreakdownCard(state, sym)
        }

        // Upcoming Reminders
        val activeReminders = state.reminders.filter { !it.isCompleted }
        if (activeReminders.isNotEmpty()) {
            item {
                Text("Upcoming Reminders", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            }
            items(activeReminders.take(3), key = { "rem_${it.id}" }) { rem ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Notifications, null, tint = PendingAmber)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(rem.title, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                            Text(
                                "Due: ${HisabFormat.formatDateDisplay(rem.dueDate)}" +
                                    if (rem.amountPaise > 0) " • ${HisabFormat.formatMoney(rem.amountPaise, sym)}" else "",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { viewModel.toggleReminder(rem.id, true) }) {
                            Icon(Icons.Default.Check, "Done", tint = EmeraldPrimary)
                        }
                    }
                }
            }
        }

        // Recent Activity
        item {
            Text("Recent Activity", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        }
        if (state.recentActivity.isEmpty()) {
            item {
                EmptyStateBox("No transactions yet. Use Today's Quick Entry or Add Entry to begin.")
            }
        } else {
            items(state.recentActivity.take(8), key = { it.id }) { act ->
                ActivityRowCard(act, sym)
            }
        }
    }

    if (showAddVendorDialog) {
        VendorFormDialog(
            initial = null,
            defaultCycle = state.settings.defaultBillingCycle,
            onDismiss = { showAddVendorDialog = false },
            onSave = {
                viewModel.saveVendor(it)
                showAddVendorDialog = false
            }
        )
    }

    if (showQuickPaymentDialog && state.vendors.isNotEmpty()) {
        RecordPaymentDialog(
            vendors = state.vendors,
            preselectedVendor = state.vendors.first(),
            billingMonth = state.selectedMonth,
            onDismiss = { showQuickPaymentDialog = false },
            onSave = {
                viewModel.recordPayment(it)
                showQuickPaymentDialog = false
            }
        )
    }
}

// ============================================================================
// 2. PEOPLE & VENDORS LIST + INDIVIDUAL VENDOR LEDGER
// ============================================================================

@Composable
fun VendorsListScreen(state: HisabUiState, viewModel: HisabViewModel) {
    val sym = state.settings.currencySymbol
    var searchQuery by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }

    val filtered = state.vendors.filter {
        it.name.contains(searchQuery, ignoreCase = true) ||
            it.category.contains(searchQuery, ignoreCase = true) ||
            it.defaultProduct.contains(searchQuery, ignoreCase = true)
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddDialog = true },
                containerColor = MaterialTheme.colorScheme.primary
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add Vendor")
            }
        }
    ) { pad ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad),
            contentPadding = PaddingVa
