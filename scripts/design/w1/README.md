# Aistudio W1 contract checks

The Aistudio W1 job checks the three frozen envelope/profile pairs and the NH01
adapter. These are read-only checks. They grant no page publication permission
and provide no native, visual, browser or device acceptance.

The W1 validator, its 16 regression tests, both adapters and the Python dependency
pins come from `pan277942135/Yujian_App@38e7230dfe6e5409c511bd41386d5f3af3cf0d56`
under `scripts/design/`. Only the validator's local root and its test import path
are adjusted here. Aistudio keeps this copy under `w1/` independently of the
generic Design Manager publishing tools. The upstream validator identifier
inside the original schema envelopes stays fixed. No W2 resources, site
deployment, project state or validation results are imported.

Run from the Aistudio repository root with Python 3.12.

```sh
python -m pip install -r scripts/design/requirements_nh01_cloud.txt PyYAML==6.0.3
python scripts/validate_control_plane_admission.py
python -m unittest discover -s scripts/design/tests -p 'test_page_responsive_contract.py' -v
python scripts/design/w1/validate_page_responsive_contract.py --expected-source-sha "$(git rev-parse HEAD)"
python scripts/design/validate_nh01_responsive_layout_contract_v2.py
```

The separate Normal Home gate uses the original manifest from Aistudio commit
`9d8ce133a7263a5990f241d42f406dd16019070d` at
`app/src/main/assets/normal_home_runtime_v1/config/runtime_manifest.json`.
Its archived bytes and the F03 JPEG retained in androidTest are checked against
their original hashes. Neither fixture belongs in the production app assets.
