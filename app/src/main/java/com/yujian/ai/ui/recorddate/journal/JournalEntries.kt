package com.yujian.ai.ui.recorddate.journal

import com.yujian.ai.ui.feedback.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.ui.recorddate.R3CatchRecord
import kotlinx.coroutines.*

internal val Ink = Color(0xff103f33)
internal val Subtle = Color(0xff305649)
internal typealias OpenRecord = (R3CatchRecord, Part) -> Unit

internal fun JournalDay.rowAt(i: Int) = if (layout == "spread") i/2 else i
internal fun JournalDay.itemAt(row: Int) = if (layout == "spread") row*2 else row

@Composable
internal fun JournalEntries(
    day: JournalDay, originals: Map<String, RemoteCatch>, media: JournalMedia,
    scroll: LazyListState, time: Timeline, state: JournalState, direction: Int, reduced: Boolean,
    modifier: Modifier, open: OpenRecord,
) {
    val pairs = day.layout == "spread"
    val rows = if (pairs) (day.rows.size+1)/2 else day.rows.size
    LazyColumn(modifier.testTag("journal_entries"), state = scroll,
        contentPadding = PaddingValues(top = if (rows == 1) 20.dp else 29.dp, bottom = 58.dp),
        verticalArrangement = Arrangement.spacedBy(if (pairs) 28.dp else 34.dp)) {
        items(rows, key = { day.rows[day.itemAt(it)].id }) { line ->
            Row(Modifier.fillMaxWidth()) {
                repeat(if (pairs) 2 else 1) { col ->
                    val i = day.itemAt(line) + col
                    val row = day.rows.getOrNull(i)
                    val raw = row?.let { originals[it.id] }
                    if (row == null || raw == null) Spacer(Modifier.weight(1f))
                    else key(row.id,raw.imageUrl,raw.clientRecordId) {
                        Entry(row, raw, i, day, media, time, state, direction, reduced,
                            Modifier.weight(1f).padding(top = if (col == 1) 31.dp else 0.dp), open)
                    }
                }
            }
        }
    }
}

