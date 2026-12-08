package com.example.speechpractice.export

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.print.PdfFileWriter
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.content.FileProvider
import java.io.File

/**
 * EXP-01..05: PDF, CSV, print and share. Files are written to the app's cache (exports/) and shared through
 * the system share sheet with a FileProvider; nothing leaves the device unless the adult chooses where to send it.
 */
object Exporter {
    private var busyView: WebView? = null // keeps the off-screen WebView alive until it has finished

    private fun dir(context: Context) = File(context.cacheDir, "exports").apply { mkdirs(); listFiles()?.forEach { it.delete() } }

    fun safeName(s: String) = s.replace(Regex("[^A-Za-z0-9-]+"), "-").trim('-').ifEmpty { "child" }

    private fun uri(context: Context, f: File): Uri = FileProvider.getUriForFile(context, context.packageName + ".files", f)

    private val a4 = PrintAttributes.Builder()
        .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
        .setResolution(PrintAttributes.Resolution("pdf", "pdf", 600, 600))
        .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
        .build()

    @SuppressLint("SetJavaScriptEnabled")
    private fun render(context: Context, html: String, onReady: (WebView) -> Unit) {
        val wv = WebView(context)
        wv.settings.javaScriptEnabled = false
        wv.settings.allowFileAccess = false
        wv.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String?) { onReady(view) }
        }
        busyView = wv
        wv.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
    }

    /** A4 turned sideways, for certificates. */
    private val a4Landscape = PrintAttributes.Builder()
        .setMediaSize(PrintAttributes.MediaSize.ISO_A4.asLandscape())
        .setResolution(PrintAttributes.Resolution("pdf", "pdf", 600, 600))
        .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
        .build()

    /**
     * Builds the PDF and opens the share sheet, with [text] as the message if given. [onDone] gets false if the PDF could
     * not be made. [landscape] turns the page sideways (certificates).
     */
    fun sharePdf(context: Context, html: String, fileName: String, text: String? = null, title: String = "Share report", landscape: Boolean = false, onDone: (Boolean) -> Unit) {
        val file = File(dir(context), fileName)
        render(context, html) { wv ->
            PdfFileWriter(if (landscape) a4Landscape else a4).write(wv.createPrintDocumentAdapter(fileName), file) { ok ->
                busyView = null
                if (ok) share(context, listOf(file), "application/pdf", text, title)
                onDone(ok)
            }
        }
    }

    /** A picture (PNG) through the share sheet, for example the weekly summary. */
    fun shareImage(context: Context, png: ByteArray, fileName: String, title: String) {
        val file = File(dir(context), fileName).apply { writeBytes(png) }
        share(context, listOf(file), "image/png", title = title)
    }

    /** Plain text through the share sheet (email, messages), for example a progress summary for the therapist. */
    fun shareText(context: Context, subject: String, text: String, title: String) {
        val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, subject).putExtra(Intent.EXTRA_TEXT, text)
        runCatching { context.startActivity(Intent.createChooser(intent, title)) }
    }

    /** Opens an email app with the address, subject and text filled in. False when no email app is set up. */
    fun email(context: Context, to: String, subject: String, text: String): Boolean {
        val intent = Intent(Intent.ACTION_SENDTO, android.net.Uri.fromParts("mailto", to, null)).putExtra(Intent.EXTRA_EMAIL, arrayOf(to))
            .putExtra(Intent.EXTRA_SUBJECT, subject).putExtra(Intent.EXTRA_TEXT, text)
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    fun shareCsv(context: Context, files: List<Pair<String, String>>) {
        val d = dir(context)
        val out = files.map { (name, text) -> File(d, name).apply { writeText(text, Charsets.UTF_8) } }
        share(context, out, "text/csv")
    }

    /** EXP-04: system print dialog (AirPrint's Android equivalent). Needs an Activity context. [landscape]: certificates. */
    fun print(context: Context, html: String, jobName: String, landscape: Boolean = false) {
        render(context, html) { wv ->
            val pm = context.getSystemService(Context.PRINT_SERVICE) as PrintManager
            val size = if (landscape) PrintAttributes.MediaSize.ISO_A4.asLandscape() else PrintAttributes.MediaSize.ISO_A4
            pm.print(jobName, wv.createPrintDocumentAdapter(jobName), PrintAttributes.Builder().setMediaSize(size).build())
            busyView = null
        }
    }

    /** Any file through the share sheet: a profile file for moving children to another device (Update Brief 4, 3.3). */
    fun shareFile(context: Context, name: String, bytes: ByteArray, title: String) {
        val f = File(dir(context), name).apply { writeBytes(bytes) }
        share(context, listOf(f), "application/octet-stream", title = title)
    }

    private fun share(context: Context, files: List<File>, mime: String, text: String? = null, title: String = "Share report") {
        val uris = files.map { uri(context, it) }
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }
        intent.type = mime
        text?.let { intent.putExtra(Intent.EXTRA_TEXT, it) }
        intent.clipData = ClipData.newRawUri(files[0].name, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(intent, title).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }
}
