package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.ceil

data class ScanOwner(val session: String, val attempt: String, val image: String, val sha: String, val version: Long)

data class ScanViewport(
    val width: Float,
    val height: Float,
    val shutter: Offset = Offset(width / 2, height * 816.1f / 935),
    val diameter: Float = 99.27f * minOf(width / 420, height / 935),
    val safeTop: Float = 0f,
    val safeLeft: Float = 0f,
    val safeRight: Float = 0f,
    val promptHalfHeight: Float = 20f * height / 935,
) {
    val unit = minOf(width / 420, height / 935)
    val promptY = shutter.y - diameter / 2 - 19 * unit
    val window = Rect(0f, 0f, width, height)
    val protection = Rect(safeLeft, safeTop, width - safeRight, (promptY - promptHalfHeight).coerceIn(height * .1f, height))
}

/** Only an already verified same-frame union of all important regions can opt into cropping. */
data class ScanProtection(val owner: ScanOwner, val viewport: ScanViewport, val union: Rect, val fullWidthTop: Float,
                          val protectMotion: Boolean = false)

data class PhotoMatrix(val scale: Float, val offset: Offset) {
    fun map(px: Offset) = px * scale + offset
    fun inverse() = PhotoMatrix(1f / scale, -offset / scale)
}

/** No image identity or inference state. A pending preview can only preserve all pixels. */
internal data class PhotoPlane(
    val viewport: ScanViewport, val photo: Rect, val fadeStart: Float, val fadeEnd: Float,
    val trackRadius: Float = 0f, val clipRadius: Float = 0f,
    val fit: ScanFit? = null,
) {
    val outer get() = photo
    val unit = viewport.unit
    fun opacity(y: Float): Float {
        val t = ((y - fadeStart) / (fadeEnd - fadeStart)).coerceIn(0f, 1f)
        return 1 - t * t * (3 - 2*t)
    }
}

