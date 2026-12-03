package com.cijos.gpsform

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.location.Location
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import com.google.android.gms.common.api.ResolvableApiException
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.LocationSettingsRequest
import com.google.android.gms.location.Priority
import java.util.Locale
import kotlin.math.roundToInt

class MainActivity : Activity() {

    companion object {
        const val DEFAULT_FORM_ID = "1FAIpQLSf1SuQrBaMI6SsSeTmxWNVc8adsWaunbR7MnLCNaCQFIE6I9g"
        const val DEFAULT_ENTRY = "1426948761"
        const val REQ_PERM = 1
        const val REQ_GPS_ON = 2
        const val WAIT_MS = 20_000L
        val FORMATS = listOf("comma", "commaspace", "maps", "full")
        val FORMAT_LABELS = listOf("9.931200,76.267300", "9.931200, 76.267300", "Google Maps link", "Lat, Lng (±accuracy m)")
        val GREEN = Color.parseColor("#1A5D3A")
        val RED = Color.parseColor("#B3261E")
        val AMBER = Color.parseColor("#9A6200")
        val GREY = Color.parseColor("#5A6560")
    }

    private lateinit var prefs: SharedPreferences
    private lateinit var status: TextView
    private lateinit var coords: TextView
    private lateinit var btnLocate: Button
    private lateinit var btnUse: Button
    private lateinit var btnFix: Button
    private lateinit var btnBrowser: Button
    private var lastFormUrl: String? = null
    private lateinit var web: WebView

    private val fused by lazy { LocationServices.getFusedLocationProviderClient(this) }
    private val handler = Handler(Looper.getMainLooper())
    private var best: Location? = null
    private var locating = false
    private var formShown = false
    private var wentToSettings = false
    private var fixAction: (() -> Unit)? = null

    private val formId get() = prefs.getString("formId", DEFAULT_FORM_ID)!!
    private val entry get() = prefs.getString("entry", DEFAULT_ENTRY)!!
    private val format get() = prefs.getString("format", "comma")!!
    private val accuracy get() = prefs.getInt("acc", 50)

    private val callback = object : LocationCallback() {
        override fun onLocationResult(r: LocationResult) {
            for (l in r.locations) onFix(l)
        }
    }

