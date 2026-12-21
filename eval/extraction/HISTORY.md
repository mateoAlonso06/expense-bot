# Extraction eval history

One row per recorded run (`EVAL_RECORD=true`), oldest first. Compare rows only when the dataset version is the same: a new or changed case changes it.

## Decisions

- **2026-12-21, #45: switch from `gpt-4o-mini` to `gpt-6-luna`, reasoning `none`, temperature 0.** OpenAI shuts `gpt-4o-mini` down on 2027-01-14 and recommends `gpt-6-luna`. With the same dataset it read 60/60 amounts and 48/49 categories, faster (2339 ms against 3094 ms) and at a lower price per token. The prompt changed between the two runs (`f5f72bd7` to `eafe2c24`), so the difference is not only the model's. `uber-correction`, until then an accepted failure of `gpt-4o-mini`, passes.

## Runs

| Run | Model | Temperature | Extractor | Dataset | Amount | Category | Other fallback | Avg latency | Note |
|---|---|---|---|---|---|---|---|---|---|
| [2026-11-18_1605_gpt-4o-mini_c6912c6a](runs/2026-11-18_1605_gpt-4o-mini_c6912c6a/report.md) | gpt-4o-mini | 0.0 | `c6912c6a` | `b6ee3327` (37) | 100.0% | 88.2% | 6.5% | 1108 ms | Baseline before #11 and #13 |
| [2026-11-19_1230_gpt-4o-mini_14e411ba](runs/2026-11-19_1230_gpt-4o-mini_14e411ba/report.md) | gpt-4o-mini | 0.0 | `14e411ba` | `1b966855` (46) | 100.0% | 86.4% | 4.9% | 1127 ms | #11: missing and ambiguous amounts in prompt and dataset |
| [2026-11-23_1535_gpt-4o-mini_0f27b976](runs/2026-11-23_1535_gpt-4o-mini_0f27b976/report.md) | gpt-4o-mini | 0.0 | `0f27b976` | `f438a41b` (54) | 85.2% | 83.0% | 6.8% | 1442 ms | #13: correction cases and prompt rules |
| [2026-11-23_1805_gpt-4o-mini_66379635](runs/2026-11-23_1805_gpt-4o-mini_66379635/report.md) | gpt-4o-mini | 0.0 | `66379635` | `f438a41b` (54) | 96.3% | 87.2% | 4.5% | 2121 ms | P3: intent classifier + focused prompts |
| [2026-11-23_1939_gpt-4o-mini_bd8cc4e4](runs/2026-11-23_1939_gpt-4o-mini_bd8cc4e4/report.md) | gpt-4o-mini | 0.0 | `bd8cc4e4` | `f438a41b` (54) | 100.0% | 85.1% | 4.5% | 1900 ms | P3: reference never goes in the correction description |
| [2026-12-14_1002_gpt-4o-mini_4bf5ad9f](runs/2026-12-14_1002_gpt-4o-mini_4bf5ad9f/report.md) | gpt-4o-mini | 0.0 | `4bf5ad9f` | `06b95d1d` (60) | 95.0% | 81.6% | 4.3% | 2387 ms | #46: several purchases per message |
| [2026-12-14_1717_gpt-4o-mini_9dd77c36](runs/2026-12-14_1717_gpt-4o-mini_9dd77c36/report.md) | gpt-4o-mini | 0.0 | `9dd77c36` | `06b95d1d` (60) | 93.3% | 81.6% | 2.2% | 2800 ms | #46: amount rules as ordered steps |
| [2026-12-21_1431_gpt-4o-mini_f5f72bd7](runs/2026-12-21_1431_gpt-4o-mini_f5f72bd7/report.md) | gpt-4o-mini | 0.0 | `f5f72bd7` | `06b95d1d` (60) | 95.0% | 71.4% | 10.9% | 3094 ms | #46: total wins over items, single-amount step |
| [2026-12-21_1536_gpt-6-luna_eafe2c24](runs/2026-12-21_1536_gpt-6-luna_eafe2c24/report.md) | gpt-6-luna | 0.0 | `eafe2c24` | `06b95d1d` (60) | 100.0% | 98.0% | 2.2% | 2339 ms | #45: gpt-6-luna, reasoning none |
