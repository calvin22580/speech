package com.example.speechpractice.ui

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.content.res.AssetManager
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Pictures and recordings packaged under assets/media (copied from content/assets at build time).
 * A picture is named either "img:<file>" (word pictures, set by the content build) or by the emoji it replaces
 * (avatars, stickers: art.json maps emoji to a file). Anything else is drawn as the text itself.
 *
 * Word pictures are decoded off the main thread, and a board that is dealt all at once (Pairs, Treasure Dig, Hide and
 * Seek) is decoded in the background as soon as it is drawn, so twenty new pictures never hold up the screen.
 */
object Media {
    private var assets: AssetManager? = null
    private var art: Map<String, String> = emptyMap()
    private val missing: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val loader = Executors.newFixedThreadPool(2) { r -> Thread(r, "pictures").apply { isDaemon = true } }
    private val cache = object : LruCache<String, ImageBitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    fun init(context: Context) {
        if (assets != null) return
        assets = context.applicationContext.assets
        art = text("art.json")?.let { raw ->
            try {
                val o = JSONObject(raw)
                o.keys().asSequence().associateWith { o.getString(it) }
            } catch (_: Exception) { emptyMap() }
        } ?: emptyMap()
    }

    fun text(path: String): String? = try {
        assets?.open("media/$path")?.bufferedReader()?.use { it.readText() }
    } catch (_: Exception) { null }

    fun fd(folder: String, file: String): AssetFileDescriptor? = try { assets?.openFd("media/$folder/$file") } catch (_: Exception) { null }

    /** The file name (without extension) for a picture reference, or null if it should be drawn as text. */
    fun assetName(ref: String): String? = if (ref.startsWith("img:")) ref.substring(4) else art[ref]

    fun image(name: String): ImageBitmap? {
        cache.get(name)?.let { return it }
        if (name in missing) return null
        val bmp = try { assets?.open("media/images/$name.webp")?.use { BitmapFactory.decodeStream(it) } } catch (_: Exception) { null }
        if (bmp == null) { missing.add(name); return null }
        return bmp.asImageBitmap().also { cache.put(name, it) }
    }

    fun has(name: String) = image(name) != null

    /** The picture file itself (WebP), for a printed page such as the homework card. */
    fun imageBytes(name: String): ByteArray? = try { assets?.open("media/images/$name.webp")?.use { it.readBytes() } } catch (_: Exception) { null }

    /** A picture that has already been decoded, without touching storage. */
    fun cached(name: String): ImageBitmap? = cache.get(name)

    /** True once a picture has been looked for and there is no file for it. */
    fun isMissing(name: String) = name in missing

    /** Decodes these pictures on a background thread so they are ready before they are drawn. */
    fun preload(refs: Iterable<String>) {
        for (ref in refs) {
            val name = assetName(ref) ?: continue
            if (cache.get(name) != null || name in missing) continue
            loader.execute { image(name) }
        }
    }
}

/** A word picture still being decoded, or the result: the picture, or null when there is no file for it. */
private sealed interface Pic {
    data object Loading : Pic
    data class Ready(val img: ImageBitmap?) : Pic
}

/** Draws a picture reference at a square size: the illustration when there is one, otherwise the emoji or text. */
@Composable
fun Picture(ref: String, size: Dp, modifier: Modifier = Modifier) {
    val name = remember(ref) { Media.assetName(ref) }
    val pic = remember(name) {
        mutableStateOf(
            when {
                name == null || Media.isMissing(name) -> Pic.Ready(null)
                else -> Media.cached(name)?.let { Pic.Ready(it) } ?: Pic.Loading
            },
        )
    }
    LaunchedEffect(name) {
        if (pic.value == Pic.Loading && name != null) pic.value = Pic.Ready(withContext(Dispatchers.IO) { Media.image(name) })
    }
    when (val p = pic.value) {
        // Same size as the picture while it is decoded (a few milliseconds), so nothing jumps.
        Pic.Loading -> Box(modifier.size(size))
        is Pic.Ready -> if (p.img != null) {
            Image(bitmap = p.img, contentDescription = null, modifier = modifier.size(size), contentScale = ContentScale.Fit)
        } else {
            Box(modifier.size(size), contentAlignment = Alignment.Center) {
                Text(if (ref.startsWith("img:")) "" else ref, fontSize = (size.value * 0.55f).sp, maxLines = 1)
            }
        }
    }
}

/** A named illustration (game art, mascot, backgrounds). Draws nothing if it is missing. */
@Composable
fun Art(name: String, modifier: Modifier = Modifier, scale: ContentScale = ContentScale.Fit) {
    val img = remember(name) { Media.image(name) }
    if (img != null) Image(bitmap = img, contentDescription = null, modifier = modifier, contentScale = scale) else Box(modifier)
}

/** A word picture on its white card, the way children see every practice word. */
@Composable
fun PictureCard(ref: String, size: Dp, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(size * 0.2f)
    Box(
        modifier.size(size).shadow(size * 0.04f, shape).background(Color.White, shape).border(1.dp, Theme.line, shape),
        contentAlignment = Alignment.Center,
    ) { Picture(ref, size * 0.86f) }
}

/** A sticker with a white die-cut edge. */
@Composable
fun StickerView(ref: String, size: Dp, modifier: Modifier = Modifier) {
    if (Media.assetName(ref) != null) {
        Box(modifier.size(size).shadow(3.dp, CircleShape).background(Color.White, CircleShape).padding(size * 0.06f).clip(CircleShape), contentAlignment = Alignment.Center) {
            Picture(ref, size * 0.82f)
        }
    } else {
        Picture(ref, size, modifier)
    }
}
