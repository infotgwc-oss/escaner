package com.carlos.escaner

import android.app.Activity
import android.app.AlertDialog
import android.content.ContentUris
import android.content.ContentValues
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    private val reqScan = 1001
    private lateinit var listaLayout: LinearLayout

    private val scanner by lazy {
        val opciones = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setPageLimit(30)
            .setResultFormats(
                GmsDocumentScannerOptions.RESULT_FORMAT_JPEG,
                GmsDocumentScannerOptions.RESULT_FORMAT_PDF
            )
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()
        GmsDocumentScanning.getClient(opciones)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val raiz = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(32), dp(16), dp(16))
            setBackgroundColor(Color.WHITE)
        }

        val titulo = TextView(this).apply {
            text = "Escáner"
            textSize = 26f
            setTextColor(Color.BLACK)
        }
        raiz.addView(titulo)

        val botonEscanear = Button(this).apply {
            text = "Escanear documento"
            textSize = 18f
            setOnClickListener { lanzarEscaner() }
        }
        raiz.addView(
            botonEscanear,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16); bottomMargin = dp(16) }
        )

        val subtitulo = TextView(this).apply {
            text = "Tus escaneos"
            textSize = 16f
            setTextColor(Color.DKGRAY)
        }
        raiz.addView(subtitulo)

        listaLayout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { addView(listaLayout) }
        raiz.addView(
            scroll,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        )

        setContentView(raiz)
    }

    override fun onResume() {
        super.onResume()
        refrescarLista()
    }

    private fun lanzarEscaner() {
        scanner.getStartScanIntent(this)
            .addOnSuccessListener { intentSender ->
                startIntentSenderForResult(intentSender, reqScan, null, 0, 0, 0)
            }
            .addOnFailureListener { e ->
                Toast.makeText(this, "No se pudo abrir el escáner: ${e.message}", Toast.LENGTH_LONG).show()
            }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != reqScan || resultCode != RESULT_OK || data == null) return

        val resultado = GmsDocumentScanningResult.fromActivityResultIntent(data) ?: return
        val marca = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())

        try {
            resultado.pdf?.uri?.let { guardarPdf(it, "Escaneo_$marca.pdf") }
            resultado.pages?.forEachIndexed { i, pagina ->
                guardarImagen(pagina.imageUri, "Escaneo_${marca}_p${i + 1}.jpg")
            }
            Toast.makeText(this, "Escaneo guardado", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Error al guardar: ${e.message}", Toast.LENGTH_LONG).show()
        }
        refrescarLista()
    }

    private fun guardarPdf(origen: Uri, nombre: String) {
        val valores = ContentValues().apply {
            put(MediaStore.Files.FileColumns.DISPLAY_NAME, nombre)
            put(MediaStore.Files.FileColumns.MIME_TYPE, "application/pdf")
            put(MediaStore.Files.FileColumns.RELATIVE_PATH, "Documents/Escaner")
        }
        val destino = contentResolver.insert(MediaStore.Files.getContentUri("external"), valores)
            ?: throw IllegalStateException("no se pudo crear el PDF")
        copiar(origen, destino)
    }

    private fun guardarImagen(origen: Uri, nombre: String) {
        val valores = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, nombre)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Escaner")
        }
        val destino = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, valores)
            ?: throw IllegalStateException("no se pudo crear la imagen")
        copiar(origen, destino)
    }

    private fun copiar(origen: Uri, destino: Uri) {
        contentResolver.openInputStream(origen).use { entrada ->
            contentResolver.openOutputStream(destino).use { salida ->
                if (entrada != null && salida != null) entrada.copyTo(salida)
            }
        }
    }

    private fun refrescarLista() {
        listaLayout.removeAllViews()
        val coleccion = MediaStore.Files.getContentUri("external")
        val columnas = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME
        )
        val filtro = "${MediaStore.Files.FileColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.Files.FileColumns.MIME_TYPE} = ?"
        val args = arrayOf("Documents/Escaner%", "application/pdf")
        val orden = "${MediaStore.Files.FileColumns.DATE_ADDED} DESC"

        var hay = false
        contentResolver.query(coleccion, columnas, filtro, args, orden)?.use { c ->
            while (c.moveToNext()) {
                hay = true
                val id = c.getLong(0)
                val nombre = c.getString(1)
                val uri = ContentUris.withAppendedId(coleccion, id)
                listaLayout.addView(filaDocumento(nombre, uri))
            }
        }
        if (!hay) {
            listaLayout.addView(TextView(this).apply {
                text = "Todavía no has escaneado nada."
                setPadding(0, dp(16), 0, 0)
            })
        }
    }

    private fun filaDocumento(nombre: String, uri: Uri): LinearLayout {
        val fila = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(12), 0, dp(12))
        }
        fila.addView(TextView(this).apply {
            text = nombre
            textSize = 16f
            setTextColor(Color.BLACK)
        })
        val botones = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.START
        }
        botones.addView(Button(this).apply {
            text = "Abrir"
            setOnClickListener { abrir(uri) }
        })
        botones.addView(Button(this).apply {
            text = "Compartir"
            setOnClickListener { compartir(uri) }
        })
        botones.addView(Button(this).apply {
            text = "Borrar"
            setOnClickListener { confirmarBorrado(nombre, uri) }
        })
        fila.addView(botones)
        return fila
    }

    private fun abrir(uri: Uri) {
        val i = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/pdf")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivity(i)
        } catch (e: Exception) {
            Toast.makeText(this, "No hay ninguna app para abrir PDFs", Toast.LENGTH_LONG).show()
        }
    }

    private fun compartir(uri: Uri) {
        val i = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(i, "Compartir PDF"))
    }

    private fun confirmarBorrado(nombre: String, uri: Uri) {
        AlertDialog.Builder(this)
            .setTitle("Borrar")
            .setMessage("¿Borrar $nombre?")
            .setPositiveButton("Borrar") { _, _ ->
                try {
                    contentResolver.delete(uri, null, null)
                } catch (e: Exception) {
                    Toast.makeText(this, "No se pudo borrar", Toast.LENGTH_SHORT).show()
                }
                refrescarLista()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
