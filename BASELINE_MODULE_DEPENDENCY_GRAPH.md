# Mainline Android module dependency graph

Source tree at source lock: `38097b5c5a72beb4fe5d3f9a5a24e6d970e63336`.

Included Gradle modules (8): `:recognition-domain`, `:recognition-runtime`, `:waterlight-renderer`, `:application-core`, `:recognition-ui`, `:recognition-result-components`, `:recognition-result-ui`, `:app`.

Direct project dependencies (consumer → dependency):

- `:recognition-domain` → none
- `:recognition-runtime` → `:recognition-domain`
- `:waterlight-renderer` → `:recognition-domain`, `:recognition-runtime`
- `:application-core` → `:recognition-domain`
- `:recognition-ui` → `:application-core`, `:recognition-domain`, `:recognition-runtime`, `:waterlight-renderer`
- `:recognition-result-components` → `:application-core`, `:recognition-domain`, `:recognition-runtime`, `:recognition-ui`
- `:recognition-result-ui` → `:application-core`, `:recognition-domain`, `:recognition-runtime`, `:recognition-ui`, `:recognition-result-components`
- `:app` → `:application-core`, `:recognition-domain`, `:recognition-runtime`, `:waterlight-renderer`, `:recognition-ui`, `:recognition-result-ui`

```mermaid
graph TD
  recognition_domain
  recognition_runtime --> recognition_domain
  waterlight_renderer --> recognition_domain
  waterlight_renderer --> recognition_runtime
  application_core --> recognition_domain
  recognition_ui --> application_core
  recognition_ui --> recognition_domain
  recognition_ui --> recognition_runtime
  recognition_ui --> waterlight_renderer
  recognition_result_components --> application_core
  recognition_result_components --> recognition_domain
  recognition_result_components --> recognition_runtime
  recognition_result_components --> recognition_ui
  recognition_result_ui --> application_core
  recognition_result_ui --> recognition_domain
  recognition_result_ui --> recognition_runtime
  recognition_result_ui --> recognition_ui
  recognition_result_ui --> recognition_result_components
  app --> application_core
  app --> recognition_domain
  app --> recognition_runtime
  app --> waterlight_renderer
  app --> recognition_ui
  app --> recognition_result_ui
```

Topological order, dependencies first: `:recognition-domain` → `:application-core` → `:recognition-runtime` → `:waterlight-renderer` → `:recognition-ui` → `:recognition-result-components` → `:recognition-result-ui` → `:app`.

Validation: `scripts/ci/verify_android_module_boundaries.py` passed with 8 module boundaries, an acyclic dependency graph, 4 unchanged resources, and 668 production types verified.

No module cycle or duplicated production type was reported. The module dependency graph was parsed from the committed `settings.gradle.kts` and all module `build.gradle.kts` project edges.
