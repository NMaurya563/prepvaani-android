package studio.prepvaani.mobile

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.*
import okhttp3.ResponseBody
import org.json.JSONObject
import retrofit2.*
import retrofit2.http.GET

interface StudioApi {
    @GET("api/health") fun health(): Call<ResponseBody>
}

class StudioActivity : Activity() {
    private var pending: Call<ResponseBody>? = null
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContentView(R.layout.studio)
        val address = findViewById<EditText>(R.id.address)
        val status = findViewById<TextView>(R.id.status)
        val button = findViewById<Button>(R.id.openStudio)
        val deployedStudio = getString(R.string.studio_url)
        val prefs = getSharedPreferences("studio", MODE_PRIVATE)
        val debug = applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0
        address.setText(prefs.getString("origin", if (debug) "http://10.0.2.2:41731" else ""))
        if (deployedStudio.isNotEmpty()) {
            address.setText(deployedStudio)
            address.visibility = android.view.View.GONE
        }
        button.setOnClickListener {
            val url = address.text.toString().trim().trimEnd('/') + "/"
            val uri = Uri.parse(url)
            if (uri.host.isNullOrBlank() || uri.userInfo != null || uri.path != "/" || uri.query != null || uri.fragment != null ||
                !(uri.scheme == "https" || debug && uri.scheme == "http" && uri.host == "10.0.2.2")) {
                address.error = "Enter the HTTPS address of your studio"
                return@setOnClickListener
            }
            val api = runCatching { Retrofit.Builder().baseUrl(url).build().create(StudioApi::class.java) }.getOrNull()
            if (api == null) { address.error = "Invalid website address"; return@setOnClickListener }
            button.isEnabled = false
            status.text = "Connecting…"
            pending = api.health()
            pending?.enqueue(object : Callback<ResponseBody> {
                override fun onResponse(call: Call<ResponseBody>, response: Response<ResponseBody>) {
                    if (isDestroyed) return
                    button.isEnabled = true
                    val healthy = runCatching { response.body()?.use { JSONObject(it.string()).optString("status") == "ok" } }.getOrNull()
                    if (healthy != true) { status.text = "The studio API is unavailable."; return }
                    prefs.edit().putString("origin", url).apply()
                    status.text = ""
                    try { startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                    catch (e: android.content.ActivityNotFoundException) { status.text = "Install a browser to open the studio." }
                }
                override fun onFailure(call: Call<ResponseBody>, error: Throwable) {
                    if (isDestroyed || call.isCanceled) return
                    button.isEnabled = true
                    status.text = "Could not reach the studio. Check the address and connection."
                }
            })
        }
        if (deployedStudio.isNotEmpty() && state == null) button.performClick()
    }
    override fun onDestroy() { pending?.cancel(); super.onDestroy() }
}


