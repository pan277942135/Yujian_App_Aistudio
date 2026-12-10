# R2.4 Huawei CMS-AL20 Device QA

This is the remaining user-side runtime check for the exact host-built candidate. No device run is recorded yet.

## APK identity

- Source: `fd91c071b4bde3fb2bb4bf8ba4e5fe6efb1b283e`
- APK: `app/build/outputs/apk/debug/app-debug.apk`
- SHA-256: `90d144c46c0522cd0b1b8573a6d2552a7ff47f2da37fe40c858e0b6a6b358b1c`
- Size: `172199048` bytes
- Package: `com.yujian.ai.uiv2`

Verify the downloaded file before installing. On a computer with Android Platform Tools:

```bash
sha256sum app-debug.apk
adb install -r app-debug.apk
adb shell monkey -p com.yujian.ai.uiv2 1
```

The reported digest must match the identity above. Record the phone model, Android version/API, app version, and install date.

## Production checks

1. Use a real fish photo and complete the normal recognition flow. Record whether photo framing, Orb activation, waterlight, fish outline, and gold completion render without a stall or crash.
2. Confirm the app reaches the full “识别结果” form without Orb disassembly or Glyph reveal. Check the photo, fish name, species-edit control, length, weight, location, notes, scrolling, and input interactions.
3. Change the species and at least one editable field. Save the catch, leave the result, reopen the saved catch, and verify the edited values persisted.
4. Export Evidence from the Result screen using the app’s existing export action. Keep the original ZIP unchanged. If the Processing export action is available in the same run, export that too.
5. Repeat recognition five times, including a same-photo repeat and a different fish/photo. Record any timeout, failed recognition, duplicate event, memory warning, or process restart. Stop a run if Android reports a crash or memory termination.

## Return for independent review

Provide the original Result Evidence ZIP and any Processing ZIP, plus the observations from the checks above. Include screenshots or a short screen recording for form visibility and save/readback if available. Do not edit ZIP contents or infer missing runtime events from the synthetic host fixture.

The reviewer will verify the ZIP’s session/attempt/photo identity, `slimsam_timing.jsonl`, stage event completeness, and whether the events support the reported timings. Real device runtime, model quality, timing, memory, visual behavior, and persistence remain `NOT_RUN` until these artifacts are reviewed.
