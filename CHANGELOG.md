# Changelog

## v0.3.1 - 2027-01-02

### Fixed

- Report handler evaluation, parsing, elaboration, inference and breakpoint errors instead of swallowing failures in Marrow (bd-ef14).
- Remove 113 unnecessary clones at borrow sites in the Marrow REPL and refresh the audited lint baseline (bd-ef14).
- Reject invalid MCP requests explicitly and enforce the lint fingerprint gate (bd-abc5).

## v0.3.0 - 2027-01-02

### Changed

- **Linearity and layout are compiler facts, not REPL arithmetic (bd-ede6).** Escrow used
  to treat any unsatisfied ability requirement as linear, and a top-level `(do State get)`
  never escrowed because there was no enclosing `Fn` to hang requirements on; `:xray`
  re-derived size and align by hand instead of asking the compiler. `layout.blood` now
  owns `type_layout` and `linear_source`, the checker names the linearity authority
  (`type_is_linear`), and `unique` / `structural` are surface declaration forms
  (`:declare unique|structural <Name>`) rather than operator marks. A top-level
  `(do State get)` suspends on the real unhandled-ability failure instead of silently
  never escrowing, and the residual `silent_catch` / `needless_clone` lint debt in
  `marrow_repl.blood` is gone (`grep -c` -> 0).

  Shipped in `9ff004d`, `62b5002`, `d830116`, `473e513`, `b06ccff`, `552efa4` and
  `ac32104` (build clean on Blood 0.0.28). Measured on this release: `blood test` ->
  565/565 passing (0 failed, 0 skipped, 0 refused), `blood check` -> `ok: check`.

### Added

- **Marrow is an interactive workbench, not a script.** `bloodunison marrow` gains
  `:apropos`, `:deps`, `:diff`, `:reload`, `:help` and multi-line accumulation, and folds in
  the Bloodbender REPL commands (`:doc`, `:where`, `:callers`, `:load`, `:break`) with `-e`
  and `--json` CLI modes (`b4c1da9`, `0b3adad`). Fork lineage is real and one renderer
  prints session types (`dfbb3e8`).
- **`List[a]` element types flow through `nth` and the polymorphic list builtins**
  (`9305efd`, bd-d082).
- **The toolchain port seam is a gate, not a promise.** `tools/port_check.bb` matches
  `port:` on the subject rather than anywhere in the message (`ae9e4c4`, `ebd2feb`).

### Release

- Version `0.3.0` in `main.blood` (`bu_version`), `package.blood`, README, the site
  sources and this changelog, with the 1,266,008-byte darwin-arm64 binary attached to
  the tag. 76 `.blood` modules, 38,706 LOC, 565/565 tests passing.

## v0.2.8 - 2026-12-29

### Changed

- **Format is a fixed point on whole documents (bd-5427).** The previous formatter
  normalized one expression at a time and discarded comments and blank lines, so
  20 of 20 sampled `.blood` files changed on a second pass: `format(format(src)) != format(src)`.
  The contract, written in `docs/BLOODUNISON-REPL-FOR-THESEUS-NREPL.md` before any
  code, now states that `format` owns whole documents, that comments and newline
  structure are formatting data, that the admission policy lives at the full-source
  seam, and that a canonical refusal is itself a fixed point. `formatter.blood`
  splits the token stream at paren depth 0 into top-level chunks, parses each
  through the shared parse seam, and re-merges comments and blank lines; the budget
  check runs once on the full source. `main.blood` gains `format --file <path>` so
  a whole module can be formatted without shell argument-length limits. The corpus
  test `format --file is a fixed point over every .blood file in the package`
  calls `format_corpus_idempotence(".")` and fails on the first non-idempotent
  file, so reverting the document formatter reddens the suite. v0.2.8 cuts the
  matching release metadata across `main.blood`, `package.blood`, README, and the
  site sources, with the 1,183,864-byte darwin-arm64 binary attached to the tag.

## v0.2.7 - 2026-12-29

### Changed

- **One version, in every release surface.** v0.2.6 shipped the parse seam and the bracket
  refusal, but its release metadata trailed behind: README still advertised v0.2.5, the tag
  tree carried a truncated checksum, and no GitHub Release existed for the follow-up docs
  commits. v0.2.7 puts `0.2.7` in `main.blood` (`bu_version`), `package.blood`, README,
  CHANGELOG and the tag in one pass, so `--version`, the package manifest, the docs and the
  GitHub Release name the same artifact. No grammar or evaluator behavior changed from
  v0.2.6; this is the metadata-forward release that retires the phantom v0.2.7 tag.

## v0.2.6 - 2026-12-29

### Fixed

- **A stray bracket is one refusal, in every lane.** v0.2.5 gave every lane the same parse seam;
  the input class that seam was built for is fixed - what it read was not. The lexer glues every
  non-delimiter scalar into an atom, so `[`, `]`, `{` and `}` became *symbol characters*: the scan
  stopped only at whitespace and `(`, `)`, `;`, `'`, `"`. Three spellings of the same mistake read
  as three different programs: `format` printed a shape nobody wrote (`{1 2}` came back `({1 2})`),
  `eval` refused with a misleading sentence (`no definition found for {1`), and a bracket glued
  inside a real symbol (`x{`) corrupted the atom beside it. The seam is one arm in `tokenize`
  (lexer.blood): a bracket ends the scan and emits the admission refusal naming the glyph -
  `unexpected "{": this grammar groups with parentheses only` - with a position, word for word,
  on `eval`, `format` and `repl --json`. The parity rows in `one parse seam answers every lane`
  gained the three bracket spellings; removing the lexer arm reddens that test at main.blood:752
  (542/1). Inputs that never contained a bracket are unaffected, byte for byte.

