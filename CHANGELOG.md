# Changelog

## v0.2.3 - 2026-12-29

### Added

- **A batched caller can bind a reply to its input.** `repl --json` now accepts a JSON
  object line `{"id":<caller-id>,"expr":"..."}` alongside plain-string lines. The
  caller's `id` is echoed verbatim as the FIRST key of the record (string, number or
  `null` survive untouched), so a pipelined caller matches responses to requests without
  counting lines. Plain lines keep the v0.2.2 record shape byte for byte, and `--json`
  off still treats the same text as source.
- Tagged records split the two channels: `stdout` and `stderr` sit beside the existing
  `output`/`error` pair (stdout carries the value, stderr the diagnostic), and both are
  JSON-escaped so NDJSON framing is never corrupted. A tagged line whose `expr` is
  missing or empty gets a receipt against its own id instead of being evaluated, and a
  plain blank line stays silent while a tagged blank line is answered.
- The id rides through the resync path too: a stranded open bracket gets its
  `kind:incomplete` record carrying the caller's id, and the next form still evaluates.

## v0.2.2 - 2026-12-29

### Fixed

- **A stranded multi-line form no longer swallows the lines that follow it.** The REPL
  driver buffered input until a bracket closed or stdin reached EOF, so one mistyped
  open paren ate every subsequent form: three input lines produced ONE record, and a
  caller could not tell "never ran" from "ran and said nothing". repl_should_resync now
  gives the buffered text its own receipt (kind incomplete, ok:false) and treats the next
  net-zero-depth line as its own form. A line that itself opens depth still joins the
  buffer, so an intended multi-line form (define qd then 5)) is unaffected. Measured on
  the installed binary: (+ 1 / (+ 2 3) / (+ 3 4) yields 3 records (incomplete, 5, 7),
  :vars after a stranded form reports instead of vanishing, and a binding made before the
  stranded form survives it.
- Reaching EOF with an open buffer reports incomplete form abandoned instead of submitting
  half-written text to the parser as if it were a finished form.

## v0.2.1 - 2026-12-29

### Fixed

- **The type renderer no longer disguises an unknown as a solved variable.**
  `Type.TypeVar(-1)` -- the sentinel `Term.RefTo` emits when a name has no known
  type, and `Term.Apply` emits on an unresolvable application -- went through the same
  alphabet walk as a real binder, so `b` meant both "the second type variable" and
  "no idea". Negative indices now render as words: `-1` prints `?`, any other negative
  index prints `any`.
- **Stdlib builtins carry declared signatures.** `default_type_cache()` typed only 7
  names (`+ - * / < > concat`), so every other builtin fell through to unknown.
  `builtin_signature` now declares `str-upper` as `Text -> Text`, `json-encode` as
  `any -> Text`, `range` as `Int -> Int -> List`, and ten more -- each read off the
  argument guards in `eval_stdlib_ext` / `builtin_value` rather than guessed. Names whose
  result is not honestly expressible in this type language (`nth`, the `map-*` family,
  the higher-order `list-*` combinators, every host effect) stay absent and keep printing
  `?`, which is the truth rather than a lie with a letter on it.

### Added

- `builtin_signature` as the public seam for host-stdlib type declarations, and 4 tests
  pinning the renderer contract (unknown never prints as a binder; an unknown slot stays
  visible inside a function type) and the signature table.

### Notes

- `534/534` tests passing (`4` new), `blood check` ok. `eval` behaviour is unchanged:
  this release touches only what `type` *reports*, not what `eval` computes.

## v0.2.0 - 2026-12-29

### Added

- **The eval lanes accept the two spellings people type first.** `2 + 3` now folds to
  `(+ 2 3)`, with precedence (`*` and `/` bind tighter than `+`, `-`, `==`, `<`,
  `>`) and left associativity (`10 - 3 - 2` is `(10 - 3) - 2`), and `json.encode`
  resolves to the hyphenated definition `json-encode`. Juxtaposed application
  works at the head of an expression too, so `json.encode 1` is `(json-encode 1)`
  and `2 + 3 * 4` is `(+ 2 (* 3 4))`. `eval_surface.blood`
  (`parse_surface_expr`) does the fold over the token stream, so quotation,
  string atoms and admission refusals keep the lexer's existing behaviour
  instead of gaining a second copy of those rules.
- **A bare text result prints as itself.** `eval "json.encode 1"` emits `1`,
  pipeable into `jq`, rather than the quoted echo `"1"`. Text nested in a list or
  map still prints quoted, which is where the two renderings have to agree.
- CLI `eval`/`type`/`hash`, REPL plain lines and REPL `--json` lines all route
  through the surface pass.

### Scope

- `parse_string` stays the raw prefix grammar, and the source lanes (format, lsp,
  verify, pipeline, mcp_session) keep using it. Rewriting text in a lane that
  stores, hashes or reformats programs would move content addresses and reformat
  code nobody asked to have reformatted. Inside parentheses the surface stays
  prefix; a reserved form head (`lam`, `let`, `let*`, `fn*`, `if`, `do`,
  `handle`, `match`, `use`, `chain`, `def`, `define`, `quote`) is never
  reassociated.
- Infix folds only for symbolic operators, so a word builtin can never be read
  as an operator and `(concat a b)` keeps its shape.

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
