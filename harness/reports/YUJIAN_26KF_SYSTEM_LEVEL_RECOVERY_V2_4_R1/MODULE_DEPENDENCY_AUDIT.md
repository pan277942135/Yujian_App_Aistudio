# F0-01 Module Dependency Audit

Extracted from each Android module build.gradle.kts at source baseline 365b282388b9794bbd2ef1369b0ba7151286c2bf. These are Gradle project dependencies; callback edges are listed separately.

| Module | Project dependencies |
|---|---|
| recognition-domain | none |
| recognition-runtime | recognition-domain |
| waterlight-renderer | recognition-domain, recognition-runtime |
| application-core | recognition-domain |
| recognition-ui | application-core, recognition-domain, recognition-runtime, waterlight-renderer |
| recognition-result-components | application-core, recognition-domain, recognition-runtime, recognition-ui |
| recognition-result-ui | application-core, recognition-domain, recognition-runtime, recognition-ui, recognition-result-components |
| app | application-core, recognition-domain, recognition-runtime, waterlight-renderer, recognition-ui, recognition-result-ui |

Observed recognition calls:
- app owns YujianApp orchestration and calls recognition-ui screens, application-core pipeline/runtime, recognition-runtime tracker/controller types, and result UI route.
- recognition-ui calls application-core detector/classifier/SlimSAM façade and recognition-runtime stage/gate/controller.
- recognition-result-components depends on recognition-ui for shared recognition/session types.
- recognition-result-ui consumes recognition-result-components and recognition-ui result/session contracts.
- Evidence recorder/exporter currently live in recognition-ui and are called by app/result presentation.

No project dependency cycle appears in the declared Gradle graph. The dependency graph does not prove runtime ownership; see STATE_OWNERSHIP_MATRIX.md.
