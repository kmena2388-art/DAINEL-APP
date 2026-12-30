package com.dainel.apps

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import org.json.JSONArray
import org.json.JSONObject
import android.text.Editable
import android.text.TextWatcher
import java.security.SecureRandom
import java.util.Base64
import java.security.MessageDigest
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

private data class AppItem(
    val packageName: String,
    val label: String,
    val icon: android.graphics.drawable.Drawable
)

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("dainel-app", MODE_PRIVATE) }
    private val ink = Color.rgb(15, 19, 37)
    private val panel = Color.rgb(27, 33, 56)
    private val accent = Color.rgb(173, 151, 255)
    private var selectedFolder: String? = null
    private var pendingPhoto: Uri? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = ink
        window.navigationBarColor = ink
        if (prefs.getString("role", null) == null) showWelcome() else render()
    }

    private fun showWelcome() {
        AlertDialog.Builder(this)
            .setTitle("Are you Daniel?")
            .setMessage("Choose owner access or guest file-sharing access.")
            .setPositiveButton("Yes, I'm Daniel") { _, _ ->
                if (prefs.contains("ownerPinHash")) authenticateOwner() else setupOwnerPin()
            }
            .setNegativeButton("Guest") { _, _ -> requestGuestCode() }
            .setCancelable(false)
            .show()
    }

    private fun authenticateOwner() {
        val input = EditText(this).apply {
            hint = "Owner PIN"
            inputType = 2
        }
        AlertDialog.Builder(this)
            .setTitle("Owner access")
            .setView(input)
            .setPositiveButton("Continue") { _, _ ->
                val salt = Base64.getDecoder().decode(prefs.getString("pinSalt", ""))
                val expected = prefs.getString("ownerPinHash", "") ?: ""
                if (MessageDigest.isEqual(
                        hashPin(input.text.toString(), salt).toByteArray(),
                        expected.toByteArray()
                    )
                ) {
                    prefs.edit().putString("role", "owner").apply()
                    render()
                } else {
                    toast("Incorrect owner PIN.")
                    showWelcome()
                }
            }
            .setNegativeButton("Back") { _, _ -> showWelcome() }
            .setCancelable(false)
            .show()
    }

    private fun setupOwnerPin() {
        val input = EditText(this).apply {
            hint = "Create an owner PIN (at least 6 digits)"
            inputType = 2
        }
        AlertDialog.Builder(this)
            .setTitle("Set owner PIN")
            .setView(input)
            .setPositiveButton("Continue") { _, _ ->
                val pin = input.text.toString()
                if (pin.length < 6 || !pin.all(Char::isDigit)) {
                    toast("Use at least 6 digits for the owner PIN.")
                    showWelcome()
                } else {
                    val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
                    prefs.edit()
                        .putString("pinSalt", Base64.getEncoder().encodeToString(salt))
                        .putString("ownerPinHash", hashPin(pin, salt))
                        .putString("role", "owner")
                        .apply()
                    render()
                }
            }
            .setNegativeButton("Cancel") { _, _ -> showWelcome() }
            .setCancelable(false)
            .show()
    }

    private fun requestGuestCode() {
        val input = EditText(this).apply {
            hint = "Guest code"
            inputType = 1
        }
        AlertDialog.Builder(this)
            .setTitle("Guest file sharing")
            .setMessage("Guests can choose and share files, but cannot use apps or create folders.")
            .setView(input)
            .setPositiveButton("Continue") { _, _ ->
                if (input.text.toString() == GUEST_CODE) {
                    prefs.edit().putString("role", "guest").apply()
                    render()
                } else {
                    toast("That guest code is not correct.")
                    showWelcome()
                }
            }
            .setNegativeButton("Back") { _, _ -> showWelcome() }
            .setCancelable(false)
            .show()
    }

    private fun hashPin(pin: String, salt: ByteArray): String {
        val spec = PBEKeySpec(pin.toCharArray(), salt, 120_000, 256)
        return try {
            Base64.getEncoder().encodeToString(
                SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec).encoded
            )
        } finally {
            spec.clearPassword()
        }
    }

    private fun render() {
        if (prefs.getString("role", null) == null) {
            showWelcome()
            return
        }
        val owner = isOwner()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(10))
            setBackgroundColor(ink)
        }
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(24))
        }
        scroll.addView(content)

        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            orientation = LinearLayout.HORIZONTAL
        }
        val menu = label("☰", 26, Color.WHITE).apply {
            gravity = Gravity.CENTER
            background = rounded(panel, 18)
            setOnClickListener { showFoldersMenu(this) }
        }
        header.addView(menu, LinearLayout.LayoutParams(dp(48), dp(48)))
        val title = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), 0, 0, 0)
        }
        title.addView(label("DAINEL APPS", 19, Color.WHITE, true))
        title.addView(label(if (owner) "YOUR APPS, YOUR WAY" else "GUEST FILE SHARING", 10, accent, true))
        header.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        content.addView(header)

        content.addView(label(if (owner) "Keep your phone tidy." else "Share a file.", 25, Color.WHITE, true).apply {
            setPadding(0, dp(25), 0, dp(5))
        })
        content.addView(label(
            if (owner) "Launch apps and group them into folders." else "Choose a file, then share it with another app or person.",
            14, Color.LTGRAY
        ))

        if (owner) {
            val tools = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(20), 0, dp(14))
            }
            tools.addView(action("＋  New folder") { createFolder() }, weightedParams())
            tools.addView(action("↗  Share files") { pickFiles() }, weightedParams().apply {
                leftMargin = dp(8)
            })
            content.addView(tools)
            content.addView(action("📷  Take a photo") { takePhoto() }.apply {
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(18) })
            val search = EditText(this).apply {
                hint = "Search apps"
                setSingleLine(true)
                setTextColor(Color.WHITE)
                setHintTextColor(Color.LTGRAY)
                setPadding(dp(14), 0, dp(14), 0)
                background = rounded(panel, 14)
            }
            content.addView(search, LinearLayout.LayoutParams(-1, dp(48)).apply {
                bottomMargin = dp(18)
            })
            content.addView(label(selectedFolder ?: "All apps", 19, Color.WHITE, true).apply {
                setPadding(0, dp(4), 0, dp(12))
            })
            val appGrid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            content.addView(appGrid)
            search.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    searchText = s?.toString().orEmpty()
                    addAppGrid(appGrid)
                }
                override fun afterTextChanged(s: Editable?) = Unit
            })
            addAppGrid(appGrid)
        } else {
            content.addView(action("Choose files to share") { pickFiles() }.apply {
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(-1, dp(54)).apply { topMargin = dp(24) })
            content.addView(label("Your guest access is limited to Android's share menu.", 13, Color.LTGRAY).apply {
                setPadding(0, dp(12), 0, 0)
            })
        }

        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun addAppGrid(parent: LinearLayout) {
        parent.removeAllViews()
        val appAssignments = assignments()
        val apps = getLaunchableApps().filter { app ->
            app.label.contains(searchText, ignoreCase = true) &&
                (selectedFolder == null || appAssignments[app.packageName] == selectedFolder)
        }
        if (apps.isEmpty()) {
            parent.addView(label(
                if (selectedFolder == null) "No apps found." else "This folder is empty. Long-press an app to add it.",
                14, Color.LTGRAY
            ).apply { setPadding(0, dp(10), 0, dp(20)) })
            return
        }
        val columns = 3
        apps.chunked(columns).forEach { rowApps ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.TOP
            }
            rowApps.forEach { app ->
                val tile = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(dp(4), dp(10), dp(4), dp(10))
                    background = rounded(panel, 20)
                    setOnClickListener { launchApp(app.packageName) }
                    setOnLongClickListener {
                        showFolderPicker(app)
                        true
                    }
                }
                tile.addView(ImageView(this).apply {
                    setImageDrawable(app.icon)
                    contentDescription = app.label
                }, LinearLayout.LayoutParams(dp(38), dp(38)))
                tile.addView(label(app.label, 12, Color.WHITE).apply {
                    gravity = Gravity.CENTER
                    maxLines = 2
                    setPadding(0, dp(7), 0, 0)
                }, LinearLayout.LayoutParams(-1, -2))
                row.addView(tile, LinearLayout.LayoutParams(0, dp(104), 1f).apply {
                    setMargins(dp(4), dp(4), dp(4), dp(4))
                })
            }
            repeat(columns - rowApps.size) {
                row.addView(View(this), LinearLayout.LayoutParams(0, dp(104), 1f))
            }
            parent.addView(row)
        }
    }

    private var searchText = ""

    private fun getLaunchableApps(): List<AppItem> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved: List<ResolveInfo> = packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        return resolved.mapNotNull { info ->
            val activity = info.activityInfo ?: return@mapNotNull null
            if (activity.packageName == packageName) return@mapNotNull null
            AppItem(
                activity.packageName,
                info.loadLabel(packageManager)?.toString() ?: activity.packageName,
                info.loadIcon(packageManager)
            )
        }.distinctBy { it.packageName }.sortedBy { it.label.lowercase() }
    }

    private fun showFoldersMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        popup.menu.add("All apps").setOnMenuItemClickListener {
            selectedFolder = null
            render()
            true
        }
        if (isOwner()) {
            folders().forEach { folder ->
                popup.menu.add(folder).setOnMenuItemClickListener {
                    selectedFolder = folder
                    render()
                    true
                }
            }
            popup.menu.add("Share files…").setOnMenuItemClickListener {
                pickFiles()
                true
            }
            popup.menu.add("Switch user").setOnMenuItemClickListener {
                prefs.edit().remove("role").apply()
                showWelcome()
                true
            }
        } else {
            popup.menu.add("Choose files to share").setOnMenuItemClickListener {
                pickFiles()
                true
            }
            popup.menu.add("Switch user").setOnMenuItemClickListener {
                prefs.edit().remove("role").apply()
                showWelcome()
                true
            }
        }
        popup.show()
    }

    private fun createFolder() {
        if (!isOwner()) {
            toast("Only owner mode can create folders.")
            return
        }
        val input = EditText(this).apply { hint = "Folder name" }
        AlertDialog.Builder(this)
            .setTitle("Create a folder")
            .setView(input)
            .setPositiveButton("Create") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isBlank()) {
                    toast("Enter a folder name.")
                } else if (folders().any { it.equals(name, true) }) {
                    toast("A folder with that name already exists.")
                } else {
                    val updated = folders().apply { add(name) }
                    prefs.edit().putString("folders", JSONArray(updated).toString()).apply()
                    selectedFolder = name
                    render()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showFolderPicker(app: AppItem) {
        if (!isOwner()) return
        val available = folders()
        if (available.isEmpty()) {
            toast("Create a folder first.")
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Add ${app.label} to a folder")
            .setItems((listOf("All apps") + available).toTypedArray()) { _, index ->
                val map = assignments()
                if (index == 0) map.remove(app.packageName)
                else map[app.packageName] = available[index - 1]
                prefs.edit().putString("assignments", JSONObject(map).toString()).apply()
                render()
            }
            .show()
    }

    private fun launchApp(packageName: String) {
        packageManager.getLaunchIntentForPackage(packageName)?.let { startActivity(it) }
            ?: toast("This app cannot be launched.")
    }

    private fun pickFiles() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            type = "*/*"
            addCategory(Intent.CATEGORY_OPENABLE)
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        try {
            startActivityForResult(intent, REQUEST_PICK_FILES)
        } catch (error: android.content.ActivityNotFoundException) {
            toast("No file picker is available on this phone.")
        }
    }

    private fun shareFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = contentResolver.getType(uris[0]) ?: "*/*"
                putExtra(Intent.EXTRA_STREAM, uris[0])
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            }
        }
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intent.clipData = android.content.ClipData.newUri(contentResolver, "Shared files", uris.first()).also { clip ->
            uris.drop(1).forEach { clip.addItem(android.content.ClipData.Item(it)) }
        }
        startActivity(Intent.createChooser(intent, "Share with"))
    }

    private fun takePhoto() {
        val values = android.content.ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "Dainel-${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        }
        val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        if (uri == null) {
            toast("Could not create a photo file.")
            return
        }
        val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
            putExtra(MediaStore.EXTRA_OUTPUT, uri)
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            pendingPhoto = uri
            startActivityForResult(intent, REQUEST_TAKE_PHOTO)
        } catch (error: android.content.ActivityNotFoundException) {
            contentResolver.delete(uri, null, null)
            pendingPhoto = null
            toast("No camera app is available on this phone.")
        }
    }

    @Deprecated("Use the activity result API when adding AndroidX dependencies.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) {
            if (requestCode == REQUEST_TAKE_PHOTO) pendingPhoto?.let { contentResolver.delete(it, null, null) }
            pendingPhoto = null
            return
        }
        when (requestCode) {
            REQUEST_PICK_FILES -> {
                val uris = mutableListOf<Uri>()
                data?.data?.let(uris::add)
                data?.clipData?.let { clip -> (0 until clip.itemCount).forEach { uris.add(clip.getItemAt(it).uri) } }
                shareFiles(uris.distinct())
            }
            REQUEST_TAKE_PHOTO -> {
                pendingPhoto?.let { shareFiles(listOf(it)) }
                pendingPhoto = null
                toast("Photo saved. Choose where to share it.")
            }
        }
    }

    private fun isOwner(): Boolean = prefs.getString("role", null) == "owner"

    private fun folders(): MutableList<String> {
        val stored = prefs.getString("folders", "[]") ?: "[]"
        return runCatching {
            val json = JSONArray(stored)
            MutableList(json.length()) { json.getString(it) }
        }.getOrDefault(mutableListOf())
    }

    private fun assignments(): MutableMap<String, String> {
        val stored = prefs.getString("assignments", "{}") ?: "{}"
        return runCatching {
            val json = JSONObject(stored)
            json.keys().asSequence().associateWith { json.getString(it) }.toMutableMap()
        }.getOrDefault(mutableMapOf())
    }

    private fun action(text: String, onClick: () -> Unit) = label(text, 14, Color.WHITE, true).apply {
        gravity = Gravity.CENTER
        background = rounded(panel, 16)
        setOnClickListener { onClick() }
    }

    private fun label(text: String, size: Int, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            this.text = text
            textSize = size.toFloat()
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun weightedParams() = LinearLayout.LayoutParams(0, dp(48), 1f)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    companion object {
        private const val REQUEST_PICK_FILES = 10
        private const val REQUEST_TAKE_PHOTO = 11
        private const val GUEST_CODE = "dodo49"
    }
}
