@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.example

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun HisabApp(
    viewModel: HisabViewModel,
    onShare: (String, String) -> Unit
) {
    val state by viewModel.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = state.tab == tab,
                        onClick = { viewModel.selectTab(tab) },
                        icon = { Text(tab.label.first().toString()) },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (state.tab) {
                Tab.HOME -> HomeScreen(state, viewModel)
                Tab.VENDORS -> VendorScreen(state, viewModel)
                Tab.ENTRY -> EntryScreen(state, viewModel)
                Tab.REPORTS -> ReportScreen(state, viewModel, onShare)
                Tab.SETTINGS -> SettingsScreen(viewModel, onShare)
            }
        }
    }
}

@Composable
fun HomeScreen(state: AppState, viewModel: HisabViewModel) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                "HisabBook",
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold
            )
        }

        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    val monthEntries = state.entries.filter {
                        it.date.startsWith(state.selectedMonth)
                    }
                    val monthExpenses = state.expenses.filter {
                        it.date.startsWith(state.selectedMonth)
                    }
                    val purchaseTotal =
                        monthEntries.filter { !it.skipped }.sumOf { it.totalPaise }
                    val expenseTotal =
                        monthExpenses.sumOf { it.amountPaise }

                    Text("Monthly Purchases")
                    Text(
                        HisabFormat.formatMoney(purchaseTotal),
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("Monthly Expenses")
                    Text(
                        HisabFormat.formatMoney(expenseTotal),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(-1, 1).forEach { delta ->
                    OutlinedButton(
                        onClick = { viewModel.shiftMonth(delta) }
                    ) {
                        Text(if (delta < 0) "Previous" else "Next")
                    }
                }
            }
        }

        item {
            Text(
                "Outstanding",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
        }

        items(state.vendors) { vendor ->
            Card(Modifier.fillMaxWidth()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(vendor.name)
                    Text(
                        HisabFormat.formatMoney(viewModel.outstanding(vendor)),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun VendorScreen(state: AppState, viewModel: HisabViewModel) {
    var showDialog by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var product by remember { mutableStateOf("Milk") }
    var price by remember { mutableStateOf("60") }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = { showDialog = true }) {
                Text("+")
            }
        }
    ) { padding ->
        LazyColumn(
            Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(state.vendors) { vendor ->
                Card(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(vendor.name, fontWeight = FontWeight.Bold)
                            Text(
                                "${vendor.product} • ${HisabFormat.formatMoney(vendor.pricePaise)}",
                                fontSize = 12.sp
                            )
                        }
                        TextButton(
                            onClick = { viewModel.deleteVendor(vendor.id) }
                        ) {
                            Text("Delete")
                        }
                    }
                }
            }
        }
    }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text("Add Vendor") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Name") }
                    )
                    OutlinedTextField(
                        value = product,
                        onValueChange = { product = it },
                        label = { Text("Product") }
                    )
                    OutlinedTextField(
                        value = price,
                        onValueChange = { price = it },
                        label = { Text("Price in rupees") }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val paise = ((price.toDoubleOrNull() ?: 0.0) * 100).toLong()
                    viewModel.addVendor(
                        Vendor(
                            name = name,
                            product = product,
                            pricePaise = paise
                        )
                    )
                    showDialog = false
                }) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
fun EntryScreen(state: AppState, viewModel: HisabViewModel) {
    if (state.vendors.isEmpty()) {
        Box(
            Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            Text("Add a vendor first.")
        }
        return
    }

    var vendorId by remember {
        mutableStateOf(state.vendors.first().id)
    }
    var quantity by remember { mutableStateOf("1") }
    var skipped by remember { mutableStateOf(false) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                "Daily Entry",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
        }

        item {
            state.vendors.forEach { vendor ->
                FilterChip(
                    selected = vendorId == vendor.id,
                    onClick = { vendorId = vendor.id },
                    label = { Text(vendor.name) }
                )
                Spacer(Modifier.width(6.dp))
            }
        }

        item {
            OutlinedTextField(
                value = quantity,
                onValueChange = { quantity = it },
                enabled = !skipped,
                label = { Text("Quantity") }
            )
        }

        item {
            Row {
                Checkbox(
                    checked = skipped,
                    onCheckedChange = { skipped = it }
                )
                Text(
                    "Skipped",
                    modifier = Modifier.padding(top = 12.dp)
                )
            }
        }

        item {
            Button(
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val vendor = state.vendors.find { it.id == vendorId } ?: return@Button
                    val q = quantity.toDoubleOrNull() ?: 0.0
                    val total = if (skipped) 0L else
                        ((q * vendor.pricePaise).toLong())

                    viewModel.addEntry(
                        Entry(
                            vendorId = vendor.id,
                            product = vendor.product,
                            quantity = if (skipped) 0.0 else q,
                            ratePaise = vendor.pricePaise,
                            totalPaise = total,
                            date = HisabFormat.today(),
                            skipped = skipped
                        )
                    )
                }
            ) {
                Text("Save Entry")
            }
        }

        items(state.entries) { entry ->
            val vendorName =
                state.vendors.find { it.id == entry.vendorId }?.name ?: "Vendor"

            Card(Modifier.fillMaxWidth()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(vendorName, fontWeight = FontWeight.Bold)
                        Text(entry.date, fontSize = 12.sp)
                    }
                    Text(HisabFormat.formatMoney(entry.totalPaise))
                }
            }
        }
    }
}

@Composable
fun ReportScreen(
    state: AppState,
    viewModel: HisabViewModel,
    onShare: (String, String) -> Unit
) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                "Reports",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
        }

        item {
            val entries = state.entries
                .filter { it.date.startsWith(state.selectedMonth) }
                .filter { !it.skipped }
                .sumOf { it.totalPaise }

            val payments = state.payments
                .filter { it.date.startsWith(state.selectedMonth) }
                .sumOf { it.amountPaise }

            val expenses = state.expenses
                .filter { it.date.startsWith(state.selectedMonth) }
                .sumOf { it.amountPaise }

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("Purchases: ${HisabFormat.formatMoney(entries)}")
                    Text("Payments: ${HisabFormat.formatMoney(payments)}")
                    Text("General Expenses: ${HisabFormat.formatMoney(expenses)}")
                }
            }
        }

        item {
            Button(
                onClick = {
                    onShare(
                        "HisabBook CSV",
                        viewModel.csvReport()
                    )
                }
            ) {
                Text("Share CSV Report")
            }

            Spacer(Modifier.height(8.dp))

            Button(
                onClick = {
                    onShare(
                        "HisabBook Backup",
                        viewModel.backupJson()
                    )
                }
            ) {
                Text("Share Backup")
            }
        }
    }
}

@Composable
fun SettingsScreen(
    viewModel: HisabViewModel,
    onShare: (String, String) -> Unit
) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            "Settings",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold
        )

        Text("HisabBook stores data locally on this device.")

        Button(onClick = {
            onShare("HisabBook Backup", viewModel.backupJson())
        }) {
            Text("Share Database Summary")
        }
    }
}
