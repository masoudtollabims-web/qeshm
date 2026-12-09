package com.mtm.ai

import android.app.Activity
import android.os.Bundle
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import android.text.Editable
import android.text.TextWatcher
import java.io.BufferedReader
import java.io.InputStreamReader

private class ToolDb(ctx: Context) : SQLiteOpenHelper(ctx, "mtm_local.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE tools(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT, pn TEXT, variant TEXT, location TEXT, quantity TEXT)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}
    fun search(q: String): List<Array<String>> {
        val out = mutableListOf<Array<String>>()
        val c = readableDatabase.rawQuery("SELECT name,pn,variant,location,quantity FROM tools WHERE name LIKE ? OR pn LIKE ? OR variant LIKE ? ORDER BY name LIMIT 100",
            arrayOf("%$q%", "%$q%", "%$q%"))
        c.use { while (it.moveToNext()) out.add(Array(5) { i -> it.getString(i) ?: "" }) }
        return out
    }
    fun importCsv(rows: List<Array<String>>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            rows.forEach { r ->
                if (r.size >= 2) db.execSQL("INSERT INTO tools(name,pn,variant,location,quantity) VALUES(?,?,?,?,?)",
                    arrayOf(r[0], r[1], r.getOrElse(2){""}, r.getOrElse(3){""}, r.getOrElse(4){""}))
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    fun count(): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM tools", null).use { if (it.moveToFirst()) it.getInt(0) else 0 }
}

class MainActivity : Activity() {
    private val purple = Color.rgb(91, 62, 157)
    private val bg = Color.rgb(245, 242, 252)
    private lateinit var db: ToolDb
    private lateinit var status: TextView
    private lateinit var body: LinearLayout
    private lateinit var searchInput: EditText
    private val pickCsv = 41

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = ToolDb(this)
        renderHome()
        watchNetwork()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun text(value: String, size: Float = 15f, color: Int = Color.DKGRAY): TextView =
        TextView(this).apply { text = value; textSize = size; setTextColor(color); textDirection = View.TEXT_DIRECTION_FIRST_STRONG }
    private fun button(value: String, action: () -> Unit) = Button(this).apply {
        text = value; setTextColor(Color.WHITE); setBackgroundColor(purple); setOnClickListener { action() }
    }
    private fun base(title: String) {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg); setPadding(dp(18), dp(14), dp(18), dp(14)) }
        val header = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(18), dp(18), dp(18)); setBackgroundColor(purple) }
        header.addView(text("MTM AI", 25f, Color.WHITE))
        header.addView(text(title, 14f, Color.rgb(235,225,255)))
        status = text("در حال بررسی اتصال…", 12f, Color.WHITE)
        header.addView(status)
        root.addView(header, LinearLayout.LayoutParams(-1, -2))
        val nav = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, dp(8), 0, dp(8)) }
        nav.addView(button("دستیار") { renderHome() }, LinearLayout.LayoutParams(0, -2, 1f))
        nav.addView(button("جستجوی ابزار") { renderSearch() }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(nav)
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(8), 0, 0) }
        root.addView(body, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        refreshStatus()
    }
    private fun renderHome() {
        base("دستیار کارگاه")
        body.addView(text("سلام! MTM AI آمادهٔ آزمایش است.", 20f, purple))
        body.addView(text("این نسخه پوستهٔ آفلاین و جستجوی محلی را فراهم می‌کند. موتور زبانی آفلاین و اتصال امن به MTM Online در مرحلهٔ بعد اضافه می‌شوند.", 15f))
        val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16),dp(16),dp(16),dp(16)); setBackgroundColor(Color.WHITE) }
        card.addView(text("وضعیت داده‌های محلی", 17f, purple))
        card.addView(text("تعداد رکورد ابزار واردشده: ${db.count()}"))
        card.addView(button("وارد کردن فایل CSV ابزارها") { openCsv() })
        body.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
        body.addView(text("نکته: فایل CSV باید ستون‌های نام ابزار، PN، گونه/سایز، محل و تعداد را به همین ترتیب داشته باشد.", 12f))
    }
    private fun renderSearch() {
        base("جستجوی آفلاین ابزارها")
        searchInput = EditText(this).apply { hint = "نام ابزار، Part Number یا Variant"; textSize = 16f; singleLine = true }
        body.addView(searchInput)
        val results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(ScrollView(this).apply { addView(results) }, LinearLayout.LayoutParams(-1, 0, 1f))
        fun run(q: String) {
            results.removeAllViews()
            if (q.isBlank()) { results.addView(text("برای جستجو نام یا شماره قطعه را وارد کنید.")); return }
            val found = db.search(q)
            if (found.isEmpty()) results.addView(text("نتیجه‌ای پیدا نشد. ابتدا فایل CSV ابزارها را وارد کنید."))
            found.forEach { row ->
                val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12),dp(10),dp(12),dp(10)); setBackgroundColor(Color.WHITE) }
                card.addView(text(row[0], 17f, purple))
                card.addView(text("PN: ${row[1]}   |   Variant: ${row[2]}"))
                card.addView(text("محل: ${row[3]}   |   تعداد: ${row[4]}"))
                results.addView(card, LinearLayout.LayoutParams(-1,-2).apply { bottomMargin = dp(8) })
            }
        }
        searchInput.addTextChangedListener(object: TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { run(s?.toString() ?: "") }
            override fun afterTextChanged(s: Editable?) {}
        })
        run("")
        body.addView(button("وارد کردن CSV") { openCsv() })
    }
    private fun openCsv() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type = "text/*" }
        startActivityForResult(i, pickCsv)
    }
    @Deprecated("Deprecated in Android")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == pickCsv && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            try {
                val rows = mutableListOf<Array<String>>()
                contentResolver.openInputStream(uri)?.use { stream ->
                    BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).useLines { lines ->
                        lines.drop(1).forEach { line ->
                            val cols = line.split(",").map { it.trim().trim('"') }
                            if (cols.size >= 2) rows.add(cols.toTypedArray())
                        }
                    }
                }
                db.importCsv(rows)
                Toast.makeText(this, "${rows.size} ردیف وارد شد", Toast.LENGTH_LONG).show()
                renderHome()
            } catch (e: Exception) { Toast.makeText(this, "خطا در خواندن CSV: ${e.message}", Toast.LENGTH_LONG).show() }
        }
    }
    private fun watchNetwork() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        if (android.os.Build.VERSION.SDK_INT >= 24) cm.registerDefaultNetworkCallback(object: ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { runOnUiThread { refreshStatus() } }
            override fun onLost(network: Network) { runOnUiThread { refreshStatus() } }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { runOnUiThread { refreshStatus() } }
        })
    }
    private fun refreshStatus() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val active = cm.activeNetwork
        val caps = if (active != null) cm.getNetworkCapabilities(active) else null
        val online = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        status.text = if (online) "● آنلاین" else "● آفلاین — امکانات محلی فعال"
    }
}
