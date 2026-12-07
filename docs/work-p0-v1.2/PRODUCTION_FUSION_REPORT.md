# Production fusion report

The pinned Fish-Mask implementation has already been partially ported into YuJian; this round did not duplicate those implementations or alter model assets.

| Capability | Current YuJian evidence | Runtime conclusion |
|---|---|---|
| SlimSAM image preprocessing | Row-streamed NCHW writer; parity test covers pixel-center resize, RGB normalization and padding. | JVM contract evidence; current device runtime not run. |
| Encoder identity/output checks | Model SHA, tensor metadata, finite scan and output receipts are in the production path. | API36 Native execution not run. |
| Decoder readiness/output checks | Decoder Session schema and smoke check exist; outputs are shape/finite checked. | Real Decoder/Mask not run this round. |
| Mask postprocess/quality | Production postprocessor and quality gate with focused parity tests. | No new real Mask evidence. |
| Contour geometry | Reference-port code and JVM parity test exist. | No current device-generated contour evidence. |
| Photo → path/gate → fish draw → result | Existing production stages and receipts remain in source. | Full production flow not instrumented on a device. |

Static source and common model asset SHA establish implementation/asset correspondence, not end-to-end capability. No fixed Mask, Fish Path, classification result or synthetic success was introduced.
