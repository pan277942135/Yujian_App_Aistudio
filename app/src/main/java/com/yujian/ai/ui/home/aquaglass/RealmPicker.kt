package com.yujian.ai.ui.home.aquaglass

import android.graphics.Bitmap
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.ui.components.loadAquaGlassPlanSourceBitmap
import com.yujian.ai.ui.recognition.v3.HomeRealmBody
import com.yujian.ai.ui.recognition.v3.RealmArchive
import kotlinx.coroutines.*

internal val Lake.caption: String get() = when (this) {
    Lake.Valley -> "溪谷天光"
    Lake.Alpine -> "雪峰蓝湖"
    Lake.Reeds -> "芦湾落金"
    Lake.Lotus -> "荷塘听雨"
    Lake.Moon -> "月照石潭"
}

internal data class RealmPick(val record: RemoteCatch, val revision: Long) {
    fun matches(candidate: RemoteCatch?, generation: Long) =
        record == candidate && revision == generation
}

private data class RealmTile(val record: RemoteCatch, val lake: Lake, val water: Bitmap, val revision: Long)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RealmPicker(
    owner: String, records: List<RemoteCatch>, resolve: (String?) -> String?, token: String,
    selected: String, opening: RealmPick?, close: () -> Unit, pick: (RealmPick) -> Unit
) {
    val context = LocalContext.current
    val rows = remember(owner, records, token) { mutableStateListOf<RealmTile>() }
    var loaded by remember(owner, records, token) { mutableStateOf(false) }
    val resolver by rememberUpdatedState(resolve)
    // Publish only fully verified cards, in archive order. Keep one temporary body
    // at a time and share only the five immutable packaged water backgrounds.
    LaunchedEffect(owner, records, token) {
        for (r in records) {
            ensureActive()
            val url = resolver(r.imageUrl)?.takeIf { it.isNotBlank() } ?: continue
            val revision = RealmArchive.attachmentRevision(owner, r.id, r.clientRecordId)
            val before = revision.value
            val tile = withContext(Dispatchers.IO) {
                try {
                    var digest = ""
                    if (!owner.startsWith("guest:") &&
                        loadAquaGlassPlanSourceBitmap(url, token, 96, 96) { digest = it } == null)
                        return@withContext null
                    val (spec, body) = HomeRealmBody.restore(
                        context, owner, r.id, r.clientRecordId, r.imageUrl, digest, small = true
                    ) ?: return@withContext null
                    body.close()
                    val lake = Lake.entries.firstOrNull { it.id == spec.scene } ?: return@withContext null
                    val water = RealmPage.art(context, "water${lake.ordinal}") ?: return@withContext null
                    RealmTile(r, lake, water, before)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            }
            if (tile != null && revision.value == before) rows.add(tile)
        }
        loaded = true
    }
    ModalBottomSheet(
        onDismissRequest = close, containerColor = Color.Transparent, dragHandle = null,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 31.dp, topEnd = 31.dp),
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) }
    ) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xfff6fffc), Color(0xffdef4ef))))
                .navigationBarsPadding().imePadding()
        ) {
            val u = maxWidth / 393
            val viewport = maxHeight
            val ink = Color(0xff0d3938)
            Column(Modifier.fillMaxWidth().padding(horizontal = u * 22.8f).padding(bottom = u * 18)) {
                Box(Modifier.padding(top = u * 12, bottom = u * 6).align(Alignment.CenterHorizontally)
                    .size(u * 38, u * 4).background(Color(0xffb4d0ca), CircleShape))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("我的鱼境", Modifier.weight(1f).semantics { heading() }, color = ink,
                        fontSize = (u * 21.2f).value.sp, fontWeight = FontWeight.SemiBold)
                    if (!loaded) CircularProgressIndicator(Modifier.size(u * 20), color = ink, strokeWidth = 2.dp)
                    IconButton(onClick = close, modifier = Modifier.semantics { contentDescription = "关闭" }) {
                        Box(Modifier.size(u * 35).background(Color(0xffdeeeeb), CircleShape),
                            contentAlignment = Alignment.Center) { Text("×", color = ink, fontSize = 21.sp) }
                    }
                }
                Spacer(Modifier.height(u * 9))
                if (loaded && rows.isEmpty()) Text("暂无可游鱼获", color = ink)
                else {
                    // Reserve space before the first receipt so the sheet anchor never
                    // starts at the empty-list height or obscures the final row.
                    val height = minOf(viewport * .48f, u * (140 * ((records.size + 2) / 3).coerceIn(1, 3)))
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3), modifier = Modifier.fillMaxWidth().height(height),
                        contentPadding = PaddingValues(u * 3.2f),
                        horizontalArrangement = Arrangement.spacedBy(u * 9.8f),
                        verticalArrangement = Arrangement.spacedBy(u * 9.8f)
                    ) {
                        items(rows, key = { it.record.id }) { tile ->
                            val r = tile.record
                            val revision by remember(owner, r.id, r.clientRecordId) {
                                RealmArchive.attachmentRevision(owner, r.id, r.clientRecordId)
                            }.collectAsState()
                            RealmChoice(tile, u, selected == r.id, revision == tile.revision,
                                opening?.record == r) { pick(RealmPick(r, tile.revision)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RealmChoice(tile: RealmTile, u: Dp, current: Boolean, valid: Boolean, opening: Boolean, choose: () -> Unit) {
    val r = tile.record
    val date = formatHomeCardTimestamp(r.capturedAt, r.createdAt)
    val label = tile.lake.caption
    val shape = RoundedCornerShape(u * 12.6f)
    val accent = Color(0xff00776c)
    Box(Modifier.fillMaxWidth().height(u * 130).clip(shape)
        .then(if (current) Modifier.border(u * 2, accent, shape) else Modifier)
        .clickable(enabled = valid, role = Role.Button, onClick = choose)
        .semantics(mergeDescendants = true) {
            selected = current
            contentDescription = "$label，${r.speciesName}，$date"
        }) {
        Image(tile.water.asImageBitmap(), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xdc001716))))
            .padding(start = u * 8, end = u * 6, bottom = u * 7, top = u * 22)) {
            Text(label, color = Color.White, fontSize = (u * 15.7f).value.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(r.speciesName, color = Color.White, fontSize = (u * 11.6f).value.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(date.replace("  ", " "), color = Color.White, fontSize = (u * 10.5f).value.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (opening) CircularProgressIndicator(
            Modifier.align(Alignment.TopStart).padding(u * 8).size(u * 21),
            color = Color.White, strokeWidth = u * 2
        )
        if (current) Box(Modifier.align(Alignment.TopEnd).padding(u * 6).size(u * 23)
            .background(accent, CircleShape).border(u, Color.White, CircleShape),
            contentAlignment = Alignment.Center) { Text("✓", color = Color.White, fontSize = 13.sp) }
    }
}
