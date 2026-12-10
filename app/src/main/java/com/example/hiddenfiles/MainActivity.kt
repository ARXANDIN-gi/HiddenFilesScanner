package com.example.hiddenfiles

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.text.format.Formatter
import android.view.View
import android.view.ViewGroup
import android.webkit.MimeTypeMap
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.PriorityQueue

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var list: ListView
    private lateinit var adapter: ArrayAdapter<File>
    private val shown = ArrayList<File>()
    private var header = ""
    private val stack = ArrayList<Pair<String, List<File>>>()
    @Volatile private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(24, 64, 24, 16)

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
        status.setPadding(0, 16, 0, 16)
        root.addView(status)

        adapter = object : ArrayAdapter<File>(
            this@MainActivity, android.R.layout.simple_list_item_2, android.R.id.text1, shown
        ) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = super.getView(position, convertView, parent)
                val f = getItem(position)!!
                v.findViewById<TextView>(android.R.id.text1).text =
                    (if (f.isDirectory) "📁 " else "📄 ") + f.name
                v.findViewById<TextView>(android.R.id.text2).text =
                    if (f.isDirectory) f.path
                    else Formatter.formatFileSize(context, f.length()) + "  " + f.parent
                return v
            }
        }

        list = ListView(this)
        list.adapter = adapter
        list.setOnItemClickListener { _, _, pos, _ -> open(adapter.getItem(pos)!!) }
        list.setOnItemLongClickListener { _, _, pos, _ ->
            menu(adapter.getItem(pos)!!)
            true
        }
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (stack.isNotEmpty()) {
            val p = stack.removeAt(stack.size - 1)
            show(p.first, p.second.filter { it.exists() }, false)
        } else {
            super.onBackPressed()
        }
    }

    private fun show(head: String, files: List<File>, push: Boolean) {
        if (push && shown.isNotEmpty()) stack.add(Pair(header, ArrayList(shown)))
        header = head
        val copy = ArrayList(files)
        adapter.clear()
        adapter.addAll(copy)
        status.text = head
        list.setSelection(0)
    }

    private fun open(f: File) {
        if (f.isDirectory) browse(f) else openFile(f)
    }

    private fun browse(dir: File) {
        val files = (dir.listFiles() ?: emptyArray())
            .sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
        show(dir.path + if (files.isEmpty()) "  (пусто или нет доступа)" else "", files, true)
    }

    private fun uriOf(f: File): Uri = FileProvider.getUriForFile(this, "$packageName.provider", f)

    private fun mimeOf(f: File): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "*/*"

    private fun openFile(f: File) {
        try {
            val i = Intent(Intent.ACTION_VIEW)
            i.setDataAndType(uriOf(f), mimeOf(f))
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(i, "Открыть"))
        } catch (e: Exception) {
            Toast.makeText(this, "Не удалось открыть: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun shareFile(f: File) {
        try {
            val i = Intent(Intent.ACTION_SEND)
            i.type = mimeOf(f)
            i.putExtra(Intent.EXTRA_STREAM, uriOf(f))
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(i, "Поделиться"))
        } catch (e: Exception) {
            Toast.makeText(this, "Не удалось поделиться: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun menu(f: File) {
        val items = if (f.isDirectory) arrayOf("Открыть", "Свойства", "Удалить")
        else arrayOf("Открыть", "Поделиться", "Свойства", "Удалить")
        AlertDialog.Builder(this)
            .setTitle(f.name)
            .setItems(items) { _, i ->
                when (items[i]) {
                    "Открыть" -> open(f)
                    "Поделиться" -> shareFile(f)
                    "Свойства" -> props(f)
                    "Удалить" -> confirmDelete(f)
                }
            }
            .show()
    }

    private fun props(f: File) {
        val date = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(f.lastModified()))
        val size = if (f.isDirectory) "папка" else Formatter.formatFileSize(this, f.length())
        AlertDialog.Builder(this)
            .setTitle("Свойства")
            .setMessage("Путь: ${f.path}\n\nРазмер: $size\n\nИзменён: $date")
            .setPositiveButton("OK", null)
            .show()
    }

    private fun confirmDelete(f: File) {
        AlertDialog.Builder(this)
            .setTitle("Удалить?")
            .setMessage("${f.name}\n\nЭто действие нельзя отменить.")
            .setPositiveButton("Удалить") { _, _ ->
                val ok = if (f.isDirectory) f.deleteRecursively() else f.delete()
                if (ok) {
                    adapter.remove(f)
                    Toast.makeText(this, "Удалено", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "Не удалось удалить", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("Отмена", null)
            .show()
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
        Thread {
            var head = ""
            var files: List<File> = emptyList()
            try {
                val r = if (hidden) findHidden() else findLargest()
                head = r.first
                files = r.second
            } catch (e: Exception) {
                head = "Ошибка: ${e.message}"
            }
            runOnUiThread {
                stack.clear()
                show(head, files, false)
                busy = false
            }
        }.start()
    }

    private fun walk(onItem: (File) -> Boolean) {
        val st = ArrayList<Pair<File, Int>>()
        st.add(Pair(Environment.getExternalStorageDirectory(), 0))
        while (st.isNotEmpty()) {
            val (dir, depth) = st.removeAt(st.size - 1)
            val kids = dir.listFiles() ?: continue
            for (f in kids) {
                val descend = onItem(f)
                if (descend && f.isDirectory && depth < 30) {
                    st.add(Pair(f, depth + 1))
                }
            }
        }
    }

    private fun findHidden(): Pair<String, List<File>> {
        val res = ArrayList<File>()
        var n = 0
        walk { f ->
            if (f.name.startsWith(".")) {
                n++
                if (res.size < 1000) res.add(f)
                false
            } else {
                true
            }
        }
        val head = "Найдено скрытых: $n" + if (n > 1000) " (показаны первые 1000)" else ""
        return Pair(head, res)
    }

    private fun findLargest(): Pair<String, List<File>> {
        val q = PriorityQueue<Pair<Long, File>>(compareBy<Pair<Long, File>> { it.first })
        walk { f ->
            if (f.isFile) {
                q.add(Pair(f.length(), f))
                if (q.size > 50) q.poll()
            }
            true
        }
        val files = q.sortedByDescending { it.first }.map { it.second }
        return Pair("Самые большие файлы (топ 50)", files)
    }
}
