package ai.xingchi.mobile

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class ApiProfile(val name: String, val baseUrl: String, val apiKey: String)

class MainActivity : AppCompatActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS).readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS).build()
    private lateinit var prefs: android.content.SharedPreferences
    private lateinit var status: TextView
    private lateinit var profileSpinner: Spinner
    private lateinit var modelSpinner: Spinner
    private lateinit var prompt: EditText
    private lateinit var output: TextView
    private val profiles = mutableListOf<ApiProfile>()
    private val models = mutableListOf<String>()
    private val defaultBase = "https://api.xingchiapi.com/v1"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val master = MasterKey.Builder(this).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        prefs = EncryptedSharedPreferences.create(
            this, "xingchi_secure_store", master,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
        loadProfiles()
        buildUi()
        refreshModels()
    }

    private fun buildUi() {
        val scroll = ScrollView(this)
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 28)
            setBackgroundColor(0xFF0B1220.toInt())
        }
        scroll.addView(page)
        setContentView(scroll)

        fun label(text: String, size: Float = 15f) = TextView(this).apply {
            this.text = text; textSize = size; setTextColor(0xFFEAF1FA.toInt())
            setPadding(0, 12, 0, 8)
        }
        fun field(hint: String, secret: Boolean = false) = EditText(this).apply {
            this.hint = hint; setTextColor(0xFFFFFFFF.toInt()); setHintTextColor(0xFF93A4B8.toInt())
            setSingleLine(!secret); setPadding(16, 12, 16, 12)
            setBackgroundColor(0xFF172337.toInt())
            if (secret) inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        fun button(text: String, action: () -> Unit) = Button(this).apply {
            this.text = text; setOnClickListener { action() }
        }

        page.addView(label("Xingchi AI", 28f))
        page.addView(label("مساعدك الذكي • محادثات وصور وفيديو"))
        page.addView(label("مفتاح الاتصال"))
        profileSpinner = Spinner(this); page.addView(profileSpinner)
        val profileName = field("اسم المفتاح / الحساب")
        val base = field("عنوان API", false).apply { setText(defaultBase) }
        val key = field("API Key", true)
        page.addView(profileName); page.addView(base); page.addView(key)
        page.addView(button("حفظ المفتاح وإضافته") {
            val n = profileName.text.toString().trim()
            val b = base.text.toString().trim().trimEnd('/')
            val k = key.text.toString().trim()
            if (n.isBlank() || b.isBlank() || k.isBlank()) toast("أدخل الاسم والعنوان والمفتاح")
            else {
                profiles.add(ApiProfile(n, b, k)); persistProfiles(); updateProfileSpinner()
                key.setText(""); toast("تم حفظ المفتاح مشفراً")
            }
        })
        page.addView(button("فحص الاتصال / تحميل الموديلات") { refreshModels() })
        page.addView(label("الموديل"))
        modelSpinner = Spinner(this); page.addView(modelSpinner)
        page.addView(label("المحادثة"))
        prompt = field("اكتب رسالتك هنا").apply {
            minLines = 3; gravity = Gravity.TOP; setSingleLine(false)
        }
        page.addView(prompt)
        page.addView(button("إرسال المحادثة") { sendChat() })
        page.addView(label("توليد صورة"))
        page.addView(button("إنشاء صورة من الوصف") { generateMedia("images/generations") })
        page.addView(label("توليد فيديو"))
        page.addView(button("إنشاء فيديو من الوصف") { generateMedia("videos") })
        status = label("الحالة: أضف مفتاح API للبدء")
        page.addView(status)
        page.addView(label("النتيجة"))
        output = label("ستظهر النتائج هنا")
        page.addView(output)
        page.addView(button("مسح النتيجة") { output.text = "" })
        updateProfileSpinner()
    }

    private fun currentProfile(): ApiProfile? =
        profiles.getOrNull(profileSpinner.selectedItemPosition)

    private fun updateProfileSpinner() {
        if (!::profileSpinner.isInitialized) return
        profileSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            profiles.map { it.name })
    }

    private fun loadProfiles() {
        try {
            val arr = JSONArray(prefs.getString("profiles", "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                profiles.add(ApiProfile(o.getString("name"), o.getString("base"), o.getString("key")))
            }
        } catch (_: Exception) {}
    }

    private fun persistProfiles() {
        val arr = JSONArray()
        profiles.forEach { arr.put(JSONObject().put("name", it.name).put("base", it.baseUrl).put("key", it.apiKey)) }
        prefs.edit().putString("profiles", arr.toString()).apply()
    }

    private fun refreshModels() {
        val p = currentProfile() ?: run { setStatus("أضف مفتاح API أولاً"); return }
        setStatus("جارٍ الاتصال وتحميل قائمة الموديلات…")
        scope.launch {
            val result = withContext(Dispatchers.IO) { request(p, "GET", "${p.baseUrl}/models", null) }
            if (result.first in 200..299) {
                try {
                    val data = JSONObject(result.second).optJSONArray("data") ?: JSONArray()
                    models.clear()
                    for (i in 0 until data.length()) models.add(data.getJSONObject(i).optString("id"))
                    modelSpinner.adapter = ArrayAdapter(this@MainActivity,
                        android.R.layout.simple_spinner_dropdown_item, models)
                    setStatus("نجح الاتصال. الموديلات المتاحة: ${models.size}")
                    output.text = result.second
                } catch (e: Exception) { setStatus("وصل رد غير متوقع: ${e.message}"); output.text = result.second }
            } else {
                setStatus("فشل فحص الاتصال: HTTP ${result.first}")
                output.text = result.second
            }
        }
    }

    private fun sendChat() {
        val p = currentProfile() ?: run { toast("أضف مفتاح API"); return }
        val model = models.getOrNull(modelSpinner.selectedItemPosition)
            ?: run { toast("لم يتم تحميل موديل"); return }
        val text = prompt.text.toString().trim()
        if (text.isBlank()) { toast("اكتب الرسالة أولاً"); return }
        setStatus("جارٍ إرسال الطلب…")
        val body = JSONObject().put("model", model).put("input", text).toString()
        scope.launch {
            val result = withContext(Dispatchers.IO) { request(p, "POST", "${p.baseUrl}/responses", body) }
            output.text = result.second
            setStatus(if (result.first in 200..299) "اكتمل الطلب" else "تعذر الطلب: HTTP ${result.first}")
            saveHistory("chat", model, text, result.second)
        }
    }

    private fun generateMedia(path: String) {
        val p = currentProfile() ?: run { toast("أضف مفتاح API"); return }
        val model = models.getOrNull(modelSpinner.selectedItemPosition)
            ?: run { toast("اختر موديل بعد تحميل القائمة"); return }
        val text = prompt.text.toString().trim()
        if (text.isBlank()) { toast("اكتب وصفاً أولاً"); return }
        val body = JSONObject().put("model", model).put("prompt", text).toString()
        setStatus("جارٍ تجربة واجهة $path …")
        scope.launch {
            val result = withContext(Dispatchers.IO) { request(p, "POST", "${p.baseUrl}/$path", body) }
            output.text = result.second
            setStatus("استجابة $path: HTTP ${result.first}. افحص تفاصيل رد المزود.")
            saveHistory(path, model, text, result.second)
        }
    }

    private fun request(p: ApiProfile, method: String, url: String, json: String?): Pair<Int, String> {
        val builder = Request.Builder().url(url).header("Authorization", "Bearer ${p.apiKey}")
            .header("Accept", "application/json")
        if (method == "POST") builder.post((json ?: "{}").toRequestBody("application/json; charset=utf-8".toMediaType()))
        else builder.get()
        return try {
            client.newCall(builder.build()).execute().use { it.code to (it.body?.string() ?: "") }
        } catch (e: IOException) { -1 to (e.message ?: "Network error") }
    }

    private fun saveHistory(type: String, model: String, input: String, result: String) {
        val arr = JSONArray(prefs.getString("history", "[]"))
        arr.put(JSONObject().put("type", type).put("model", model).put("input", input)
            .put("result", result).put("time", System.currentTimeMillis()))
        prefs.edit().putString("history", arr.toString()).apply()
    }
    private fun setStatus(s: String) { if (::status.isInitialized) status.text = "الحالة: $s" }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}
