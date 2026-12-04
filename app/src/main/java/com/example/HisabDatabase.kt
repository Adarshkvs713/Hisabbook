package com.example

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Vendor(
    val id: Long = 0,
    val name: String,
    val phone: String = "",
    val category: String = "Milkman",
    val product: String = "Milk",
    val pricePaise: Long = 6000,
    val openingBalancePaise: Long = 0,
    val isActive: Boolean = true
)

data class Entry(
    val id: Long = 0,
    val vendorId: Long,
    val product: String,
    val quantity: Double,
    val ratePaise: Long,
    val totalPaise: Long,
    val date: String,
    val skipped: Boolean = false
)

data class Payment(
    val id: Long = 0,
    val vendorId: Long,
    val amountPaise: Long,
    val date: String,
    val mode: String = "UPI"
)

data class Expense(
    val id: Long = 0,
    val title: String,
    val category: String,
    val amountPaise: Long,
    val date: String
)

data class Reminder(
    val id: Long = 0,
    val title: String,
    val dueDate: String,
    val completed: Boolean = false
)

object HisabFormat {
    fun today(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun currentMonth(): String = today().substring(0, 7)

    fun monthBefore(month: String, delta: Int): String {
        return try {
            val formatter = SimpleDateFormat("yyyy-MM", Locale.US)
            val date = formatter.parse(month) ?: Date()
            val calendar = java.util.Calendar.getInstance()
            calendar.time = date
            calendar.add(java.util.Calendar.MONTH, delta)
            formatter.format(calendar.time)
        } catch (_: Exception) {
            currentMonth()
        }
    }

    fun formatMoney(paise: Long, symbol: String = "₹"): String =
        "$symbol${paise / 100}.${(paise % 100).toString().padStart(2, '0')}".replace(".00", "")
}

class HisabDatabase(context: Context) :
    SQLiteOpenHelper(context, "hisabbook.db", null, 1) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE vendors(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                phone TEXT,
                category TEXT,
                product TEXT,
                price_paise INTEGER,
                opening_balance_paise INTEGER,
                is_active INTEGER
            )"""
        )

        db.execSQL(
            """CREATE TABLE entries(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                vendor_id INTEGER NOT NULL,
                product TEXT,
                quantity REAL,
                rate_paise INTEGER,
                total_paise INTEGER,
                entry_date TEXT,
                skipped INTEGER,
                FOREIGN KEY(vendor_id) REFERENCES vendors(id)
                ON DELETE CASCADE
            )"""
        )

        db.execSQL(
            """CREATE TABLE payments(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                vendor_id INTEGER NOT NULL,
                amount_paise INTEGER,
                payment_date TEXT,
                mode TEXT,
                FOREIGN KEY(vendor_id) REFERENCES vendors(id)
                ON DELETE CASCADE
            )"""
        )

        db.execSQL(
            """CREATE TABLE expenses(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT,
                category TEXT,
                amount_paise INTEGER,
                expense_date TEXT
            )"""
        )

        db.execSQL(
            """CREATE TABLE reminders(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT,
                due_date TEXT,
                completed INTEGER
            )"""
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) =
        db.execSQL("")

    fun insertVendor(vendor: Vendor): Long =
        writableDatabase.insert("vendors", null, ContentValues().apply {
            put("name", vendor.name)
            put("phone", vendor.phone)
            put("category", vendor.category)
            put("product", vendor.product)
            put("price_paise", vendor.pricePaise)
            put("opening_balance_paise", vendor.openingBalancePaise)
            put("is_active", if (vendor.isActive) 1 else 0)
        })

    fun updateVendor(vendor: Vendor) {
        writableDatabase.update(
            "vendors",
            ContentValues().apply {
                put("name", vendor.name)
                put("phone", vendor.phone)
                put("category", vendor.category)
                put("product", vendor.product)
                put("price_paise", vendor.pricePaise)
                put("opening_balance_paise", vendor.openingBalancePaise)
                put("is_active", if (vendor.isActive) 1 else 0)
            },
            "id=?",
            arrayOf(vendor.id.toString())
        )
    }

    fun deleteVendor(id: Long) {
        writableDatabase.delete("vendors", "id=?", arrayOf(id.toString()))
    }

    fun getVendors(): List<Vendor> =
        mutableListOf<Vendor>().also { list ->
            readableDatabase.rawQuery(
                "SELECT * FROM vendors ORDER BY name",
                null
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    list += Vendor(
                        cursor.getLong(0),
                        cursor.getString(1),
                        cursor.getString(2),
                        cursor.getString(3),
                        cursor.getString(4),
                        cursor.getLong(5),
                        cursor.getLong(6),
                        cursor.getInt(7) == 1
                    )
                }
            }
        }

    fun insertEntry(entry: Entry): Long =
        writableDatabase.insert("entries", null, ContentValues().apply {
            put("vendor_id", entry.vendorId)
            put("product", entry.product)
            put("quantity", entry.quantity)
            put("rate_paise", entry.ratePaise)
            put("total_paise", entry.totalPaise)
            put("entry_date", entry.date)
            put("skipped", if (entry.skipped) 1 else 0)
        })

    fun deleteEntry(id: Long) {
        writableDatabase.delete("entries", "id=?", arrayOf(id.toString()))
    }

    fun getEntries(): List<Entry> =
        mutableListOf<Entry>().also { list ->
            readableDatabase.rawQuery(
                "SELECT * FROM entries ORDER BY entry_date DESC",
                null
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    list += Entry(
                        cursor.getLong(0),
                        cursor.getLong(1),
                        cursor.getString(2),
                        cursor.getDouble(3),
                        cursor.getLong(4),
                        cursor.getLong(5),
                        cursor.getString(6),
                        cursor.getInt(7) == 1
                    )
                }
            }
        }

    fun insertPayment(payment: Payment): Long =
        writableDatabase.insert("payments", null, ContentValues().apply {
            put("vendor_id", payment.vendorId)
            put("amount_paise", payment.amountPaise)
            put("payment_date", payment.date)
            put("mode", payment.mode)
        })

    fun deletePayment(id: Long) {
        writableDatabase.delete("payments", "id=?", arrayOf(id.toString()))
    }

    fun getPayments(): List<Payment> =
        mutableListOf<Payment>().also { list ->
            readableDatabase.rawQuery(
                "SELECT * FROM payments ORDER BY payment_date DESC",
                null
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    list += Payment(
                        cursor.getLong(0),
                        cursor.getLong(1),
                        cursor.getLong(2),
                        cursor.getString(3),
                        cursor.getString(4)
                    )
                }
            }
        }

    fun insertExpense(expense: Expense): Long =
        writableDatabase.insert("expenses", null, ContentValues().apply {
            put("title", expense.title)
            put("category", expense.category)
            put("amount_paise", expense.amountPaise)
            put("expense_date", expense.date)
        })

    fun deleteExpense(id: Long) {
        writableDatabase.delete("expenses", "id=?", arrayOf(id.toString()))
    }

    fun getExpenses(): List<Expense> =
        mutableListOf<Expense>().also { list ->
            readableDatabase.rawQuery(
                "SELECT * FROM expenses ORDER BY expense_date DESC",
                null
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    list += Expense(
                        cursor.getLong(0),
                        cursor.getString(1),
                        cursor.getString(2),
                        cursor.getLong(3),
                        cursor.getString(4)
                    )
                }
            }
        }

    fun insertReminder(reminder: Reminder): Long =
        writableDatabase.insert("reminders", null, ContentValues().apply {
            put("title", reminder.title)
            put("due_date", reminder.dueDate)
            put("completed", if (reminder.completed) 1 else 0)
        })

    fun toggleReminder(id: Long) {
        val cursor = readableDatabase.rawQuery(
            "SELECT completed FROM reminders WHERE id=?",
            arrayOf(id.toString())
        )
        val completed = if (cursor.moveToFirst()) cursor.getInt(0) == 1 else false
        cursor.close()
        writableDatabase.update(
            "reminders",
            ContentValues().apply { put("completed", if (!completed) 1 else 0) },
            "id=?",
            arrayOf(id.toString())
        )
    }

    fun getReminders(): List<Reminder> =
        mutableListOf<Reminder>().also { list ->
            readableDatabase.rawQuery(
                "SELECT * FROM reminders ORDER BY due_date",
                null
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    list += Reminder(
                        cursor.getLong(0),
                        cursor.getString(1),
                        cursor.getString(2),
                        cursor.getInt(3) == 1
                    )
                }
            }
        }
    }