    // ---------------- UI ----------------
    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).roundToInt()

    private fun button(text: String, filled: Boolean) = Button(this).apply {
        this.text = text
        isAllCaps = false
        textSize = 15f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(if (filled) Color.WHITE else GREEN)
        background = GradientDrawable().apply {
            cornerRadius = dp(8).toFloat()
            if (filled) setColor(GREEN) else { setColor(Color.TRANSPARENT); setStroke(dp(1), GREEN) }
        }
        setPadding(dp(14), 0, dp(14), 0)
        layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, dp(44)).apply { marginEnd = dp(8); topMargin = dp(8) }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("cfg", Context.MODE_PRIVATE)

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.parseColor("#F3F5F4")) }

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(GREEN)
            setPadding(dp(14), dp(6), dp(8), dp(6))
        }
        bar.addView(TextView(this).apply {
            text = getString(R.string.app_name); setTextColor(Color.WHITE); textSize = 18f; setTypeface(typeface, Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        bar.addView(Button(this).apply {
            text = "⚙ Settings"; isAllCaps = false; setTextColor(Color.WHITE); setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener { showSettings() }
        })
        root.addView(bar)

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setBackgroundColor(Color.WHITE)
        }
        status = TextView(this).apply { textSize = 14f; setTextColor(GREY) }
        coords = TextView(this).apply { textSize = 18f; typeface = Typeface.MONOSPACE; setTextColor(Color.BLACK) }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        btnLocate = button("📍 Get location", true).apply { setOnClickListener { onLocateTapped() } }
        btnUse = button("Use this", false).apply { visibility = View.GONE; setOnClickListener { best?.let { useFix(it) } } }
        btnFix = button("Fix it", false).apply { visibility = View.GONE; setOnClickListener { fixAction?.invoke() } }
        btnBrowser = button("Open in browser", false).apply { visibility = View.GONE; setOnClickListener { openInBrowser() } }
        row.addView(btnLocate); row.addView(btnUse); row.addView(btnFix); row.addView(btnBrowser)
        card.addView(status); card.addView(coords); card.addView(row)
        root.addView(card)

        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            visibility = View.GONE
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean {
                    val host = req.url.host ?: return false
                    if (host == "docs.google.com") return false
                    if (host.startsWith("accounts.google.")) {
                        // Google blocks sign-in inside apps: continue in the phone's browser, same pre-filled form.
                        setStatus("This form needs a Google sign-in, which only works in the browser. Opened it in your browser with the location filled in.", AMBER)
                        openInBrowser()
                        return true
                    }
                    runCatching { startActivity(Intent(Intent.ACTION_VIEW, req.url)) }
                    return true
                }
            }
        }
        root.addView(web, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        setContentView(root)

        setStatus("Tap “Get location” to start.")
        if (hasPermission()) startFlow() else setStatus("Tap “Get location”. The phone will ask to allow location: choose “While using the app” and “Precise”.")
    }

    private fun setStatus(text: String, color: Int = GREY) { status.text = text; status.setTextColor(color) }

    private fun showFix(label: String?, action: (() -> Unit)?) {
        fixAction = action
        btnFix.text = label ?: ""
        btnFix.visibility = if (action != null) View.VISIBLE else View.GONE
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (web.visibility == View.VISIBLE && web.canGoBack()) web.goBack() else @Suppress("DEPRECATION") super.onBackPressed()
    }

    // ---------------- flow: permission -> location on -> fix ----------------
    private fun onLocateTapped() {
        if (formShown) {
            AlertDialog.Builder(this)
                .setMessage("Get a new location and start a fresh form? Answers typed in the current form will be cleared.")
                .setPositiveButton("New entry") { _, _ -> formShown = false; startFlow() }
                .setNegativeButton("Cancel", null).show()
        } else startFlow()
    }

    private fun hasPermission() =
        checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun startFlow() {
        showFix(null, null)
        if (!hasPermission()) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), REQ_PERM)
            return
        }
        checkLocationOn()
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        if (code != REQ_PERM) return
        if (hasPermission()) { checkLocationOn(); return }
        val canAskAgain = shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION)
        if (canAskAgain) {
            setStatus("Location permission is needed to fill the location in the form.", RED)
            showFix("Allow location") { startFlow() }
        } else {
            setStatus("Location permission is turned off for this app. Open App settings → Permissions → Location → “Allow only while using the app”, and turn on “Use precise location”.", RED)
            showFix("Open app settings") {
                openSettings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
            }
        }
        btnLocate.text = "📍 Try again"
    }

    private fun locationRequest() =
        LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000L).setMinUpdateIntervalMillis(500L).build()

    // Shows Google's "Turn on device location" dialog when GPS is off.
    private fun checkLocationOn() {
        setStatus("Checking that location is turned on…")
        LocationServices.getSettingsClient(this)
            .checkLocationSettings(LocationSettingsRequest.Builder().addLocationRequest(locationRequest()).setAlwaysShow(true).build())
            .addOnSuccessListener { startUpdates() }
            .addOnFailureListener { e ->
                if (e is ResolvableApiException) {
                    runCatching { e.startResolutionForResult(this, REQ_GPS_ON) }.onFailure { locationOffHelp() }
                } else locationOffHelp()
            }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_GPS_ON) {
            if (resultCode == RESULT_OK) startUpdates() else locationOffHelp()
        }
    }

    private fun locationOffHelp() {
        setStatus("Phone location is off. Turn it on to get the coordinates.", RED)
        btnLocate.text = "📍 Try again"
        showFix("Turn on location") { openSettings(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
    }

    override fun onResume() {
        super.onResume()
        // Coming back from Settings: carry on if the user fixed things there.
        if (wentToSettings) {
            wentToSettings = false
            if (!locating && !formShown && hasPermission()) startFlow()
        }
    }

    private fun openSettings(i: Intent) {
        wentToSettings = true
        runCatching { startActivity(i) }.onFailure { wentToSettings = false }
    }

    @SuppressLint("MissingPermission")
    private fun startUpdates() {
        stopUpdates()
        best = null
        locating = true
        btnUse.visibility = View.GONE
        btnLocate.isEnabled = false
        btnLocate.text = "📍 Locating…"
        coords.text = ""
        setStatus("Waiting for GPS (need ±$accuracy m)…")
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            setStatus("Only approximate location is allowed. For an exact location allow “Precise” in App settings → Permissions → Location.", AMBER)
            showFix("Open app settings") {
                openSettings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
            }
        }
        fused.requestLocationUpdates(locationRequest(), callback, Looper.getMainLooper())
        handler.postDelayed({
            if (locating && best != null) {
                setStatus("Accuracy is ±${best!!.accuracy.roundToInt()} m so far. Use it, or keep waiting (moving into the open helps).", AMBER)
                btnUse.visibility = View.VISIBLE
            } else if (locating) setStatus("Still waiting for GPS. Move near a window or outside.", AMBER)
        }, WAIT_MS)
    }

    private fun stopUpdates() {
        locating = false
        handler.removeCallbacksAndMessages(null)
        fused.removeLocationUpdates(callback)
    }

    private fun onFix(l: Location) {
        if (!locating) return
        if (best == null || l.accuracy <= best!!.accuracy) best = l
        val b = best!!
        coords.text = String.format(Locale.US, "%.6f, %.6f  ±%d m", b.latitude, b.longitude, b.accuracy.roundToInt())
        if (b.accuracy <= accuracy) useFix(b)
        else if (btnUse.visibility != View.VISIBLE) setStatus("Improving accuracy… ±${b.accuracy.roundToInt()} m (need ±$accuracy m)")
    }

    private fun formatLoc(l: Location): String {
        val lat = String.format(Locale.US, "%.6f", l.latitude)
        val lng = String.format(Locale.US, "%.6f", l.longitude)
        return when (format) {
            "commaspace" -> "$lat, $lng"
            "maps" -> "https://maps.google.com/?q=$lat,$lng"
            "full" -> "$lat, $lng (±${l.accuracy.roundToInt()} m)"
            else -> "$lat,$lng"
        }
    }

    private fun formUrl(value: String?): String {
        val b = Uri.parse("https://docs.google.com/forms/d/e/$formId/viewform").buildUpon().appendQueryParameter("usp", "pp_url")
        if (value != null) b.appendQueryParameter("entry.$entry", value)
        return b.build().toString()
    }

    private fun useFix(l: Location) {
        stopUpdates()
        showFix(null, null)
        btnUse.visibility = View.GONE
        btnLocate.isEnabled = true
        btnLocate.text = "🔄 New entry"
        setStatus("Location added to the form (±${l.accuracy.roundToInt()} m).", GREEN)
        web.visibility = View.VISIBLE
        web.clearHistory()
        lastFormUrl = formUrl(formatLoc(l))
        btnBrowser.visibility = View.VISIBLE
        web.loadUrl(lastFormUrl!!)
        formShown = true
    }

    private fun openInBrowser() {
        val u = lastFormUrl ?: return
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u))) }
    }

    override fun onDestroy() { stopUpdates(); web.destroy(); super.onDestroy() }

    // ---------------- settings ----------------
    /** Form id + location entry from a (pre-filled) Google Forms link; the entry is the one set to "X". */
    private fun parseLink(text: String): Pair<String, String?>? {
        val id = Regex("forms/d/e/([\\w-]+)").find(text)?.groupValues?.get(1) ?: return null
        val entries = runCatching {
            val u = Uri.parse(text.trim())
            u.queryParameterNames.filter { it.matches(Regex("entry\\.\\d+")) }.map { it to (u.getQueryParameter(it) ?: "") }
        }.getOrDefault(emptyList())
        val pick = entries.firstOrNull { it.second.trim().equals("x", true) } ?: entries.singleOrNull()
        return id to pick?.first?.removePrefix("entry.")
    }

    private fun showSettings() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        fun label(t: String) = TextView(this).apply { text = t; setTypeface(typeface, Typeface.BOLD); setPadding(0, dp(10), 0, 0) }
        val link = EditText(this).apply { hint = "Paste Google Form pre-filled link"; inputType = InputType.TYPE_TEXT_VARIATION_URI; minLines = 2 }
        val help = TextView(this).apply {
            textSize = 12f; setTextColor(GREY)
            text = "In Google Forms: ⋮ → Get pre-filled link → type X in the location question → Get link → Copy link."
        }
        val entryBox = EditText(this).apply { setText(entry); inputType = InputType.TYPE_CLASS_NUMBER }
        val fmt = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, FORMAT_LABELS)
            setSelection(FORMATS.indexOf(format).coerceAtLeast(0))
        }
        val acc = EditText(this).apply { setText(accuracy.toString()); inputType = InputType.TYPE_CLASS_NUMBER }
        val msg = TextView(this).apply { textSize = 12f; text = "Current form: …${formId.takeLast(10)}" }
        link.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) {
                val r = parseLink(s.toString())
                when {
                    s.isNullOrBlank() -> msg.text = ""
                    r == null -> { msg.text = "Not a Google Forms link."; msg.setTextColor(RED) }
                    r.second == null -> { msg.text = "Form found, but no field marked X. Type the field ID below."; msg.setTextColor(RED) }
                    else -> { entryBox.setText(r.second); msg.text = "Found the location field entry.${r.second}."; msg.setTextColor(GREEN) }
                }
            }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        box.addView(label("Google Form link")); box.addView(link); box.addView(help)
        box.addView(label("Location field ID")); box.addView(entryBox)
        box.addView(label("Format")); box.addView(fmt)
        box.addView(label("Accept GPS within (metres)")); box.addView(acc)
        box.addView(msg)

        val dlg = AlertDialog.Builder(this)
            .setTitle("Form setup")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Save", null)
            .setNegativeButton("Cancel", null)
            .setNeutralButton("Reset", null)
            .create()
        dlg.setOnShowListener {
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val r = if (link.text.isNotBlank()) parseLink(link.text.toString()) else formId to null
                val e = entryBox.text.toString().trim().removePrefix("entry.")
                when {
                    r == null -> { msg.text = "Fix the link first."; msg.setTextColor(RED) }
                    !e.matches(Regex("\\d+")) -> { msg.text = "Location field ID must be a number."; msg.setTextColor(RED) }
                    else -> {
                        val a = (acc.text.toString().toIntOrNull() ?: 50).coerceIn(5, 1000)
                        prefs.edit().putString("formId", r.first).putString("entry", e)
                            .putString("format", FORMATS[fmt.selectedItemPosition]).putInt("acc", a).apply()
                        dlg.dismiss()
                    }
                }
            }
            dlg.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                prefs.edit().clear().apply(); dlg.dismiss()
            }
        }
        dlg.show()
    }
}
