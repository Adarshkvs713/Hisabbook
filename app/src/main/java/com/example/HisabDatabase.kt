```kotlin
package com.example

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

// ============================================================================
// FORMATTING & DECIMAL-SAFE CURRENCY HELPERS (IST / INR)
// ============================================================================

object HisabFormat {
    private val istZone: TimeZone = TimeZone.getTimeZone("Asia/Kolkata")
    private val indiaLocale: Locale = Locale("en", "IN")

    fun todayIso(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = istZone }
        return sdf.format(Date())
    }

    fun currentYearMonth(): String = todayIso().substring(0, 7)

    fun formatDateDisplay(isoDate: String): String {
        return try {
            val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = istZone }
            val formatter = SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH).apply { timeZone = istZone }
            val date = parser.parse(isoDate) ?: return isoDate
            formatter.format(date)
        } catch (_: Exception) {
            isoDate
        }
    }

    fun formatMonthDisplay(yearMonth: String): String {
        return try {
            val parser = SimpleDateFormat("yyyy-MM", Locale.US).apply { timeZone = istZone }
            val formatter = SimpleDateFormat("MMMM yyyy", Locale.ENGLISH).apply { timeZone = istZone }
            val date = parser.parse(yearMonth) ?: return yearMonth
            formatter.format(date)
        } catch (_: Exception) {
            yearMonth
        }
    }

    fun shiftMonth(yearMonth: String, deltaMonths: Int): String {
        return try {
            val parser = SimpleDateFormat("yyyy-MM", Locale.US).apply { timeZone = istZone }
            val cal = Calendar.getInstance(istZone)
            cal.time = parser.parse(yearMonth) ?: Date()
            cal.add(Calendar.MONTH, deltaMonths)
            parser.format(cal.time)
        } catch (_: Exception) {
            currentYearMonth()
        }
    }

    fun daysInMonth(yearMonth: String): Int {
        return try {
            val parser = SimpleDateFormat("yyyy-MM", Locale.US).apply { timeZone = istZone }
            val cal = Calendar.getInstance(istZone)
            cal.time = parser.parse(yearMonth) ?: Date()
            cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        } catch (_: Exception) {
            30
        }
    }

    fun firstDayOfWeekOffset(yearMonth: String): Int {
        return try {
            val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = istZone }
            val cal = Calendar.getInstance(istZone)
            cal.time = parser.parse("$yearMonth-01") ?: Date()
            cal.get(Calendar.DAY_OF_WEEK) - 1 // 0 = Sun
        } catch (_: Exception) {
            0
        }
    }

    fun rupeesToPaise(input: String): Long? {
        val cleaned = input.trim().replace(",", "")
        if (cleaned.isEmpty()) return null
        return try {
            BigDecimal(cleaned)
                .multiply(BigDecimal(100))
                .setScale(0, RoundingMode.HALF_UP)
                .toLong()
        } catch (_: Exception) {
            null
        }
    }

    fun calculateAmountPaise(quantity: Double, ratePaise: Long): Long {
        return BigDecimal.valueOf(quantity)
            .multiply(BigDecimal.valueOf(ratePaise))
            .setScale(0, RoundingMode.HALF_UP)
            .toLong()
    }

    fun formatMoney(paise: Long, symbol: String = "₹"): String {
        val negative = paise < 0
        val absPaise = kotlin.math.abs(paise)
        val rupees = absPaise / 100.0
        val nf = NumberFormat.getNumberInstance(indiaLocale).apply {
            minimumFractionDigits = if (absPaise % 100L == 0L) 0 else 2
            maximumFractionDigits = 2
        }
        val sign = if (negative) "-" else ""
        return "$sign$symbol${nf.format(rupees)}"
    }

    fun formatQty(qty: Double): String {
        return if (qty % 1.0 == 0.0) qty.toLong().toString() else String.format(Locale.US, "%.2f", qty).trimEnd('0').trimEnd('.')
    }
}

// ============================================================================
// DOMAIN MODELS (RELATIONAL ENTITIES)
// ============================================================================

data class Vendor(
    val id: Long = 0,
    val name: String,
    val phone: String = "",
    val category: String = "Milkman",
    val defaultProduct: String = "Milk",
    val unit: String = "litre",
    val defaultPricePaise: Long = 6000L,
    val billingFrequency: String = "Monthly",
    val billingCycle: String = "1st - End of Month",
    val paymentMethod: String = "UPI",
    val notes: String = "",
    val openingBalancePaise: Long = 0L,
    val isActive: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

data class VendorProduct(
    val id: Long = 0,
    val vendorId: Long,
    val productName: String,
    val unit: String = "unit",
    val pricePaise: Long
)

data class DailyEntry(
    val id: Long = 0,
    val vendorId: Long,
    val productName: String,
    val unit: String = "litre",
    val quantity: Double,
    val ratePaise: Long,           // Snapshot of price at entry time (preserves historical rate!)
    val additionalChargePaise: Long = 0L,
    val discountPaise: Long = 0L,
    val totalPaise: Long,          // (quantity * ratePaise) + additionalCharge - discount
    val entryDate: String,         // yyyy-MM-dd (IST)
    val isSkipped: Boolean = false,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

data class Payment(
    val id: Long = 0,
    val vendorId: Long,
    val amountPaise: Long,
    val paymentDate: String,       // yyyy-MM-dd (IST)
    val paymentMode: String = "UPI", // Cash, UPI, Bank Transfer, Other
    val paymentType: String = "Partial", // Full, Partial, Advance
    val billingMonth: String,      // yyyy-MM
    val referenceNumber: String = "",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

data class BillingPeriodRecord(
    val id: Long = 0,
    val vendorId: Long,
    val yearMonth: String,         // yyyy-MM
    val isClosed: Boolean = false,
    val closedAt: Long = 0L
)

data class MonthlyBillSummary(
    val vendor: Vendor,
    val yearMonth: String,
    val openingBalancePaise: Long,
    val purchasesPaise: Long,
    val additionalChargesPaise: Long,
    val discountsPaise: Long,
    val totalBillPaise: Long,
    val paymentsReceivedPaise: Long,
    val closingBalancePaise: Long,
    val entryCount: Int,
    val skippedCount: Int,
    val isClosed: Boolean
)

data class Expense(
    val id: Long = 0,
    val title: String,
    val category: String,
    val amountPaise: Long,
    val expenseDate: String,       // yyyy-MM-dd
    val isRecurring: Boolean = false,
    val paymentMode: String = "UPI",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

data class Reminder(
    val id: Long = 0,
    val title: String,
    val vendorId: Long? = null,
    val dueDate: String,           // yyyy-MM-dd
    val amountPaise: Long = 0L,
    val isCompleted: Boolean = false
)

data class UserSettings(
    val userName: String = "Family Ledger",
    val currencySymbol: String = "₹",
    val themeMode: String = "System", // System, Light, Dark
    val language: String = "English",
    val notificationsEnabled: Boolean = false,
    val defaultBillingCycle: String = "1st - End of Month"
)

// ============================================================================
// RELATIONAL SQLITE DATABASE HELPER (ZERO KSP/ANNOTATION DEPENDENCIES)
// ============================================================================

class HisabDatabase(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    companion object {
        private const val DB_NAME = "hisabbook.db"
        private const val DB_VERSION = 1

        val DEFAULT_EXPENSE_CATEGORIES = listOf(
            "Groceries", "Food", "Transportation", "Education",
            "Electricity", "Shopping", "Healthcare", "Household",
            "Entertainment", "Other"
        )

        val DEFAULT_VENDOR_CATEGORIES = listOf(
            "Milkman", "Newspaper", "Grocery Shop", "Vegetable Vendor",
            "Internet Provider", "Electricity Provider", "Maid / Help", "Other Service"
        )
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE vendors (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                phone TEXT DEFAULT '',
                category TEXT NOT NULL,
                default_product TEXT NOT NULL,
                unit TEXT DEFAULT 'litre',
                default_price_paise INTEGER NOT NULL,
                billing_frequency TEXT DEFAULT 'Monthly',
                billing_cycle TEXT DEFAULT '1st - End of Month',
                payment_method TEXT DEFAULT 'UPI',
                notes TEXT DEFAULT '',
                opening_balance_paise INTEGER DEFAULT 0,
                is_active INTEGER DEFAULT 1,
                created_at INTEGER NOT NULL
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE vendor_products (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                vendor_id INTEGER NOT NULL,
                product_name TEXT NOT NULL,
                unit TEXT DEFAULT 'unit',
                price_paise INTEGER NOT NULL,
                FOREIGN KEY(vendor_id) REFERENCES vendors(id) ON DELETE CASCADE
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE daily_entries (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                vendor_id INTEGER NOT NULL,
                product_name TEXT NOT NULL,
                unit TEXT DEFAULT 'litre',
                quantity REAL NOT NULL,
                rate_paise INTEGER NOT NULL,
                additional_charge_paise INTEGER DEFAULT 0,
                discount_paise INTEGER DEFAULT 0,
                total_paise INTEGER NOT NULL,
                entry_date TEXT NOT NULL,
                is_skipped INTEGER DEFAULT 0,
                notes TEXT DEFAULT '',
                created_at INTEGER NOT NULL,
                FOREIGN KEY(vendor_id) REFERENCES vendors(id) ON DELETE CASCADE
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE payments (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                vendor_id INTEGER NOT NULL,
                amount_paise INTEGER NOT NULL,
                payment_date TEXT NOT NULL,
                payment_mode TEXT NOT NULL,
                payment_type TEXT NOT NULL,
                billing_month TEXT NOT NULL,
                reference_number TEXT DEFAULT '',
                notes TEXT DEFAULT '',
                created_at INTEGER NOT NULL,
                FOREIGN KEY(vendor_id) REFERENCES vendors(id) ON DELETE CASCADE
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE billing_periods (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                vendor_id INTEGER NOT NULL,
                year_month TEXT NOT NULL,
                is_closed INTEGER DEFAULT 0,
                closed_at INTEGER DEFAULT 0,
                UNIQUE(vendor_id, year_month),
                FOREIGN KEY(vendor_id) REFERENCES vendors(id) ON DELETE CASCADE
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE expenses (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                category TEXT NOT NULL,
                amount_paise INTEGER NOT NULL,
                expense_date TEXT NOT NULL,
                is_recurring INTEGER DEFAULT 0,
                payment_mode TEXT DEFAULT 'UPI',
                notes TEXT DEFAULT '',
                created_at INTEGER NOT NULL
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE categories (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL UNIQUE
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE reminders (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                vendor_id INTEGER,
                due_date TEXT NOT NULL,
                amount_paise INTEGER DEFAULT 0,
                is_completed INTEGER DEFAULT 0
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE user_settings (
                id INTEGER PRIMARY KEY CHECK (id = 1),
                user_name TEXT DEFAULT 'Family Ledger',
                currency_symbol TEXT DEFAULT '₹',
                theme_mode TEXT DEFAULT 'System',
                language TEXT DEFAULT 'English',
                notifications_enabled INTEGER DEFAULT 0,
                default_billing_cycle TEXT DEFAULT '1st - End of Month'
            )
        """.trimIndent())

        // Seed default settings and expense categories
        val settingsCv = ContentValues().apply {
            put("id", 1)
            put("user_name", "Family Ledger")
            put("currency_symbol", "₹")
            put("theme_mode", "System")
            put("language", "English")
            put("notifications_enabled", 0)
            put("default_billing_cycle", "1st - End of Month")
        }
        db.insert("user_settings", null, settingsCv)

        DEFAULT_EXPENSE_CATEGORIES.forEach { cat ->
            val cv = ContentValues().apply { put("name", cat) }
            db.insertWithOnConflict("categories", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
        }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Future migrations handled safely here
    }

    // ========================================================================
    // VENDORS & PRODUCTS CRUD
    // ========================================================================

    fun insertVendor(vendor: Vendor): Long {
        val db = writableDatabase
        val cv = ContentValues().apply {
            put("name", vendor.name.trim())
            put("phone", vendor.phone.trim())
            put("category", vendor.category)
            put("default_product", vendor.defaultProduct.trim())
            put("unit", vendor.unit.trim().ifEmpty { "unit" })
            put("default_price_paise", vendor.defaultPricePaise)
            put("billing_frequency", vendor.billingFrequency)
            put("billing_cycle", vendor.billingCycle)
            put("payment_method", vendor.paymentMethod)
            put("notes", vendor.notes.trim())
            put("opening_balance_paise", vendor.openingBalancePaise)
            put("is_active", if (vendor.isActive) 1 else 0)
            put("created_at", vendor.createdAt)
        }
        return db.insert("vendors", null, cv)
    }

    fun updateVendor(vendor: Vendor) {
        val db = writableDatabase
        val cv = ContentValues().apply {
            put("name", vendor.name.trim())
            put("phone", vendor.phone.trim())
            put("category", vendor.category)
            put("default_product", vendor.defaultProduct.trim())
            put("unit", vendor.unit.trim().ifEmpty { "unit" })
            put("default_price_paise", vendor.defaultPricePaise)
            put("billing_frequency", vendor.billingFrequency)
            put("billing_cycle", vendor.billingCycle)
            put("payment_method", vendor.paymentMethod)
            put("notes", vendor.notes.trim())
            put("opening_balance_paise", vendor.openingBalancePaise)
            put("is_active", if (vendor.isActive) 1 else 0)
        }
        db.update("vendors", cv, "id = ?", arrayOf(vendor.id.toString()))
    }

    fun deleteVendor(vendorId: Long) {
        writableDatabase.delete("vendors", "id = ?", arrayOf(vendorId.toString()))
    }

    fun getAllVendors(): List<Vendor> {
        val list = mutableListOf<Vendor>()
        val cursor = readableDatabase.rawQuery("SELECT * FROM vendors ORDER BY is_active DESC, name ASC", null)
        cursor.use {
            while (it.moveToNext()) {
                list.add(
                    Vendor(
                        id = it.getLong(it.getColumnIndexOrThrow("id")),
                        name = it.getString(it.getColumnIndexOrThrow("name")),
                        phone = it.getString(it.getColumnIndexOrThrow("phone")),
                        category = it.getString(it.getColumnIndexOrThrow("category")),
                        defaultProduct = it.getString(it.getColumnIndexOrThrow("default_product")),
                        unit = it.getString(it.getColumnIndexOrThrow("unit")),
                        defaultPricePaise = it.getLong(it.getColumnIndexOrThrow("default_price_paise")),
                        billingFrequency = it.getString(it.getColumnIndexOrThrow("billing_frequency")),
                        billingCycle = it.getString(it.getColumnIndexOrThrow("billing_cycle")),
                        paymentMethod = it.getString(it.getColumnIndexOrThrow("payment_method")),
                        notes = it.getString(it.getColumnIndexOrThrow("notes")),
                        openingBalancePaise = it.getLong(it.getColumnIndexOrThrow("opening_balance_paise")),
                        isActive = it.getInt(it.getColumnIndexOrThrow("is_active")) == 1,
                        createdAt = it.getLong(it.getColumnIndexOrThrow("created_at"))
                    )
                )
            }
        }
        return list
    }

    fun insertVendorProduct(product: VendorProduct): Long {
        val cv = ContentValues().apply {
            put("vendor_id", product.vendorId)
            put("product_name", product.productName.trim())
            put("unit", product.unit.trim().ifEmpty { "unit" })
            put("price_paise", product.pricePaise)
        }
        return writableDatabase.insert("vendor_products", null, cv)
    }

    fun getProductsForVendor(vendorId: Long): List<VendorProduct> {
        val list = mutableListOf<VendorProduct>()
        val cursor = readableDatabase.rawQuery(
            "SELECT * FROM vendor_products WHERE vendor_id = ? ORDER BY product_name ASC",
            arrayOf(vendorId.toString())
        )
        cursor.use {
            while (it.moveToNext()) {
                list.add(
                    VendorProduct(
                        id = it.getLong(it.getColumnIndexOrThrow("id")),
                        vendorId = it.getLong(it.getColumnIndexOrThrow("vendor_id")),
                        productName = it.getString(it.getColumnIndexOrThrow("product_name")),
                        unit = it.getString(it.getColumnIndexOrThrow("unit")),
                        pricePaise = it.getLong(it.getColumnIndexOrThrow("price_paise"))
                    )
                )
            }
        }
        return list
    }

    // ========================================================================
    // DAILY ENTRIES CRUD
    // ========================================================================

    fun insertDailyEntry(entry: DailyEntry): Long {
        val cv = ContentValues().apply {
            put("vendor_id", entry.vendorId)
            put("product_name", entry.productName.trim())
            put("unit", entry.unit)
            put("quantity", if (entry
