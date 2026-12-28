# Changelog

## v0.1.1 - 2026-12-29

### Added

- Host-enabled `eval` CLI lane, JSON/str/list stdlib (`json-encode`,
  `str-upper`, `range`, …), `list-map`/`list-filter`/`list-fold` higher-order
  built-ins, immutable maps, host I/O built-ins, `(require :reload)`, and REPL
  `:save`/`:open`/`:test`/`:undo` with a streaming `--json` NDJSON mode.

### Fixed

- **The CLI reported failures as success.** `eval`, `type`, `hash` and
  `format` returned prose with no success bit, so the process exited `0` on a
  parse, elaboration, type, or evaluation error and anything gating on `$?`
  saw green. They return a `Verdict { ok, text }` now, mapped to an exit
  status by the CLI: `0` accepted, `1` expression or command failed, `2` the
  stdout write failed. An `eval` with no operand stopped being reported as an
  unknown verb.
- **Parse errors were rendered in five places and never named the grammar.**
  `parse_error_text` (parser.blood) is the single renderer for the CLI, the
  pure REPL and the host REPL alike, and the one shape a newcomer reaches for
  first — infix `2 + 3` — is now told the surface grammar is prefix
  S-expressions with hyphenated stdlib names.
- MCP `tools/call` returns a JSON-RPC error object for a failed verdict
  instead of a green `result` whose text starts with "error".
- The built `bloodunison` binary is gitignored; it is build output, not a
  source file.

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
