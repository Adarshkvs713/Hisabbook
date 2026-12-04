package com.example

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class Tab(val label: String) {
    HOME("Home"),
    VENDORS("Vendors"),
    ENTRY("Entry"),
    REPORTS("Reports"),
    SETTINGS("Settings")
}

data class AppState(
    val tab: Tab = Tab.HOME,
    val selectedMonth: String = HisabFormat.currentMonth(),
    val vendors: List<Vendor> = emptyList(),
    val entries: List<Entry> = emptyList(),
    val payments: List<Payment> = emptyList(),
    val expenses: List<Expense> = emptyList(),
    val reminders: List<Reminder> = emptyList(),
    val message: String? = null
)

class HisabViewModel(private val db: HisabDatabase) {
    private val mutableState = MutableStateFlow(AppState())
    val state: StateFlow<AppState> = mutableState.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        mutableState.update {
            it.copy(
                vendors = db.getVendors(),
                entries = db.getEntries(),
                payments = db.getPayments(),
                expenses = db.getExpenses(),
                reminders = db.getReminders(),
                message = null
            )
        }
    }

    fun selectTab(tab: Tab) {
        mutableState.update { it.copy(tab = tab) }
    }

    fun shiftMonth(delta: Int) {
        mutableState.update {
            it.copy(selectedMonth = HisabFormat.monthBefore(it.selectedMonth, delta))
        }
    }

    fun clearMessage() {
        mutableState.update { it.copy(message = null) }
    }

    fun addVendor(vendor: Vendor) {
        if (vendor.name.isBlank()) return
        db.insertVendor(vendor)
        refresh()
        mutableState.update { it.copy(message = "Vendor added") }
    }

    fun updateVendor(vendor: Vendor) {
        db.updateVendor(vendor)
        refresh()
        mutableState.update { it.copy(message = "Vendor updated") }
    }

    fun deleteVendor(id: Long) {
        db.deleteVendor(id)
        refresh()
        mutableState.update { it.copy(message = "Vendor deleted") }
    }

    fun addEntry(entry: Entry) {
        db.insertEntry(entry)
        refresh()
        mutableState.update { it.copy(message = "Entry saved") }
    }

    fun deleteEntry(id: Long) {
        db.deleteEntry(id)
        refresh()
    }

    fun addPayment(payment: Payment) {
        if (payment.amountPaise <= 0) return
        db.insertPayment(payment)
        refresh()
        mutableState.update { it.copy(message = "Payment recorded") }
    }

    fun deletePayment(id: Long) {
        db.deletePayment(id)
        refresh()
    }

    fun addExpense(expense: Expense) {
        if (expense.title.isBlank() || expense.amountPaise <= 0) return
        db.insertExpense(expense)
        refresh()
        mutableState.update { it.copy(message = "Expense saved") }
    }

    fun deleteExpense(id: Long) {
        db.deleteExpense(id)
        refresh()
    }

    fun addReminder(reminder: Reminder) {
        db.insertReminder(reminder)
        refresh()
    }

    fun toggleReminder(id: Long) {
        db.toggleReminder(id)
        refresh()
    }

    fun outstanding(vendor: Vendor): Long {
        val s = mutableState.value
        val charged = s.entries
            .filter { it.vendorId == vendor.id && !it.skipped }
            .sumOf { it.totalPaise }
        val paid = s.payments
            .filter { it.vendorId == vendor.id }
            .sumOf { it.amountPaise }
        return kotlin.math.max(
            0,
            vendor.openingBalancePaise + charged - paid
        ).toLong()
    }

    fun csvReport(): String {
        val s = mutableState.value
        val output = StringBuilder("Type,Name,Date,Amount,Notes\n")

        s.entries.forEach { entry ->
            val name = s.vendors.find { it.id == entry.vendorId }?.name ?: "Vendor"
            output.append("Entry,$name,${entry.date},${entry.totalPaise},\n")
        }

        s.payments.forEach { payment ->
            val name = s.vendors.find { it.id == payment.vendorId }?.name ?: "Vendor"
            output.append("Payment,$name,${payment.date},${payment.amountPaise},\n")
        }

        s.expenses.forEach { expense ->
            output.append("Expense,${expense.title},${expense.date},${expense.amountPaise},\n")
        }

        return output.toString()
    }

    fun backupJson(): String {
        val s = mutableState.value
        return buildString {
            append("{\"vendors\":")
            append(s.vendors.size)
            append(",\"entries\":")
            append(s.entries.size)
            append(",\"payments\":")
            append(s.payments.size)
            append(",\"expenses\":")
            append(s.expenses.size)
            append("}")
        }
    }
}
