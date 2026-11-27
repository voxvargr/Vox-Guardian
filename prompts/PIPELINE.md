$spec = @'
PLACEHOLDER_SPEC
'@
# Actual spec copied separately; this file documents the pipeline.
# Pipeline: prompts/*.md -> tools/lmstudio_client.js -> outputs/<milestone>/<step>.txt -> reviewed code into app/
# Model: qwen3-coder-30b-a3b-instruct via LM Studio localhost:1234 (also available: gpt-oss-20b, qwen3.8-27b, qwen3-4b-instruct-2507)
# Each prompt is self-contained: role + spec digest + task + strict output format.
# Review rule: LM output gets pasted into the repo only after Lumo reviews it against the spec
# (licensing, no-telemetry, defensive-only constraints).