## v0.2.5 - 2026-12-29

### Changed

- **One parse seam, every lane.** `parse_string` (parser.blood) stopped being the raw prefix
  grammar: it is now the single-expression adapter over `parse_surface_expr`
  (eval_surface.blood). Before this, what a definition *meant* depended on which command reached it -
  `eval`, `type`, `hash` and `repl` folded `json.encode 1` and `2 + 3` into prefix applications, while
  `format`, `verify`, `lsp`, `elaborate`, `pipeline` and the MCP session read the same bytes as stray
  atoms. `bloodunison format 2 + 3` emitted three forms; it now emits `(+ 2 3)`, the reading the
  evaluator already gave it.
- **The formatter's private grammar is deleted, not reconciled.** `parse_one` and its `SexprOut`
  record are gone (-102 lines in formatter.blood). `parse_forms` now projects the shared
  `parse_surface_forms` over `surface_tokens` and rebuilds spans, comments and closing-delimiter
  positions from that stream. Two parsers that had to agree were the defect; one parser plus a
  position-rebuilding projection is the fix. Source text is still never rewritten - a content address
  stays the bytes that were stored, and the fold runs on the token stream before a term exists.
- **The raw grammar survives under an honest name.** `parse_raw_expr` (formerly `parse_string`) is
  kept so a test can prove the fold changes something the bare grammar never accepted. No lane parses
  a program through it any more.
- `surf_reserved` and `surf_head` took no position argument, so a document driver built on them
  checked the reserved-word list against token 0 of the whole stream instead of the head of the form
  being read: every form after the first was guarded by the first form's head. Both take `at` now,
  which is what makes the multi-form entry point correct.

### Added

- `parse_surface_forms` (eval_surface.blood): parse a whole document - every top-level form, in order
  through the same fold the eval lane uses - returning surface syntax (`Vec<SExpr>`) so source lanes
  can still address comments and delimiters by source position.
- `surface_tokens` (eval_surface.blood): the one normalization a source text passes through before any
  lane reads it - comments dropped, dot-qualified names folded to their defined hyphenated spelling -
  preserving token count and every span.
- `test one parse seam answers every lane` (main.blood): table-driven over the v0.2.4 parity rows
  (dotted names, prefix and infix spellings, nested text, lists, maps, strings, and the failure case),
  asserting eval, format, verify and lsp agree on the reading and that the refusal wording is
  identical across the adapters. Absence gate: reverting `parse_string` to the raw grammar turns this
  test red at main.blood:721.

### Measured

- `blood check` -> `ok: check`; `blood test` -> passed=543 failed=0 skipped=0 refused=0
  (542 -> 543; the one new test is the parity table).
- In-contract formatter idempotency: 7/7 accepted multi-form documents stable across a second format
  pass. Pure-prefix output byte-identical to v0.2.4.
- Startup latency re-measured on the v0.2.5 binary: 3.52 ms mean over 20 launches (3.31 low, 4.23
  high).

### Not built, on purpose

- No whole-source format overhaul. format on a whole `.blood` file was already non-idempotent on
  v0.2.4 for 33 of 72 files, chiefly because `//` line comments fold into prefix applications.
  Pre-existing and out of contract for both binaries; it is its own defect, not a rider on this one.

## v0.2.4 - 2026-12-29

### Changed

- **One expression, one rendering: the value renderer owns quoting, and there is exactly one of it.**
  `format_repl_value` (repl.blood) is now the only `Value -> str` in the language - a text value
  nested in a list or map renders quoted, because there the quotes are structural. `render_bare`
  (repl.blood) is what every lane prints for a WHOLE expression result: a top-level text value prints
  as itself, everything else prints exactly as `format_repl_value` renders it. CLI `eval`, plain
  `repl`, `repl --json` and the MCP eval result all go through `render_bare`, so `json.encode 1`
  renders `1` on every lane instead of `1` on the CLI and `"1"` on the stream. A caller that needs to
  know a value was text reads `type: "Text"`; quoting a result is not a type tag. Pre-1.0 behaviour
  change: a top-level text result in the REPL used to print quoted.
- **The duplicates that made the divergence possible are deleted at the seam**, not patched in place:
  `format_value` (main.blood), `format_map_item` (maps.blood) and the bare-text carve-out
  `cli_value_text` (main.blood) are gone. Four near-identical matches had drifted by one rule; one
  renderer cannot drift from itself.

### Added

- **Lane parity is now a test, not a table in a doc.** `test "lane rendering agrees on every lane"`
  (main.blood) is table-driven over `(json-encode 1)`, `json.encode 1`, `str.upper "a"`, a non-Text
  value, nested text, a map, bare text and an error case, asserting the eval lane and the REPL lane
  return the identical string and that the NDJSON record carries it verbatim, escapes intact.
- **The two "do not treat as fact" stream rows are assertions now**: a 600-line tagged stream frames
  to exactly one record per line with its own id and no embedded newline, and one stream interleaves
  `define` / `:save` / `:open` / `:test` / `:undo` / `eval` and answers each line against its own id.

### Not built, on purpose

- **No step/fuel budget on eval.** Measured: `while`, `iterate`, `repeat` and bare `map` are not
  defined names, `range` returns a builtin without forcing, and a self-referential `define` fails at
  elaborate - so there is no reachable runaway evaluation to budget, and a step counter would be a
  timeout for a hazard the language cannot express. The real door is a blocking host subprocess
  (`(shell "sleep 20")`) in `host_io.blood`, which a fuel budget would not have touched either; it is
  recorded in the gap analysis and left unbuilt.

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
