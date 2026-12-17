Optional VisualDiagnostics assets.

MASTER_REFERENCE.png
  If present at assets/diagnostics/MASTER_REFERENCE.png (exactly 841x1870), the on-device
  exporter performs the frozen-master quantitative comparison (07_MASTER_COMPARISON).
  It is intentionally NOT bundled when the master binary is unavailable in the source tree;
  the exporter then records MASTER_COMPARISON = NOT_EXECUTED instead of fabricating a reference.

  It can also be pushed at runtime to:
    /data/data/<applicationId>/files/visual_diagnostics/MASTER_REFERENCE.png

shaders/diag_background_layers_v1.agsl
  Diagnostic-only staged reconstruction for L0/L1/L2. The frozen production shader
  kf00/ag22/shaders/aqua_glass_v22.agsl is SHA-pinned by AquaGlassFrozenAssetsTest and is
  not modified. L3 always comes from the real materialised production B0.
