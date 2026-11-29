package android.print

import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import java.io.File

/**
 * Writes a [PrintDocumentAdapter] (for example a WebView's) straight to a PDF file, with no print dialog (EXP-01).
 * It lives in package android.print because the result-callback constructors are package-private.
 */
class PdfFileWriter(private val attributes: PrintAttributes) {
    fun write(adapter: PrintDocumentAdapter, file: File, onDone: (Boolean) -> Unit) {
        adapter.onStart()
        adapter.onLayout(null, attributes, CancellationSignal(), object : PrintDocumentAdapter.LayoutResultCallback() {
            override fun onLayoutFinished(info: PrintDocumentInfo, changed: Boolean) {
                val pfd = ParcelFileDescriptor.open(
                    file,
                    ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE or ParcelFileDescriptor.MODE_READ_WRITE,
                )
                adapter.onWrite(arrayOf(PageRange.ALL_PAGES), pfd, CancellationSignal(), object : PrintDocumentAdapter.WriteResultCallback() {
                    override fun onWriteFinished(pages: Array<out PageRange>) { pfd.close(); adapter.onFinish(); onDone(true) }
                    override fun onWriteFailed(error: CharSequence?) { pfd.close(); adapter.onFinish(); onDone(false) }
                    override fun onWriteCancelled() { pfd.close(); adapter.onFinish(); onDone(false) }
                })
            }
            override fun onLayoutFailed(error: CharSequence?) { adapter.onFinish(); onDone(false) }
            override fun onLayoutCancelled() { adapter.onFinish(); onDone(false) }
        }, null)
    }
}
