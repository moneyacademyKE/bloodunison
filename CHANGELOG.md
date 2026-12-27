# Changelog

## v0.1.0 - 2026-12-27

Initial native Blood (`v0.0.23`) port of `gleamunison` with full `bankai` dependency parity.

### Added
- **Compiler & Runtime:** `lexer`, `parser`, `ast`, `formatter`, `elaborate`, `elab_types`, `unify`, `inference`, `typecheck`, `type_pretty`, `effects`, `effect_evidence`, `evidence`, `lower`, `eval`, `pipeline`, `repl`, `test_runner`, `source_budget`, `cancellation`.
- **Content-Addressed Store & Sync:** `identity`, `definition_refs`, `namespace`, `codebase`, `codebase_index`, `codebase_graph`, `store`, `store_deps`, `store_log`, `store_report`, `branch_scope`, `dependency_snapshot`, `patch`, `manifest`, `pkg`, `publication`, `publication_index`, `sync`, `verify`, `genesis`.
- **Trust, Governance & Agent Surface:** `trust`, `turnstile`, `sandbox_policy`, `agent_surface`, `generation_loop`, `mcp_session`, `mcp_tools`, `lsp`, `sap`, `codecs`, `transcript`, `transcript_json`, `run_ref`.
- **Bankai Parity & Extended CLI:** `rank`, `rank_bm25`, `llm`, `llm_budget`, `llm_controls`, `llm_wire`, `metrics`, `config`, `cli_ext` wired into `main.blood`.
- **Documentation:** `README.md`, `CHANGELOG.md`, `docs/ARCHITECTURE.md`, and port receipts in `docs/`.

### Verification
- `65` `.blood` files, `32,307` total lines (`wc -l *.blood`).
- `497/497` tests passing.
- Built `684 KB` native `arm64` binary at `bloodunison` (`v0.1.0`).
