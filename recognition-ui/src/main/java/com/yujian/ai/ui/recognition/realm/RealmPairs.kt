package com.yujian.ai.ui.recognition.realm

import com.yujian.ai.recognition.ui.BuildConfig

/** Immutable R26.2 pairs. Never repoint an archived key at newer artwork. */
internal object RealmPairs {
    val active get() = com.yujian.ai.ui.recognition.v3.V131.available || BuildConfig.DEBUG && BuildConfig.R262 && BuildConfig.R262_SCENES && BuildConfig.R14_REALM
    val scenes = listOf(
        FishRealmScene("r262_valley", 1, "溪谷天光", "v10/Yujian_Valley_Reveal.png",
            "b5b15f7e49335d199dbf7c71b65865348e61d8ecf97ce10033fc8ccd739bee92", 1024, 1536, 1,
            0.5f, 0.15f, "upper_left", "light") to
            FishRealmScene("r262_valley_b", 1, "溪谷天光", "v10/Yujian_Valley_BFace.png",
            "06aa772ed6f6de8455f34e3a30f19ece13ec776624150ddd5d6add5cea520614", 1254, 1254, 1,
            0.5f, 0.3f, "upper_left", "light"),
        FishRealmScene("r262_alpine", 1, "雪峰蓝湖", "v10/Yujian_Alpine_Reveal.png",
            "3610bfe84dd1f9c9344ba99b0c324370e307cbdc194f297e3ce52c4ca5d3c475", 1024, 1536, 1,
            0.5f, 0.15f, "upper_left", "light") to
            FishRealmScene("r262_alpine_b", 1, "雪峰蓝湖", "v10/Yujian_Alpine_BFace.png",
            "c18bbce1bbca091723a1280ae5ef01eefb88178d4c442510f24795abcd78d487", 1254, 1254, 1,
            0.5f, 0.19f, "upper_left", "light"),
        FishRealmScene("r262_reeds", 1, "芦湾落金", "v10/Yujian_Reeds_Reveal.png",
            "b11712a95c9c1be68c16f5f8bfcce397e360bf18e7b8b1d342059f97c2092c40", 1024, 1536, 1,
            0.14f, 0.15f, "upper_left", "light") to
            FishRealmScene("r262_reeds_b", 1, "芦湾落金", "v10/Yujian_Reeds_BFace.png",
            "15ad038bd96799acf160510db514c69f693d36876363673daa203a0865b1393d", 1254, 1254, 1,
            0.5f, 0.32f, "upper_left", "light"),
        FishRealmScene("r262_lotus", 1, "荷塘听雨", "v10/Yujian_Lotus_Reveal.png",
            "0a27c977f7807092ea93804de74f9743a203203dbaa15100b565afab2f312668", 1024, 1536, 1,
            0.18f, 0.15f, "upper_left", "light") to
            FishRealmScene("r262_lotus_b", 1, "荷塘听雨", "v10/Yujian_Lotus_BFace.png",
            "f2252585e7fa3d436d43d8cc8fc22d4587e735047500215fcbb0b7af09287daa", 1254, 1254, 1,
            0.5f, 0.34f, "upper_left", "light"),
        FishRealmScene("r262_moon", 1, "月照石潭", "v10/Yujian_Moon_Reveal.png",
            "148f0aceeb071bd087d8bae02aa9341e8ffbc91b8d0e8fada2fda816346a80c6", 1024, 1536, 1,
            0.5f, 0.15f, "upper_left", "dark") to
            FishRealmScene("r262_moon_b", 1, "月照石潭", "v10/Yujian_Moon_BFace.png",
            "a659feb153b445883f63246e3c6d9c30eed3f67e8590cdd8c129192905610191", 1254, 1254, 1,
            0.5f, 0.19f, "upper_left", "dark"),

    )
    fun back(scene: FishRealmScene) = scenes.singleOrNull { it.first == scene }?.second

    fun crop(scene: FishRealmScene, width: Int, height: Int, w: Float, h: Float): FishRealmCropRect {
        val scale = maxOf(w / width, h / height)
        val cw = minOf(width.toFloat(), w / scale)
        val ch = minOf(height.toFloat(), h / scale)
        return FishRealmCropRect((width - cw) * scene.anchorX, (height - ch) * scene.anchorY, cw, ch)
    }
}
