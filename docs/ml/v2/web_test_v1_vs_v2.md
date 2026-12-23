# web_test: v1 vs v2

74 internet photos collected by hand (never trained on). Each model uses its own thresholds from its model_meta.json, and photos are prepared like the app does.

| model | created (UTC) | τ | δ | sha256 |
|---|---|---|---|---|
| v1 | 2026-11-28T15:52:32Z | 0.85 | 0.15 | `615e25fcfe9b` |
| v2 | 2026-11-28T19:44:45Z | 0.60 | 0.15 | `603f27fca118` |

**Accuracy with the crop chosen (what the farmer picks in the app)**

| class | n | v1 | v2 |
|---|---|---|---|
| `wheat_healthy` | 18 | 88.9% | 88.9% |
| `wheat_brown_rust` | 19 | 100.0% | 100.0% |
| `wheat_yellow_rust` | 19 | 5.3% | 57.9% |
| `cotton_leaf_curl` | 18 | 83.3% | 88.9% |
| **all photos** | 74 | **68.9%** | **83.8%** |
| mean of classes | | 69.4% | 83.9% |

**What the app does (normal rule: answer only if p ≥ τ and margin ≥ δ)**

| class | model | app answers | answers right | confident wrong | most common mistake |
|---|---|---|---|---|---|
| `wheat_healthy` | v1 | 50.0% | 100.0% | 0 | wheat_brown_rust |
| `wheat_healthy` | v2 | 77.8% | 85.7% | 2 | wheat_brown_rust |
| `wheat_brown_rust` | v1 | 100.0% | 100.0% | 0 |  |
| `wheat_brown_rust` | v2 | 100.0% | 100.0% | 0 |  |
| `wheat_yellow_rust` | v1 | 78.9% | 0.0% | 15 | wheat_brown_rust |
| `wheat_yellow_rust` | v2 | 78.9% | 53.3% | 7 | wheat_brown_rust |
| `cotton_leaf_curl` | v1 | 77.8% | 100.0% | 0 | cotton_healthy |
| `cotton_leaf_curl` | v2 | 83.3% | 100.0% | 0 | cotton_bacterial_blight |
| **all** | v1 | 77.0% | 73.7% | 15 | |
| **all** | v2 | 85.1% | 85.7% | 9 | |

**Wheat with the rust safety rule** (rust on top and the other rust runner-up, or p < 0.85: show "Wheat rust (likely X)" with combined rust advice)

| class | model | n | correct | wheat rust (combined advice) | retake | wrong |
|---|---|---|---|---|---|---|
| `wheat_healthy` | v1 | 18 | 9 | 0 | 9 | 0 |
| `wheat_healthy` | v2 | 18 | 12 | 0 | 4 | 2 × wheat rust |
| `wheat_brown_rust` | v1 | 19 | 13 | 6 | 0 | 0 |
| `wheat_brown_rust` | v2 | 19 | 2 | 17 | 0 | 0 |
| `wheat_yellow_rust` | v1 | 19 | 0 | 13 | 4 | 2 × wheat_brown_rust |
| `wheat_yellow_rust` | v2 | 19 | 0 | 15 | 4 | 0 |
