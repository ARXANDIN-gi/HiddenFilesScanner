package com.example.hiddenfiles

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.text.format.Formatter
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.util.PriorityQueue

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var out: TextView
    @Volatile private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(32, 64, 32, 32)

        val title = TextView(this)
        title.text = "Проверка файлов"
        title.textSize = 24f
        root.addView(title)

        val b1 = Button(this)
        b1.text = "Скрытые файлы"
        b1.setOnClickListener { scan(true) }
        root.addView(b1)

        val b2 = Button(this)
        b2.text = "Самые большие файлы"
        b2.setOnClickListener { scan(false) }
        root.addView(b2)

        status = TextView(this)
        status.text = "Выбери проверку"
        root.addView(status)

        out = TextView(this)
        out.setTextIsSelectable(true)
        val sv = ScrollView(this)
        sv.addView(out)
        root.addView(sv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    private fun hasAccess(): Boolean =
        if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    private fun requestAccess() {
        if (Build.VERSION.SDK_INT >= 30) {
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:$packageName")
                )
            )
        } else {
            requestPermissions(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE), 1)
        }
    }

    private fun scan(hidden: Boolean) {
        if (!hasAccess()) {
            Toast.makeText(this, "Разреши доступ к файлам и нажми кнопку ещё раз", Toast.LENGTH_LONG).show()
            requestAccess()
            return
        }
        if (busy) return
        busy = true
        status.text = "Идёт проверка…"
        out.text = ""
        Thread {
            val text = try {
                if (hidden) findHidden() else findLargest()
            } catch (e: Exception) {
                "Ошибка: ${e.message}"
            }
            runOnUiThread {
                out.text = text
                status.text = "Готово"
                busy = false
            }
        }.start()
    }

    private fun walk(onItem: (File) -> Boolean) {
        val stack = ArrayDeque<Pair<File, Int>>()
        stack.add(Pair(Environment.getExternalStorageDirectory(), 0))
        while (stack.isNotEmpty()) {
            val (dir, depth) = stack.removeLast()
            val list = dir.listFiles() ?: continue
            for (f in list) {
                val descend = onItem(f)
                if (descend && f.isDirectory && depth < 30) {
                    stack.add(Pair(f, depth + 1))
                }
            }
        }
    }

    private fun findHidden(): String {
        val sb = StringBuilder()
        var n = 0
        walk { f ->
            if (f.name.startsWith(".")) {
                n++
                if (n <= 1000) {
                    sb.append(if (f.isDirectory) "📁 " else "📄 ").append(f.path)
                    if (f.isFile) {
                        sb.append("  (").append(Formatter.formatFileSize(this, f.length())).append(")")
                    }
                    sb.append("\n\n")
                }
                false
            } else {
                true
            }
        }
        return "Найдено скрытых: $n\n\n" + sb
    }

    private fun findLargest(): String {
        val q = PriorityQueue<Pair<Long, String>>(11, compareBy<Pair<Long, String>> { it.first })
        walk { f ->
            if (f.isFile) {
                q.add(Pair(f.length(), f.path))
                if (q.size > 50) q.poll()
            }
            true
        }
        val sb = StringBuilder("Самые большие файлы:\n\n")
        for (p in q.sortedByDescending { it.first }) {
            sb.append(Formatter.formatFileSize(this, p.first)).append("  ").append(p.second).append("\n\n")
        }
        return sb.toString()
    }
}
