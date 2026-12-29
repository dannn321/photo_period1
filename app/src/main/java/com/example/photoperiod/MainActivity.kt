package com.example.photoperiod

import android.Manifest
import android.app.Activity
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.widget.*
import android.view.ViewGroup
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.widget.ImageView
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : Activity() {
    data class Photo(val uri: Uri, val date: Long)
    private val photos = mutableListOf<Photo>()
    private val selected = linkedSetOf<Uri>()
    private lateinit var root: LinearLayout
    private lateinit var grid: GridLayout
    private lateinit var count: TextView
    private lateinit var days: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(12,12,12,12) }
        val title = TextView(this).apply { text = "Фото за период"; textSize = 23f }
        root.addView(title)
        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        days = EditText(this).apply { setText("7"); hint = "Дней"; inputType = 2 }
        controls.addView(days, LinearLayout.LayoutParams(0, -2, 1f))
        controls.addView(Button(this).apply { text = "Показать"; setOnClickListener { loadPhotos() } })
        controls.addView(Button(this).apply { text = "Выделить все"; setOnClickListener { selected.clear(); selected.addAll(photos.map { it.uri }); render() } })
        root.addView(controls)
        count = TextView(this).apply { text = "Выбрано: 0"; textSize = 16f }
        root.addView(count)
        root.addView(Button(this).apply { text = "Снять выделение"; setOnClickListener { selected.clear(); render() } })
        root.addView(Button(this).apply { text = "Удалить выбранные"; setOnClickListener { confirmDelete() } })
        grid = GridLayout(this).apply { columnCount = 3 }
        val scroll = ScrollView(this); scroll.addView(grid); root.addView(scroll, LinearLayout.LayoutParams(-1,0,1f))
        setContentView(root)
        requestAccess()
    }

    private fun requestAccess() {
        val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
        if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(permission), 10) else loadPhotos()
    }
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, results)
        if (requestCode == 10 && results.isNotEmpty() && results[0] == PackageManager.PERMISSION_GRANTED) loadPhotos()
        else Toast.makeText(this, "Нужно разрешение на просмотр фотографий", Toast.LENGTH_LONG).show()
    }

    private fun loadPhotos() {
        val n = (days.text.toString().toIntOrNull() ?: 7).coerceIn(1,365)
        days.setText(n.toString())
        val since = System.currentTimeMillis()/1000 - n.toLong()*86400
        photos.clear(); selected.clear()
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DATE_ADDED)
        val sort = "${MediaStore.Images.Media.DATE_ADDED} DESC"
        val c: Cursor? = contentResolver.query(collection, projection, "${MediaStore.Images.Media.DATE_ADDED} >= ?", arrayOf(since.toString()), sort)
        c?.use { while (it.moveToNext()) {
            val id = it.getLong(0); val date = it.getLong(1)
            photos.add(Photo(ContentUris.withAppendedId(collection,id), date))
        } }
        render()
    }

    private fun render() {
        grid.removeAllViews()
        var lastDate = ""
        photos.forEach { photo ->
            val day = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date(photo.date*1000))
            if (day != lastDate) {
                lastDate = day
                val heading = TextView(this).apply { text = day; textSize = 17f; setPadding(4,14,4,6) }
                grid.addView(heading, GridLayout.LayoutParams().apply { width = resources.displayMetrics.widthPixels-32; height = -2; columnSpec = GridLayout.spec(0,3) })
            }
            val cell = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(3,3,3,3) }
            val image = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
            try { if (Build.VERSION.SDK_INT >= 28) image.setImageBitmap(ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, photo.uri))) else contentResolver.openInputStream(photo.uri)?.use { image.setImageBitmap(BitmapFactory.decodeStream(it)) } } catch (_: Exception) {}
            cell.addView(image, LinearLayout.LayoutParams(-1, 112))
            val check = CheckBox(this).apply { isChecked = selected.contains(photo.uri); setOnCheckedChangeListener { _, yes -> if (yes) selected.add(photo.uri) else selected.remove(photo.uri); updateCount() } }
            cell.addView(check)
            image.setOnClickListener { showFull(photo.uri) }
            grid.addView(cell, GridLayout.LayoutParams().apply { width = resources.displayMetrics.widthPixels/3-12; height = -2 })
        }
        updateCount()
    }
    private fun updateCount() { count.text = "Выбрано: ${selected.size}" }
    private fun showFull(uri: Uri) {
        val dialog = android.app.Dialog(this)
        val image = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER; setBackgroundColor(0xFF000000.toInt()) }
        try { if (Build.VERSION.SDK_INT >= 28) image.setImageBitmap(ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver,uri))) else contentResolver.openInputStream(uri)?.use { image.setImageBitmap(BitmapFactory.decodeStream(it)) } } catch (_: Exception) {}
        dialog.setContentView(image); dialog.window?.setLayout(-1,-1); dialog.show(); dialog.window?.setLayout(-1,-1)
    }
    private fun confirmDelete() {
        if (selected.isEmpty()) { Toast.makeText(this,"Сначала выберите фотографии",Toast.LENGTH_SHORT).show(); return }
        android.app.AlertDialog.Builder(this).setTitle("Удалить фотографии?").setMessage("Будет удалено: ${selected.size}. Действие может быть необратимым.")
            .setNegativeButton("Отмена",null).setPositiveButton("Удалить") { _,_ -> deleteSelected() }.show()
    }
    private fun deleteSelected() {
        val targets = selected.toList()
        try {
            targets.forEach { contentResolver.delete(it,null,null) }
            Toast.makeText(this,"Удаление выполнено",Toast.LENGTH_SHORT).show(); loadPhotos()
        } catch (e: SecurityException) {
            if (Build.VERSION.SDK_INT >= 30) {
                try {
                    val pending = MediaStore.createDeleteRequest(contentResolver, targets)
                    @Suppress("DEPRECATION") startIntentSenderForResult(pending.intentSender, 20, null, 0, 0, 0)
                } catch (_: Exception) { Toast.makeText(this,"Android не разрешил удаление. Выберите файлы повторно и подтвердите системный запрос.",Toast.LENGTH_LONG).show() }
            } else Toast.makeText(this,"Нет разрешения на удаление",Toast.LENGTH_LONG).show()
        }
    }
    @Deprecated("Deprecated in Android")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) { super.onActivityResult(requestCode,resultCode,data); if (requestCode==20 && resultCode==RESULT_OK) loadPhotos() }
}
