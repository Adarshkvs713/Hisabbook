```kotlin
package com.example

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class BottomTab(val label: String) {
    HOME("Home"),
    LEDGER("Ledger"),
    ADD("Add Entry"),
    REPORTS("Reports"),
    SETTINGS("Settings")
}

data class ActivityItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val date: String,
    val amountPaise: Long,
    val kind: String, // "PURCHASE", "PAYMENT", "EXPENSE", "SKIPPED"
    val createdAt: Long
)

data class HisabUiState(
    val currentTab: BottomTab = BottomTab.HOME,
    val selectedMonth: String = HisabFormat.currentYearMonth(),
    val selectedVendorId: Long? = null,
    val vendors: List<Vendor> = emptyList(),
    val dailyEntries: List<DailyEntry> = emptyList(),
    val payments: List<Payment> = emptyList(),
    val expenses: List<Expense> = emptyList(),
    val categories: List<String> = emptyList(),
    val reminders: List<Reminder> = emptyList(),
    val closedPeriods: Set<Pair<Long, String>> = emptySet(),
    val settings: UserSettings = UserSettings(),
    val snackbarMessage: String? = null,
    val isSubmitting: Boolean = false
) {
    val activeVendorsCount: Int
        get() = vendors.count { it.isActive }

    val thisMonthVendorPurchasesPaise: Long
        get() = dailyEntries
            .filter { it.entryDate.startsWith(selectedMonth) && !it.isSkipped }
            .sumOf { it.totalPaise }

    val thisMonthGeneralExpensesPaise: Long
        get() = expenses
            .filter { it.expenseDate.startsWith(selectedMonth) }
            .sumOf { it.amountPaise }

    val totalExpensesThisMonthPaise: Long
        get() = thisMonthVendorPurchasesPaise + thisMonthGeneralExpensesPaise

    val totalPaidThisMonthPaise: Long
        get() = payments
            .filter { it.paymentDate.startsWith(selectedMonth) }
            .sumOf { it.amountPaise } + thisMonthGeneralExpensesPaise

    val totalOutstandingPaise: Long
        get() = vendors.sumOf { vendor ->
            val charged = dailyEntries.filter { it.vendorId == vendor.id && !it.isSkipped }.sumOf { it.totalPaise }
            val paid = payments.filter { it.vendorId == vendor.id }.sumOf { it.amountPaise }
            maxOf(0L, vendor.openingBalancePaise + charged - paid)
        }

    val recentActivity: List<ActivityItem>
        get() {
            val vendorMap = vendors.associateBy { it.id }
            val items = mutableListOf<ActivityItem>()
            dailyEntries.take(25).forEach { e ->
                val vName = vendorMap[e.vendorId]?.name ?: "Vendor"
                items.add(
                    ActivityItem(
                        id = "E_${e.id}",
                        title = vName,
                        subtitle = if (e.isSkipped) "${e.productName} • Skipped" else "${e.productName} • ${HisabFormat.formatQty(e.quantity)} ${e.unit}",
                        date = e.entryDate,
                        amountPaise = e.totalPaise,
                        kind = if (e.isSkipped) "SKIPPED" else "PURCHASE",
                        createdAt = e.createdAt
                    )
                )
            }
            payments.take(25).forEach { p ->
                val vName = vendorMap[p.vendorId]?.name ?: "Vendor"
                items.add(
                    ActivityItem(
                        id = "P_${p.id}",
                        title = vName,
                        subtitle = "Payment (${p.paymentMode} • ${p.paymentType})",
                        date = p.paymentDate,
                        amountPaise = p.amountPaise,
                        kind = "PAYMENT",
                        createdAt = p.createdAt
                    )
                )
            }
            expenses.take(25).forEach { ex ->
                items.add(
                    ActivityItem(
                        id = "X_${ex.id}",
                        title = ex.title,
                        subtitle = "${ex.category} • ${ex.paymentMode}",
                        date = ex.expenseDate,
                        amountPaise = ex.amountPaise,
                        kind = "EXPENSE",
                        createdAt = ex.createdAt
                    )
                )
            }
            return items.sortedWith(compareByDescending<ActivityItem> { it.date }.thenByDescending { it.createdAt }).take(15)
        }
}

class HisabViewModel(val db: HisabDatabase) {

    private val _state = MutableStateFlow(HisabUiState())
    val state: StateFlow<HisabUiState> = _state.asStateFlow()

    init {
        db.seedSampleDataIfEmpty()
        refreshAll()
    }

    fun refreshAll() {
        _state.update { current ->
            current.copy(
                vendors = db.getAllVendors(),
                dailyEntries = db.getAllDailyEntries(),
                payments = db.getAllPayments(),
                expenses = db.getAllExpenses(),
                categories = db.getAllCategories(),
                reminders = db.getAllReminders(),
                closedPeriods = db.getClosedPeriods(),
                settings = db.getSettings(),
                isSubmitting = false
            )
        }
    }

    fun selectTab(tab: BottomTab) {
        _state.update { it.copy(currentTab = tab, selectedVendorId = if (tab != BottomTab.LEDGER) null else it.selectedVendorId) }
    }

    fun openVendorLedger(vendorId: Long?) {
        _state.update { it.copy(currentTab = BottomTab.LEDGER, selectedVendorId = vendorId) }
    }

    fun shiftSelectedMonth(delta: Int) {
        _state.update { it.copy(selectedMonth = HisabFormat.shiftMonth(it.selectedMonth, delta)) }
    }

    fun clearMessage() {
        _state.update { it.copy(snackbarMessage = null) }
    }

    private fun showMessage(msg: String) {
        _state.update { it.copy(snackbarMessage = msg) }
    }

    fun getVendorOutstanding(vendor: Vendor): Long {
        val s = _state.value
        return db.computeVendorCurrentOutstanding(vendor, s.dailyEntries, s.payments)
    }

    fun getMonthlyBill(vendor: Vendor, yearMonth: String = _state.value.selectedMonth): MonthlyBillSummary {
        val s = _state.value
        return db.computeMonthlyBill(vendor, yearMonth, s.dailyEntries, s.payments, s.closedPeriods)
    }

    fun getVendorProducts(vendorId: Long): List<VendorProduct> = db.getProductsForVendor(vendorId)

    // ---- Vendors ----

    fun saveVendor(vendor: Vendor) {
        if (vendor.name.isBlank()) {
            showMessage("Vendor name is required.")
            return
        }
        if (vendor.defaultPricePaise < 0) {
            showMessage("Price cannot be negative.")
            return
        }
        if (vendor.id == 0L) {
            val newId = db.insertVendor(vendor)
            db.insertVendorProduct(
                VendorProduct(
                    vendorId = newId,
                    productName = vendor.defaultProduct.ifBlank { "Item" },
                    unit = vendor.unit,
                    pricePaise = vendor.defaultPricePaise
                )
            )
            showMessage("Added ${vendor.name}")
        } else {
            db.updateVendor(vendor)
            showMessage("Updated ${vendor.name} (past entries keep original prices)")
        }
        refreshAll()
    }

    fun addProductToVendor(vendorId: Long, name: String, unit: String, pricePaise: Long) {
        if (name.isBlank() || pricePaise <= 0) {
            showMessage("Enter a valid product name and price.")
            return
        }
        db.insertVendorProduct(VendorProduct(vendorId = vendorId, productName = name, unit = unit, pricePaise = pricePaise))
        showMessage("Added product $name")
        refreshAll()
    }

    fun deleteVendor(vendorId: Long) {
        db.deleteVendor(vendorId)
        _state.update { it.copy(selectedVendorId = null) }
        showMessage("Vendor deleted.")
        refreshAll()
    }

    // ---- Daily Entries ----

    fun addQuickDailyEntry(vendor: Vendor, quantity: Double, isSkipped: Boolean = false, date: String = HisabFormat.todayIso()) {
        if (_state.value.isSubmitting) return
        _state.update { it.copy(isSubmitting = true) }
        val total = if (isSkipped) 0L else HisabFormat.calculateAmountPaise(quantity, vendor.defaultPricePaise)
        db.insertDailyEntry(
            DailyEntry(
                vendorId = vendor.id,
                productName = vendor.defaultProduct,
                unit = vendor.unit,
                quantity = if (isSkipped) 0.0 else quantity,
                ratePaise = vendor.defaultPricePaise,
                totalPaise = total,
                entryDate = date,
                isSkipped = isSkipped
            )
        )
        refreshAll()
        val sym = _state.value.settings.currencySymbol
        showMessage(
            if (isSkipped) "Marked ${vendor.name} as Skipped for ${HisabFormat.formatDateDisplay(date)}"
            else "Recorded ${HisabFormat.formatQty(quantity)} ${vendor.unit} (${HisabFormat.formatMoney(total, sym)}) for ${vendor.name}"
        )
    }

    fun saveDailyEntry(entry: DailyEntry) {
        if (_state.value.isSubmitting) return
        if (!entry.isSkipped && (entry.quantity <= 0.0 || entry.ratePaise < 0L)) {
            showMessage("Enter valid quantity and rate.")
            return
        }
        _state.update { it.copy(isSubmitting = true) }
        val baseAmount = HisabFormat.calculateAmountPaise(entry.quantity, entry.ratePaise)
        val computedTotal = if (entry.isSkipped) 0L else maxOf(0L, baseAmount + entry.additionalChargePaise - entry.discountPaise)
        val cleanEntry = entry.copy(totalPaise = computedTotal)
        if (entry.id == 0L) {
            db.insertDailyEntry(cleanEntry)
            showMessage("Daily entry saved.")
        } else {
            db.updateDailyEntry(cleanEntry)
            showMessage("Entry updated & ledger recalculated.")
        }
        refreshAll()
    }

    fun deleteDailyEntry(entryId: Long) {
        db.deleteDailyEntry(entryId)
        showMessage("Entry removed & ledger updated.")
        refreshAll()
    }

    // ---- Payments & Billing ----

    fun recordPayment(payment: Payment) {
        if (_state.value.isSubmitting) return
        if (payment.amountPaise <= 0L) {
            showMessage("Payment amount must be greater than zero.")
            return
        }
        // Prevent accidental duplicate payment within 5 seconds of identical details
        val now = System.currentTimeMillis()
        val duplicate = _state.value.payments.any {
            it.vendorId == payment.vendorId &&
                it.amountPaise == payment.amountPaise &&
                it.paymentDate == payment.paymentDate &&
                (now - it.createdAt) < 5000L
        }
        if (duplicate) {
            showMessage("Duplicate payment prevented.")
            return
        }
        _state.update { it.copy(isSubmitting = true) }
        db.insertPayment(payment)
        refreshAll()
        showMessage("Payment of ${HisabFormat.formatMoney(payment.amountPaise, _state.value.settings.currencySymbol)} recorded.")
    }

    fun deletePayment(paymentId: Long) {
        db.deletePayment(paymentId)
        showMessage("Payment deleted.")
        refreshAll()
    }

    fun toggleCloseBillingPeriod(vendorId: Long, yearMonth: String, close: Boolean) {
        db.setBillingPeriodClosed(vendorId, yearMonth, close)
        refreshAll()
        showMessage(
            if (close) "Billing period ${HisabFormat.formatMonthDisplay(yearMonth)} closed & balance carried forward."
            else "Billing period reopened."
        )
    }

    // ---- General Expenses ----

    fun addExpense(expense: Expense) {
        if (expense.title.isBlank() || expense.amountPaise <= 0L) {
            showMessage("Enter a valid expense title and amount.")
            return
        }
        db.insertExpense(expense)
        refreshAll()
        showMessage("Expense recorded.")
    }

    fun deleteExpense(expenseId: Long) {
        db.deleteExpense(expenseId)
        refreshAll()
        showMessage("Expense deleted.")
    }

    fun addCustomCategory(name: String) {
        if (name.isBlank()) return
        db.insertCategory(name)
        refreshAll()
        showMessage("Category '$name' added.")
    }

    // ---- Reminders & Settings ----

    fun addReminder(reminder: Reminder) {
        if (reminder.title.isBlank()) {
            showMessage("Reminder title is required.")
            return
        }
        db.insertReminder(reminder)
        refreshAll()
        showMessage("Reminder added.")
    }

    fun toggleReminder(reminderId: Long, completed: Boolean) {
        db.toggleReminderCompleted(reminderId, completed)
        refreshAll()
    }

    fun deleteReminder(reminderId: Long) {
        db.deleteReminder(reminderId)
        refreshAll()
    }

    fun updateSettings(settings: UserSettings) {
        db.updateSettings(settings)
        refreshAll()
        showMessage("Settings updated.")
    }

    fun getBackupJson(): String = db.exportBackupJson()

    fun restoreBackupJson(json: String) {
        val result = db.restoreBackupJson(json)
        if (result.isSuccess) {
            refreshAll()
            showMessage("Backup restored successfully!")
        } else {
            showMessage("Restore failed: Invalid JSON backup.")
        }
    }

    fun getCsvReport(): String {
        val s = _state.value
        return db.exportCsvReport(s.vendors, s.dailyEntries, s.payments, s.expenses)
    }
}
```
