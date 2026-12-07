package app.fugueti.icons

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.annotation.WorkerThread
import app.lawnchair.icons.picker.IconPickerItem
import app.lawnchair.icons.picker.IconType
import java.io.File
import java.util.UUID
import kotlin.math.min

/**
 * Images from the gallery used as one app's icon (Nova's "custom icon").
 *
 * The image is cropped to a square and copied to `files/customIcons/<random>.png`, so it keeps
 * working when the original is deleted and travels in backups (BackupStore's extra folders and
 * Android's backup). The icon override stores it like an icon pack icon, with [PACK] as the
 * "package" and the file name as the drawable; a new file name per pick changes the icon cache
 * fingerprint (IconOverrideRepository.getPackageOverrideState), so the icon refreshes.
 */
object CustomIconImages {

    /** Not an installed package: marks an override that is an image in [dir]. */
    const val PACK = "app.fugueti.customicon"

    private const val TAG = "CustomIconImages"
    private const val DIR = "customIcons"
    private const val SIZE = 256
    private const val VISIBLE_INSET = 0.15f

    fun dir(context: Context) = File(context.filesDir, DIR)

    fun isCustomImage(packPackageName: String?) = packPackageName == PACK

    fun item(fileName: String, label: String) = IconPickerItem(PACK, fileName, label, IconType.Normal)

    /** Copies [uri] as a square PNG; returns the file name, or null when it cannot be read. */
    @WorkerThread
    fun save(context: Context, uri: Uri): String? = try {
        val decoded = decode(context, uri) ?: error("undecodable")
        val side = min(decoded.width, decoded.height)
        val square = Bitmap.createBitmap(
            decoded,
            (decoded.width - side) / 2,
            (decoded.height - side) / 2,
            side,
            side,
        )
        val scaled = if (side > SIZE) Bitmap.createScaledBitmap(square, SIZE, SIZE, true) else square
        val name = "${UUID.randomUUID()}.png"
        val dir = dir(context).apply { mkdirs() }
        File(dir, name).outputStream().use { scaled.compress(Bitmap.CompressFormat.PNG, 100, it) }
        name
    } catch (t: Throwable) {
        Log.w(TAG, "Could not use $uri as an icon", t)
        null
    }

    private fun decode(context: Context, uri: Uri): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                // Decode near the final size so a large photo does not take a lot of memory
                val shortSide = min(info.size.width, info.size.height)
                if (shortSide > SIZE * 2) {
                    val scale = SIZE * 2f / shortSide
                    decoder.setTargetSize(
                        (info.size.width * scale).toInt().coerceAtLeast(1),
                        (info.size.height * scale).toInt().coerceAtLeast(1),
                    )
                }
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (min(bounds.outWidth, bounds.outHeight) / (sample * 2) >= SIZE * 2) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    }

    /** The saved image, or null (missing after a partial restore, unreadable): the app's own icon is used. */
    fun load(context: Context, fileName: String): Drawable? {
        val file = file(context, fileName) ?: return null
        if (!file.isFile) return null
        val bitmap = BitmapFactory.decodeFile(file.path) ?: return null
        // Adaptive, so the image fills the icon shape (like Nova) instead of shrinking inside the
        // white circle legacy icons get. The visible part of an adaptive icon is its middle 72 of
        // 108 dp: inset slightly less than that so the edges never show.
        val image = InsetDrawable(BitmapDrawable(context.resources, bitmap), VISIBLE_INSET)
        return AdaptiveIconDrawable(ColorDrawable(Color.BLACK), image)
    }

    fun delete(context: Context, item: IconPickerItem?) {
        if (item == null || !isCustomImage(item.packPackageName)) return
        file(context, item.drawableName)?.delete()
    }

    fun deleteAll(context: Context) {
        dir(context).listFiles()?.forEach { it.delete() }
    }

    /** Only plain names inside [dir]: a restored database must not point anywhere else. */
    private fun file(context: Context, fileName: String): File? {
        if (fileName.isEmpty() || fileName.contains('/') || fileName.startsWith(".")) return null
        return File(dir(context), fileName)
    }
}
