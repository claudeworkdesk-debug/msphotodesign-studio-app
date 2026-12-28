package pl.msphotodesign.studio.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Size
import pl.msphotodesign.studio.data.EditStyle
import pl.msphotodesign.studio.data.Geometry
import pl.msphotodesign.studio.data.PhotoItem
import pl.msphotodesign.studio.imaging.ThumbRenderer
import java.io.File

/** Styl i geometria, z jakimi ma być narysowana miniatura. */
data class ThumbLook(val style: EditStyle, val geo: Geometry)

/**
 * Obraz miniatury kolejki. Bez [look] – oryginał (Coil); z [look] – miniatura ze stylem renderowana
 * w tle ([ThumbRenderer], z cache). Do czasu wyrenderowania (i przy zmianie stylu) widać poprzedni obraz.
 * Zmiana klucza lub opuszczenie kompozycji anuluje trwające liczenie.
 */
@Composable
fun PhotoThumbImage(p: PhotoItem, look: ThumbLook?, modifier: Modifier = Modifier.fillMaxSize()) {
    val ctx = LocalContext.current
    Box(modifier) {
        AsyncImage(
            ImageRequest.Builder(ctx).data(File(p.path)).size(Size(420, 630)).crossfade(true).build(),
            p.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop
        )
        if (look != null) {
            val key = remember(p.id, look) { ThumbRenderer.Key(p.id, look.style, look.geo) }
            val styled by produceState(ThumbRenderer.cached(key), key) {
                ThumbRenderer.get(p.path, key)?.let { value = it }
            }
            styled?.let { Image(it.asImageBitmap(), p.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        }
    }
}
