# L7 Evidence & Device Runtime Audit

Source baseline: 365b282388b9794bbd2ef1369b0ba7151286c2bf.

RecognitionSessionEvidenceRecorder owns attempt-scoped diagnostic rows and visual captures. PixelCopy drain uses a deadline and condition wait; RecognitionEvidenceZipExporter bounds logcat collection, trace byte counts, frame bytes, and output integrity metadata. Native lifecycle events carry run/session/attempt identity, state, monotonic time, buffer sizes, and a process memory sample where available.

No API36 Emulator executable/system image or physical device is present in this environment; adb is installed but reports no devices. Therefore no current Native Heap, RSS/PSS, swap, model timing, crash, ANR, LMK, Mask, AUTO, Result, PixelCopy, or ZIP runtime evidence can be asserted.

Historical run values remain HISTORICAL and are not reclassified as current. A debug APK may be built if dependencies resolve, but packaging alone is not runtime evidence.

Status: SOURCE_AUDITED; DEVICE_RUNTIME NOT_RUN.
