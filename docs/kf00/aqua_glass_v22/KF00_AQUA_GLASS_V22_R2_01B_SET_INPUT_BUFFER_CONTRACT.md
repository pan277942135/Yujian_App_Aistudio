# KF00 Aqua Glass V2.2 — R2-01B `RuntimeShader.setInputBuffer` API Contract Evidence

Date: 2026-12-16 (UTC)
Scope: KF00 Aqua Glass V2.2 R2 FINAL CLOSURE, item R2-01B.
Status: **DOCUMENTED — NOT CHANGED IN CODE. Current production binding stays `setInputShader`.**

## 1. Question

R2-01B asked to verify the real `RuntimeShader.setInputBuffer` API contract and data
requirements before adopting it for the 19 raw maps, to separate an API limitation from an
implementation defect, and not to claim adoption unless it is actually used.

## 2. API facts (from the Android SDK, API level 33+, `android/graphics/RuntimeShader`)

Source of truth checked in this environment:

- `/opt/android-sdk/platforms/android-35/data/api-versions.xml`:
  `<method name="setInputBuffer(Ljava/lang/String;Landroid/graphics/BitmapShader;)V"/>`
  inside `<class name="android/graphics/RuntimeShader" since="33">`.
- Android reference (`developer.android.com/reference/android/graphics/RuntimeShader`):

  > `public void setInputBuffer(String shaderName, BitmapShader shader)`
  > Added in API level 33.
  > Assigns the uniform shader to the provided shader parameter. If the shader program does not
  > have a uniform shader with that name then an `IllegalArgumentException` is thrown. Unlike
  > `setInputShader` this method returns samples directly from the bitmap's buffer. This means
  > that there will be no transformation of the sampled pixels, such as colorspace conversion or
  > alpha premultiplication.

- `setInputShader(String, Shader)` (API 33) takes any `Shader` and **does** apply the normal
  colorspace conversion and alpha premultiplication for sampled pixels.

### Contract summary

| Property | `setInputShader` (current production) | `setInputBuffer` |
|---|---|---|
| Parameter type | `android.graphics.Shader` (here `BitmapShader`) | `android.graphics.BitmapShader` only |
| Uniform must be declared | `uniform shader <name>;` | same `uniform shader <name>;` |
| Sampling of pixel values | colorspace conversion + alpha premultiplication applied | raw buffer sample, no conversion, no premultiply |
| Error if name missing/type wrong | `IllegalArgumentException` | `IllegalArgumentException` |
| API level | 33 | 33 |
| Buffer format / stride | 由 `Bitmap` 自身决定 (ARGB_8888) | 同左：reads the `Bitmap` backing buffer directly; no separate stride parameter exists in the Java API |

### What the API does **not** offer

There is no `setInputBuffer(String, ByteBuffer/int stride/width/height)` overload in API 33–36.
The only buffer-level input is a `BitmapShader` wrapping an `android.graphics.Bitmap`; the
"buffer" is the Bitmap's own backing store (size/stride determined by the Bitmap). So the
"buffer creation / format / width-height stride" requirements reduce to: the 19 raw maps are
decoded to `ARGB_8888`, `inScaled=false`, `inDensity=0`, dimensions matching
`asset_manifest.json` `size_px`, and wrapped as `BitmapShader(bitmap, CLAMP, CLAMP)` (LINEAR
filtering is the Paint/shader default filter; the shader itself only calls `.eval()`).

## 3. Current KF00 production binding

`AquaGlassOptics.kt` binds the 19 raw maps (4 background + 3 wave + 3 frame + 9 bubble) plus
the content inputs (`uUnder`, `uBackground`) with `setInputShader(name, BitmapShader(bitmap,
CLAMP, CLAMP))` — 20 `BitmapShader` set sites in `AquaGlassOptics.kt`.

Why not `setInputBuffer` now: the image content of every one of the 19 raw maps is
**sRGB-encoded data** (`float3(uField.eval(...).rgb)` etc. in the four `.agsl` files read the
pixel values as authored; the manifest marks them `mode: RGB`). Switching the 19 raw-data
uniforms to `setInputBuffer` would return *unpremultiplied raw* samples while `setInputShader`
returns the same `.rgb` values after the standard transform. That is a deliberate behaviour
change that cannot be validated off-device, and the raw maps here are all `RGB` (opaque,
no alpha) so premultiplication is the identity; the only difference would be colorspace
conversion (sRGB→shader working space) applied by `setInputShader`.

Adopting `setInputBuffer` without a device A/B measurement would change the colour pipeline
without evidence and risks deviating from the frozen pack reference. Therefore:

- **Decision**: R2-01B is documented, not adopted. `setInputShader` remains the production
  binding for all 20 inputs.
- **API limitation vs implementation defect**: the API is not limited — `setInputBuffer` is a
  real API 33+ call and its contract is clear (see table). The choice not to use it is a
  pipeline decision, not an API gap.

## 4. Minimal alternative if raw-buffer sampling is later required

If a future stage needs guaranteed byte-exact raw sampling (e.g. to compare against CPU
reference or a lookup of encoded values), the minimal change is:

1. Keep the same 19 bindings in `AquaGlassRawMapTable`.
2. Add a per-binding boolean `preferRawBuffer` on the table row (default `false`).
3. In `AquaGlassOptics.kt` bind `shader.setInputBuffer(name, BitmapShader(bitmap, CLAMP,
   CLAMP))` only for rows with `preferRawBuffer == true`; all others stay `setInputShader`.
4. Add an instrumented A/B test on a real GPU device that renders the same card with both
   bindings and asserts the pixel delta ≤ 1/255 for RGB raw maps (or records the delta as
   evidence). Without that device evidence the flag must stay `false`.

This alternative is a plan only; it is **not implemented** in this round and nothing in this
document claims `setInputBuffer` is used in production.

## 5. Evidence files

- SDK: `/opt/android-sdk/platforms/android-35/data/api-versions.xml` (line 20193).
- Reference: https://developer.android.com/reference/android/graphics/RuntimeShader
- Shader uniform declarations: `app/src/main/assets/kf00/ag22/shaders/*.agsl`
  (aqua_glass_v22: uField, uSun, uFlow, uNormals; wave_frost_v22: uUnder, uWaveMaterial,
  uWaveNormal, uWaveDepth; hero_optics_v22: uUnder, uFrameMaterial, uFrameNormal, uFrameTint;
  bubble_refraction_v22: uBackground, uNormal, uMaterial, uTransmissionDark).
- Manifest: `app/src/main/assets/kf00/ag22/asset_manifest.json` — 19 rows with role containing
  "raw data", `mode: RGB`.
- Binding sites: `app/src/main/java/com/yujian/ai/ui/home/aquaglass/AquaGlassOptics.kt`
  (`setInputShader` with `BitmapShader(..., Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)`).
