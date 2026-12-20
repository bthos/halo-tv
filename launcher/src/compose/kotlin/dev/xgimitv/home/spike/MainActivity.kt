package dev.xgimitv.home.spike

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.ReportDrawn
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Card
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text

/** Arms a and b: Compose for TV with tv-material only (decision D-2). */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val entries = AppEntries.load(this)
        setContent { SpikeHome(entries) { AppEntries.launch(this, it) } }
    }
}

@Composable
private fun SpikeHome(entries: List<AppEntry>, onLaunch: (AppEntry) -> Unit) {
    val first = remember { FocusRequester() }
    MaterialTheme {
        Column(Modifier.fillMaxSize().background(Color(0xFF101418)).padding(horizontal = 48.dp, vertical = 32.dp)) {
            Text("Spike (Compose)", color = Color.White, fontSize = 28.sp)
            Spacer(Modifier.height(24.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(8.dp)) {
                itemsIndexed(entries, key = { index, _ -> index }) { index, entry ->
                    Tile(entry, onLaunch, if (index == 0) Modifier.focusRequester(first) else Modifier)
                }
            }
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(8.dp)) {
                entries.take(AppEntries.DOCK_SIZE).forEach { Tile(it, onLaunch, Modifier) }
            }
        }
    }
    LaunchedEffect(Unit) { first.requestFocus() }
    ReportDrawn()
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun Tile(entry: AppEntry, onLaunch: (AppEntry) -> Unit, modifier: Modifier) {
    val icon = remember(entry) { entry.icon.toBitmap(96).asImageBitmap() }
    Card(onClick = { onLaunch(entry) }, modifier = modifier.size(width = 160.dp, height = 120.dp)) {
        Column(Modifier.fillMaxSize().padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Image(icon, contentDescription = null, modifier = Modifier.size(48.dp))
            Spacer(Modifier.height(8.dp))
            Text(entry.label, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
        }
    }
}

private fun android.graphics.drawable.Drawable.toBitmap(sizePx: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    setBounds(0, 0, sizePx, sizePx)
    draw(Canvas(bitmap))
    return bitmap
}