@Composable
private fun Entry(
    row: R3CatchRecord, raw: RemoteCatch, i: Int, day: JournalDay, media: JournalMedia,
    time: Timeline, state: JournalState, direction: Int, reduced: Boolean,
    modifier: Modifier, open: OpenRecord,
) {
    val solo = day.layout == "solo"
    val compact = day.layout == "compact"
    val density = LocalDensity.current.density
    BoxWithConstraints(modifier) {
        val width = maxWidth
        val pixels = ((width.value * density / 128).toInt()+1).coerceIn(2,10)*128
        var cut by remember(media,pixels,reduced) { mutableStateOf<ImageBitmap?>(null) }
        var picture by remember(media,pixels) { mutableStateOf<ImageBitmap?>(null) }
        var failed by remember(media,pixels) { mutableStateOf(false) }
        LaunchedEffect(media,pixels,reduced,raw) {
            if (row.hasValidImage) {
                supervisorScope {
                    // The single entry and the lead need the original even with a trusted sticker.
                    val photo = async(start = if (solo || i == time.lead) CoroutineStart.DEFAULT else CoroutineStart.LAZY) {
                        media.load(raw,pixels,false,reduced,density)
                    }
                    if (solo) launch { picture = photo.await() }
                    cut = media.load(raw,pixels,true,reduced,density)
                    if (cut == null || solo) {
                        picture = photo.await()
                        failed = picture == null
                    } else if (!photo.isActive && !photo.isCompleted) {
                        photo.cancel()
                    }
                }
            }
        }
        val main = if (solo || cut == null) Part.Photo else Part.Sticker
        val sign = (if (i%2 == 0) 1 else -1) * direction
        val caption = listOfNotNull(row.speciesName,row.dayKey,row.timeText,row.measurementText).joinToString("，")
        @Composable fun visual(part: Part, w: Dp) {
            val sticker = part == Part.Sticker
            val h = when {
                solo && sticker -> w*.455f
                solo -> w*1.21f
                !sticker -> w*1.23f
                imageIsWide(cut) && !compact -> w*.83f
                else -> w*.95f
            }
            val tilt = when {
                sticker -> 0f
                solo -> -3f
                i%2 == 0 -> -5f
                else -> 4f
            }
            val image = if (sticker) cut else picture
            val description = caption + if (sticker) "，贴纸" else "，照片"
            val anchor = rememberAnchor(row,part)
            SideEffect { anchor?.ready = image != null }
            val land = time.landing(i,solo && sticker)
            val shade = time.landing(i,solo && sticker,true)
            val animate = time.scene == Scene.Open || time.scene == Scene.Switch
            Box(Modifier.size(w,h)
                .graphicsLayer {
                    if (animate && !(time.scene == Scene.Open && state.elapsed == 0)) {
                        val u = land(state.elapsed)
                        val z = landValue(u,42f,14f,0f,0f,0f)
                        cameraDistance = 760f*density
                        translationX = sign * density * landValue(u,if (solo && sticker) 20f else 8f,6f,0f,0f,0f)
                        translationY = density*landValue(u,-38f,-22f,1f,-1f,0f)
                        rotationX = landValue(u,21f,9f,-2f,0f,0f)
                        rotationZ = sign * landValue(u,11f,6f,-.8f,0f,0f)
                        scaleX = landValue(u,1.11f,1.07f,.986f,1.006f,1f)*760f/(760f-z)
                        scaleY = scaleX
                        alpha = (u/.32f).coerceIn(0f,1f)
                    }
                }
                .offset(x = if (solo && !sticker) (-3).dp else 0.dp)
                .rotate(tilt)
                .tracked(anchor)
                .testTag("journal_${part.name}_$i")
                .semantics { contentDescription = description }
                .clickable(interactionSource = remember { MutableInteractionSource() },
                    indication = null, role = Role.Button) { open(row,part) }) {
                if (image != null && animate) {
                    Image(image,null,Modifier.matchParentSize().graphicsLayer {
                        val u = shade(state.elapsed)
                        val t = (u/.73f).coerceAtMost(1f)
                        translationX = mix(3f,1f,t)*density
                        translationY = mix(14f,2f,t)*density
                        alpha = mix(.22f,.06f,t)*(1f-((u-.73f)/.27f).coerceIn(0f,1f))
                    }.blur(3.dp),colorFilter = ColorFilter.tint(Color(0xff113a36)))
                }
                when {
                    sticker && image != null -> Image(image,null,Modifier.fillMaxSize(),contentScale = ContentScale.Fit)
                    !row.hasValidImage || failed -> Text(if (failed) rfTitle(149) else "未留影",
                        Modifier.align(Alignment.Center),color=Subtle,fontSize=14.sp)
                    else -> TapedPhoto(image,solo)
                }
            }
        }
        @Composable fun note(mod: Modifier) {
            val track = time.note(i)
            Column(mod.testTag("journal_note_$i").graphicsLayer {
                if (time.scene == Scene.Open || time.scene == Scene.Switch) {
                    alpha = track(state.elapsed)
                    translationY = (1f-alpha)*6*density
                }
            }.clickable(role = Role.Button) { open(row, if (cut != null) Part.Sticker else main) },
                horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.padding(horizontal=3.dp),verticalAlignment=Alignment.CenterVertically) {
                    Text(row.speciesName,Modifier.weight(1f,fill=false),color=Ink,fontFamily=FontFamily.Serif,
                        fontWeight=FontWeight.Bold,fontSize=if (solo) 24.sp else 21.sp,lineHeight=26.sp,
                        maxLines=2,overflow=TextOverflow.Ellipsis,textAlign=TextAlign.Center)
                    Spacer(Modifier.width(7.dp))
                    Text(row.timeText,color=Subtle,fontSize=if (solo) 16.sp else 13.sp,maxLines=1)
                }
                row.measurementText?.let {
                    Text(it,color=Subtle,fontSize=13.sp,lineHeight=19.sp,textAlign=TextAlign.Center)
                }
            }
        }
        when {
            compact -> Row(verticalAlignment=Alignment.CenterVertically) {
                if (i == 1) note(Modifier.weight(1f))
                visual(main,width*.57f)
                if (i == 0) note(Modifier.weight(1f))
            }
            else -> Column(Modifier.fillMaxWidth(), horizontalAlignment=Alignment.CenterHorizontally) {
                visual(main,if (solo) width*.795f else width)
                if (solo && cut != null) {
                    Box(Modifier.layout { measurable, constraints ->
                        val child = measurable.measure(constraints)
                        val overlap = (width*.115f).roundToPx()
                        layout(child.width, (child.height - overlap).coerceAtLeast(0)) {
                            child.place(0,-overlap)
                        }
                    }) { visual(Part.Sticker,width) }
                }
                Spacer(Modifier.height(if (solo && cut != null) 0.dp else if (main == Part.Photo) 10.dp else 3.dp))
                note(Modifier.fillMaxWidth())
            }
        }
    }
}

private fun imageIsWide(image: ImageBitmap?) = image != null && image.width > image.height * 1.2f

private fun landValue(u: Float, a: Float,b: Float,c: Float,d: Float,e: Float) = when {
    u < .32f -> mix(a,b,u/.32f)
    u < .72f -> mix(b,c,(u-.32f)/.4f)
    u < .88f -> mix(c,d,(u-.72f)/.16f)
    else -> mix(d,e,(u-.88f)/.12f)
}

@Composable
private fun BoxScope.TapedPhoto(image: ImageBitmap?, solo: Boolean) {
    Box(Modifier.fillMaxSize().padding(horizontal=if (solo) 0.dp else 7.dp,vertical=if (solo) 0.dp else 3.dp)
        .shadow(2.dp,RoundedCornerShape(1.dp)).background(Color.White).padding(5.dp)) {
        if (image != null) Image(
            image, null, Modifier.fillMaxSize().background(Color(0xfff2eee6)),
            contentScale = com.yujian.ai.ui.recorddate.paperPhotoScale,
        )
        else Box(Modifier.fillMaxSize().background(Color(0xfff2eee6)))
    }
    Canvas(Modifier.fillMaxWidth(.4f).height(18.dp).align(Alignment.TopCenter).offset(y = (-5).dp).rotate(-6f)) {
        val tape = Path().apply {
            moveTo(0f,0f)
            lineTo(size.width,0f)
            for (i in 1..12) lineTo(size.width-if (i%2==0) 0f else 3f,size.height*i/12)
            lineTo(0f,size.height)
            for (i in 11 downTo 0) lineTo(if (i%2==0) 0f else 3f,size.height*i/12)
            close()
        }
        drawPath(tape,Color(0xb2c0e6d9))
    }
}
