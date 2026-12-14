package ru.zernyshko.app

import android.content.Intent
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import android.os.Bundle
import android.util.Log
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.zernyshko.app.databinding.ActivityMainBinding
import java.io.File

class MainActivity : AppCompatActivity() {

    private val TAG = "ZernyshkoMain"
    private val scope = MainScope()
    private lateinit var binding: ActivityMainBinding
    private lateinit var store: RecentFilesStore

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) {
            android.util.Log.d("ZERN_DEBUG", ">>> Picker returned null URI")
            return@registerForActivityResult
        }
        android.util.Log.d("ZERN_DEBUG", ">>> Picker returned URI: $uri")
        scope.launch {
            try {
                val (file, name) = withContext(Dispatchers.IO) { FileStore.copyToCache(this@MainActivity, uri) }
                android.util.Log.d("ZERN_DEBUG", ">>> File copied to cache: ${file.absolutePath}")
                openWithPasswordCheck(file, name)
            } catch (e: Exception) {
                android.util.Log.e("ZERN_DEBUG", ">>> pick failed", e)
            }
        }
    }

    private fun openWithPasswordCheck(file: File, name: String) {
        android.util.Log.d("ZERN_DEBUG", ">>> openWithPasswordCheck called for $name")
        scope.launch {
            val prepared = withContext(Dispatchers.IO) { PdfLoader.prepare(this@MainActivity, file) }
            android.util.Log.d("ZERN_DEBUG", ">>> prepare() returned ${if (prepared == null) "null (encrypted)" else "file ${prepared.name}"}")
            if (prepared != null) {
                store.add(prepared.absolutePath, name)
                openViewer(prepared)
                refreshList()
            } else {
                runOnUiThread { promptPassword(file, name) }
            }
        }
    }

    private fun promptPassword(file: File, name: String) {
        android.util.Log.d("ZERN_DEBUG", ">>> promptPassword triggered for $name")
        val input = android.widget.EditText(this).apply {
            hint = getString(R.string.password_hint)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        android.app.AlertDialog.Builder(this)
            .setTitle(getString(R.string.password_title))
            .setView(input)
            .setPositiveButton(getString(R.string.password_unlock)) { _, _ ->
                val pw = input.text.toString()
                scope.launch {
                    val prepared = withContext(Dispatchers.IO) { PdfLoader.prepare(this@MainActivity, file, pw) }
                    if (prepared != null) {
                        store.add(prepared.absolutePath, name)
                        openViewer(prepared)
                        refreshList()
                    } else {
                        runOnUiThread {
                            android.widget.Toast.makeText(this@MainActivity, R.string.password_wrong, android.widget.Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        store = RecentFilesStore(this)

        binding.btnImagesToPdf.setOnClickListener {
            startActivity(Intent(this, ImageToPdfActivity::class.java))
        }
        binding.btnAbout.setOnClickListener {
            startActivity(Intent(this, AboutActivity::class.java))
        }
        binding.btnMerge.setOnClickListener {
            startActivity(Intent(this, MergeActivity::class.java))
        }
        binding.btnPickPdf.setOnClickListener {
            picker.launch(arrayOf("application/pdf"))
        }

        purgeOldCache()
        handleIntentPdf(intent)
        refreshList()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntentPdf(intent)
    }

    private fun handleIntentPdf(intent: Intent?) {
        val uri = intent?.data ?: return
        if (intent.action != Intent.ACTION_VIEW) return
        scope.launch {
            try {
                val (file, name) = withContext(Dispatchers.IO) { FileStore.copyToCache(this@MainActivity, uri) }
                openWithPasswordCheck(file, name)
            } catch (e: Exception) {
                Log.e(TAG, "view intent failed", e)
            }
        }
    }

    private fun openViewer(file: File) {
        startActivity(Intent(this, ViewerActivity::class.java).putExtra(ViewerActivity.EXTRA_PATH, file.absolutePath))
    }

    private fun purgeOldCache() {
        Thread {
            try {
                val cutoff = System.currentTimeMillis() - 24L * 3600_000  // 24h
                cacheDir?.listFiles()?.forEach { f ->
                    if (f.lastModified() < cutoff) f.delete()
                }
            } catch (_: Exception) { }
        }.start()
    }

    private fun refreshList() {
        val files = store.list()
        binding.txtEmpty.visibility = if (files.isEmpty()) View.VISIBLE else View.GONE
        binding.recyclerFiles.layoutManager = LinearLayoutManager(this)
        binding.recyclerFiles.adapter = FileAdapter(files, 
            onClick = { f ->
                val file = File(f.path)
                if (file.exists()) openViewer(file)
            },
            onLongClick = { f ->
                android.app.AlertDialog.Builder(this)
                    .setTitle(f.name)
                    .setItems(arrayOf("Share", "Remove from recent", "Delete file")) { _, which ->
                        when (which) {
                            0 -> {
                                try {
                                    val uri = androidx.core.content.FileProvider.getUriForFile(
                                        this, "$packageName.fileprovider", File(f.path)
                                    )
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "application/pdf"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    startActivity(Intent.createChooser(intent, "Share PDF"))
                                } catch (e: Exception) {
                                    Log.e(TAG, "share failed", e)
                                }
                            }
                            1 -> {
                                store.remove(f.path)
                                refreshList()
                            }
                            2 -> {
                                File(f.path).delete()
                                store.remove(f.path)
                                refreshList()
                            }
                        }
                    }
                    .show()
                true
            }
        )
    }
}
