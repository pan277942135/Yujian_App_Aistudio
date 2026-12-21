# V3.2 timing report

| Measurement | Evidence |
|---|---|
| S→O, shallows | DB historical 3600 ms |
| S→O, deep | DB historical 3670 ms |
| T0→O, SwiftShader | Historical 7900–8075 ms |

These clocks have different start points. Preserve T0, G and O and record actual stage execution and GPU presentation separately. SwiftShader results do not establish Huawei ARM64 device latency. No animation budget was shortened and no render receipt was synthesized. Device acceptance remains SIX_SECOND_DEVICE_VALIDATION_PENDING.
