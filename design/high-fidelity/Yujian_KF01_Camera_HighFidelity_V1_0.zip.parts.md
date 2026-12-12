# KF01 V1.0 ZIP 分片校验

- 完整文件：`Yujian_KF01_Camera_HighFidelity_V1_0.zip`
- 完整字节数：`21715358`
- 完整 SHA256：`5504f171cc26067223fc21accb56a1452b0322cb6d442c605e89837f514e322c`
- 分片按编号顺序二进制拼接；拼接后 SHA256 必须一致。

| 分片 | 字节数 | SHA256 |
|---|---:|---|
| `Yujian_KF01_Camera_HighFidelity_V1_0.zip.part01` | 8000000 | `0bcee78d32b31897a98d74b843001a9f0e085ba10a4a3d7202e45d3a95882775` |
| `Yujian_KF01_Camera_HighFidelity_V1_0.zip.part02` | 8000000 | `258222536660add9930ab163177e940cea8ac66841520661ea7b5acd1428d1f2` |
| `Yujian_KF01_Camera_HighFidelity_V1_0.zip.part03` | 5715358 | `8599642c9029d63ccc64cd30197c464f4c594f43d4787cc03572f36585648db2` |

Windows（CMD）拼接：

```bat
copy /b Yujian_KF01_Camera_HighFidelity_V1_0.zip.part01+Yujian_KF01_Camera_HighFidelity_V1_0.zip.part02+Yujian_KF01_Camera_HighFidelity_V1_0.zip.part03 Yujian_KF01_Camera_HighFidelity_V1_0.zip
certutil -hashfile Yujian_KF01_Camera_HighFidelity_V1_0.zip SHA256
```
