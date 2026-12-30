"""Lossless originals, registered previews and explicit regions in preview pixels."""

from PIL import Image, ImageChops, ImageStat


def require(condition, message):
    if not condition:
        raise ValueError(message)


def pixels(image, box):
    x, y, right, bottom = box
    require(
        all(type(i) is int for i in box)
        and 0 <= x < right <= image.width
        and 0 <= y < bottom <= image.height,
        "invalid ROI",
    )
    return image.crop(box)


def register(image, box, width, size, padding):
    pixels(image, box)
    x, y, right, bottom = box
    require(
        0 < width <= size[0] <= 8192 and 0 < size[1] <= 8192 and 0 <= padding <= size[0] - width,
        "invalid canvas",
    )
    k = (right - x) / width
    require(bottom - y <= k * (size[1] - padding), "clipped target")
    return image.transform(
        tuple(size),
        Image.Transform.AFFINE,
        (k, 0, x - padding * k, 0, k, y - padding * k),
        Image.Resampling.BILINEAR,
    )


def render(src, target, cfg, reference=False):
    with Image.open(src) as im:
        require(im.format == "PNG", "expected original PNG")
        image = im.convert("RGB")
    g = cfg.get("registration")
    if g:
        prefix = "reference" if reference else "screen"
        require(list(image.size) == g[prefix + "_size"], "viewport mismatch")
        image = register(image, g[prefix + "_box"], g["width"], g["canvas"], g["padding"])
    image.save(target, compress_level=1)


def mask_for(image, cfg):
    regions = cfg.get("include")
    mask = Image.new("L", image.size, 0 if regions else 255)
    for boxes, value in [(regions or [], 255), (cfg.get("exclude", []), 0)]:
        for box in boxes:
            pixels(image, box)
            mask.paste(value, box)
    return mask


def mean(image):
    return sum(ImageStat.Stat(image).mean) / 3


def luma(image):
    return sum(a * b for a, b in zip(ImageStat.Stat(image).mean, (0.2126, 0.7152, 0.0722)))


def compare(out, cfg, previous, hot=False, direction=None):
    ref, before, current, last = [
        Image.open(p).convert("RGB")
        for p in [out / "reference.png", out / "before.png", out / "current.png", previous]
    ]
    require(len({im.size for im in (ref, before, current, last)}) == 1, "viewport mismatch")
    delta = ImageChops.difference
    roi, anchor = cfg["roi"], cfg["anchor"]
    mask = mask_for(ref, cfg)
    require(pixels(mask, roi).getextrema() == (255, 255), "masked measurement")
    drift = mean(pixels(delta(before, current), anchor))
    require(drift <= cfg["anchor_max_mae"], "wrong sample, crop or state")
    change = mean(pixels(delta(current, last), roi))
    signed = luma(pixels(current, roi)) - luma(pixels(last, roi))
    if hot:
        require(change > cfg["noise_mae"] >= 0, "unchanged frame or signal below noise")
        if direction:
            require(signed * direction > cfg.get("noise_y", 0) >= 0, "opposite brightness response")
    residual = delta(ref, current)
    diff = residual.point(lambda x: min(x * 4, 255))
    diff.paste((128, 128, 128), (0, 0, *diff.size), ImageChops.invert(mask))
    diff.save(out / "diff.png", compress_level=1)
    return {
        k: round(v, 5)
        for k, v in {
            "锚区偏差": drift,
            "较上帧变化": change,
            "较上帧亮度变化": signed,
            "修改前距冻结稿 MAE": mean(pixels(delta(ref, before), roi)),
            "当前距冻结稿 MAE": mean(pixels(residual, roi)),
            "当前亮度": luma(pixels(current, roi)),
            "冻结稿亮度": luma(pixels(ref, roi)),
            "灰区百分比": 100 * (1 - ImageStat.Stat(mask).mean[0] / 255),
        }.items()
    }