/** Immutable T0 geometry. A late segmentation result cannot choose another projection. */
class ScanProjection private constructor(
    val owner: ScanOwner,
    val viewport: ScanViewport,
    val sourceWidth: Int,
    val sourceHeight: Int,
    val photo: Rect,
    val fadeStart: Float,
    val fadeEnd: Float,
    val protection: ScanProtection?,
    val radius: Float = 0f,
    internal val fit: ScanFit? = null,
) {
    internal val framed get() = fit?.mode == ScanMode.FRAME || radius>0f
    internal val plane = PhotoPlane(viewport, photo, fadeStart, fadeEnd, radius,
        radius,fit)
    val unit get() = viewport.unit
    val sourceToWindow = PhotoMatrix(photo.width / sourceWidth, photo.topLeft)
    val windowToSource = sourceToWindow.inverse()
    val visible = photo.intersect(viewport.window)
    internal val exposure=photo.intersect(viewport.protection)
    internal val sourceWindow=Rect(windowToSource.map(exposure.topLeft),windowToSource.map(exposure.bottomRight))
    internal val coverage:Float? get() {
        val area=viewport.protection
        if (area.isEmpty || exposure.isEmpty || exposure.bottom>fadeStart+.001f) return null
        val round=plane.clipRadius
        // Exact for a wholly exposed rounded frame. With clipped corners, avoid
        // reporting a fraction without the intersection of the rounded geometry.
        if (round>0 && exposure!=photo) return null
        return ((exposure.width*exposure.height-(4f-Math.PI.toFloat())*round*round)/
            (area.width*area.height)).coerceIn(0f,1f)
    }
    internal val fillsWindow get() = coverage?.let { it>=.999999f }==true &&
        plane.clipRadius==0f && exposure.width>=viewport.protection.width-.001f &&
        exposure.height>=viewport.protection.height-.001f
    internal fun retains(region:Rect):Boolean {
        if (!region.isFinite || region.isEmpty || region.left<0 || region.top<0 ||
            region.right>1 || region.bottom>1) return false
        val box=map(region)
        if (box.left<exposure.left-.001f || box.right>exposure.right+.001f ||
            box.top<exposure.top-.001f || box.bottom>minOf(exposure.bottom,fadeStart)+.001f) return false
        val r=plane.clipRadius
        val x=maxOf(0f,r-minOf(box.left-photo.left,photo.right-box.right))
        val y=maxOf(0f,r-minOf(box.top-photo.top,photo.bottom-box.bottom))
        return x*x+y*y<=r*r+.0001f
    }
    val reason = if (protection != null) "VERIFIED_VIEW" else "PRESERVE_SOURCE"
    val normalizedPhoto = Rect(photo.left/viewport.width,photo.top/viewport.height,
        photo.right/viewport.width,photo.bottom/viewport.height)

    fun map(p: Offset) = sourceToWindow.map(Offset(p.x*sourceWidth,p.y*sourceHeight))
    fun map(bounds: Rect) = Rect(map(bounds.topLeft), map(bounds.bottomRight))
    fun mapRoi(roi: Rect, point: Offset) = map(roi.topLeft + Offset(point.x*roi.width, point.y*roi.height))
    fun accepts(key: ScanOwner, view: ScanViewport) = key == owner && view == viewport
    fun opacity(y: Float) = plane.opacity(y)
    internal fun framed(photo: Rect, protection: ScanProtection, radius: Float): ScanProjection {
        require(accepts(protection.owner,protection.viewport))
        val bottom=viewport.protection.bottom
        return ScanProjection(owner,viewport,sourceWidth,sourceHeight,photo,bottom,bottom+viewport.unit*24f,protection,radius,
            if (fit != null && radius == 0f) ScanFit.PROTECTED else null)
    }

    internal fun shrink(limit:Float):ScanProjection {
        if (!framed || limit>=radius) return this
        return ScanProjection(owner,viewport,sourceWidth,sourceHeight,photo,fadeStart,fadeEnd,
            protection,limit.coerceAtLeast(0f),fit)
    }

    internal fun safeRadius(left:Float,top:Float,right:Float,bottom:Float):Float {
        // Largest circle tangent to both edges that still contains this pixel.
        val x=(minOf(left,sourceWidth-right)*sourceToWindow.scale).coerceAtLeast(0f)
        val y=(minOf(top,sourceHeight-bottom)*sourceToWindow.scale).coerceAtLeast(0f)
        return minOf(radius,x+y+kotlin.math.sqrt(2f*x*y))
    }

    fun bounce(bounds: Rect, centroid: Offset): BounceLimit {
        val area = viewport.protection
        val box = map(bounds).translate(-area.topLeft)
        return R4WaveMath.bounceLimit(box, map(centroid) - area.topLeft, area.width, area.height, unit)
    }

    companion object {
        internal fun lock(owner: ScanOwner, view: ScanViewport, width: Int, height: Int,
                          box: Rect, fit: ScanFit): ScanProjection {
            val v = view.protection
            val free = minOf(box.left-v.left,v.right-box.right,box.top-v.top,v.bottom-box.bottom)
            val radius = if (fit.mode == ScanMode.FRAME)
                minOf(43f*v.width/694f,box.width*.109f,box.height*.112f,free*1.8f).coerceAtLeast(0f) else 0f
            return ScanProjection(owner,view,width,height,box,box.bottom,box.bottom+1f,null,radius,fit)
        }

        /** Bind an upright preview after its canonical image identity becomes available.
         * Callers verify the actual bitmap and generation, or the complete retry identity. */
        internal fun bind(owner: ScanOwner, width: Int, height: Int, plane: PhotoPlane): ScanProjection {
            require(width>0 && height>0 && !plane.photo.isEmpty && plane.photo.isFinite)
            require(owner.image.isNotBlank() && owner.sha.isNotBlank())
            require(plane.clipRadius==plane.trackRadius && plane.trackRadius>=0f)
            val expected=flow(owner,plane.viewport,width,height)
            val box=expected.photo
            require((box.topLeft-plane.photo.topLeft).getDistance()<.01f &&
                (box.bottomRight-plane.photo.bottomRight).getDistance()<.01f &&
                plane.trackRadius<=expected.radius+.001f && plane.fit?.mode==expected.fit?.mode &&
                plane.fadeStart==plane.photo.bottom && plane.fadeEnd==plane.fadeStart+1f)
            require(kotlin.math.abs(plane.photo.width*height/(plane.photo.height*width)-1f)<.0001f)
            return ScanProjection(owner,plane.viewport,width,height,plane.photo,plane.fadeStart,plane.fadeEnd,
                null,plane.trackRadius,plane.fit)
        }

        /** R26.2 operates on upright dimensions, independent of physical display density.
         * Without an exposure proof retain the whole frame inside the full bleed field. */
        fun flow(owner: ScanOwner, viewport: ScanViewport, width: Int, height: Int,
                 subjectSafe: Boolean? = null, proof: ScanProtection? = null): ScanProjection {
            require(width > 0 && height > 0)
            val area = viewport.protection
            if (subjectSafe == null) return ScanFraming.select(owner,viewport,width,height,proof)
            // Explicit legacy comparison vectors only. Production has no inferred crop.
            val ratio = width.toDouble() * 704 / (height * 420.0)
            val fill = subjectSafe && minOf(ratio,1/ratio) >= .925 && width >= 420 && height >= 704
            val scale = minOf(viewport.width/694f,viewport.height/1536f)
            val y = (viewport.height-1536*scale)/2 + 610*scale
            val maxHeight = maxOf(1f,area.height)
            val k = if (fill) minOf(area.width/width,maxHeight/height)
                else minOf(584f/width,1046f/height,694f/420)*scale
            val fit = minOf(k,area.width.coerceAtLeast(1f)/width,maxHeight/height)
            val w=width*fit
            val h=height*fit
            val top=(y-h/2).coerceIn(area.top,maxOf(area.top,area.bottom-h))
            val box=Rect(area.center.x-w/2,top,area.center.x+w/2,top+h)
            val radius=if(fill) 0f else minOf(43f*scale,w*.109f,h*.112f)
            return ScanProjection(owner,viewport,width,height,box,box.bottom,box.bottom+1f,null,radius)
        }

        internal fun preserve(viewport: ScanViewport, width: Int, height: Int): PhotoPlane {
            require(width > 0 && height > 0 && viewport.width > 0 && viewport.height > 0)
            // R25.4: restore 01046ee EXIF-upright full-photo safe-fit framing inside the
            // protected viewport area. Preserves 100% of the real photo without forced cropping;
            // surrounding space is filled by subject-aware AmbientPhotoExtension.
            val sy = viewport.height / 935f
            val area = viewport.protection
            val end = minOf(724 * sy, area.bottom)
            val base = (end - 36 * sy).coerceAtLeast(sy)
            val start = (end - 84 * sy).coerceAtLeast(0f)
            val top = area.top.coerceIn(0f, base * .9f)
            val availW = area.width.coerceAtLeast(1f)
            val availH = (base - top).coerceAtLeast(1f)
            val scale = minOf(availW / width, availH / height)
            val w = width * scale
            val h = height * scale
            val left = area.left + (availW - w) / 2f
            val photoTop = top + (availH - h) / 2f
            val photo = Rect(left, photoTop, left + w, photoTop + h)
            val from = when {
                photo.bottom <= start -> start
                photo.bottom >= end -> maxOf(start, end - 84 * sy)
                else -> ceil(photo.bottom - .0001f).coerceIn(start, end)
            }
            return PhotoPlane(viewport, photo, from, end)
        }

        fun create(owner: ScanOwner, viewport: ScanViewport, width: Int, height: Int,
                   proof: ScanProtection? = null): ScanProjection {
            require(width > 0 && height > 0 && viewport.width > 0 && viewport.height > 0)
            val area = viewport.protection
            val sy = viewport.height / 935f
            val end = minOf(724 * sy, area.bottom)
            val base = (end - 36 * sy).coerceAtLeast(sy)
            val start = (end - 84 * sy).coerceAtLeast(0f)
            val top = area.top.coerceIn(0f, base * .9f)
            val fullHeight = viewport.width * height / width
            if (proof != null && proof.owner == owner && proof.viewport == viewport &&
                proof.union.isFinite && !proof.union.isEmpty && proof.fullWidthTop.isFinite() &&
                proof.union.left >= 0 && proof.union.top >= 0 && proof.union.right <= 1 && proof.union.bottom <= 1 &&
                proof.fullWidthTop <= 0 && fullHeight + proof.fullWidthTop >= start &&
                fullHeight <= end + 48*sy && proof.fullWidthTop >= -24*sy) {
                val full = Rect(0f,proof.fullWidthTop,viewport.width,proof.fullWidthTop + fullHeight)
                val candidate = ScanProjection(owner,viewport,width,height,full,start,end,proof)
                val important = candidate.map(proof.union)
                if (important.top >= top && important.bottom <= start - 2*sy &&
                    important.left >= area.left && important.right <= area.right) return candidate
            }
            val plane = preserve(viewport, width, height)
            return ScanProjection(owner, viewport, width, height, plane.photo, plane.fadeStart, plane.fadeEnd, null)
        }
    }
}
