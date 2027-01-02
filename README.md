# bloodunison

**[Live Website (BloodHeroUI Wasm)](https://moneyacademyke.github.io/bloodunison/)** · **[Release v0.3.0](https://github.com/moneyacademyKE/bloodunison/releases/tag/v0.3.0)** · **[Architecture](docs/ARCHITECTURE.md)** · **[Changelog](CHANGELOG.md)**

Content-addressed functional language runtime, compiler pipeline, trust/evidence kernel, and agent/MCP surface — ported from [`gleamunison`](https://github.com/moneyacademyKE/gleamunison) to native **Blood (`v0.0.28`)** with **zero external dependencies**.

## Highlights

- **Single native binary:** compiles to a `1,236 KB` (1,266,008-byte) Mach-O `arm64` executable with zero external runtime dependencies.
- **76 `.blood` modules / 38,706 LOC / 565/565 tests passing.**
- **Full compiler & runtime pipeline:** lexer, parser, AST, formatter, elaborator, unification, Hindley-Milner type inference, typechecker, effect/evidence kernel, lowering, evaluator, REPL, and test runner.
- **Content-addressed store & governance:** immutable definitions/refs, branch scoping, dependency snapshots, append-only store log & reports, patches, publications, trust policies, signers, sandbox policy, and turnstile admission checks.
- **Agent & Bankai-parity surface:** JSON-RPC 2.0 stdio MCP server & tools, LSP diagnostics, SAP schema parsing, BM25 ranking (`rank_bm25.blood`), LLM wire/budget/controls (`llm.blood`), metrics (`metrics.blood`), TOML config parsing (`config.blood`), and transcript serialization.

## Install / Build

Requires Blood toolchain `v0.0.28` (`blood`).

```sh
blood check
blood test
blood build bloodunison.main -o ~/.local/bin/bloodunison
```

## CLI Usage

```sh
bloodunison <eval|type|hash|format> '<expr>'
bloodunison <repl|mcp|version>
```

Grammar and exit contract:

- An expression is **prefix** (`(+ 2 3)`) or **infix** (`2 + 3`), which folds to
  prefix before elaboration: `*` and `/` bind tighter than `+`, `-`, `==`, `<`,
  `>`, chains are left-associative (`10 - 3 - 2` is `(- (- 10 3) 2)`), and
  parentheses group. At the head of an expression a bare name also takes
  juxtaposed arguments, so `json.encode 1` is `(json-encode 1)`. Defined names
  are hyphenated; a dotted spelling folds to its hyphenated form, and the fold
  applies to the interactive lanes only -- `format`, `verify` and the lsp read
  the raw prefix grammar.
- Exit status comes from the expression's **verdict**, not from whether stdout
  took the bytes: `0` accepted, `1` the expression or command failed (parse,
  elaborate, type, or eval), `2` the write itself failed. `type`/`hash`/`format`
  run on the pure pipeline; `eval` also gets filesystem, env, process and clock.
- The `type` lane distinguishes *known* from *unknown*: a builtin's declared signature
  (`str.upper` is `Text -> Text`), `any` for an unconstrained parameter slot, and `?` for a
  name nothing is known about. A negative type variable never prints as a binder letter,
  so a knowledge hole cannot be read as a solved variable.

Extended CLI verbs (`cli_ext.blood`):

| Command | Description |
|---|---|
| `lsp-diag` | Run LSP diagnostics on source input |
| `store-report` | Summarize content-addressed store state |
| `pkg-manifest` | Inspect package manifest metadata |
| `verify` | Verify store/publication integrity |
| `rank` | Score documents with BM25 |
| `metrics` | Report runtime/store metrics |
| `config` | Parse and inspect TOML config |
| `help` / `--help` | Show CLI usage |

## Gap Analysis vs. Main Competitors

Honest comparison against **Unison (`ucm` 1.0)** and **`gleamunison`** (the BEAM/Gleam ancestor):

| Capability | `bloodunison` (`v0.3.0`) | `gleamunison` (BEAM/Gleam) | Unison (`ucm` 1.0) |
|---|---|---|---|
| **Binary / Footprint** | `1,236 KB` single native Mach-O `arm64` binary, zero deps | Requires Erlang/OTP BEAM VM + compiled packages | Large Haskell-based `ucm` + SQLite runtime |
| **Startup Latency** | ~3.5ms per process launch (mean of 20 `--version` runs, warm; 3.31 low / 3.52 mean / 4.23 high over 20 launches on v0.2.5) | BEAM VM boot overhead | `ucm` + SQLite initialization |
| **Content-Addressed AST & Hashing** | Yes (immutable defs, refs, patches, publications) | Yes | Yes (mature reference implementation) |
| **Effect / Evidence & Trust Kernel** | Built-in (`effects`, `evidence`, `trust`, `turnstile`, `sandbox_policy`) | Built-in | Algebraic abilities; no built-in agent trust/turnstile kernel |
| **Agent / MCP / LSP Surface** | Built-in stdio MCP, LSP diagnostics, SAP, BM25, LLM controls, metrics | Built-in | External tooling required |
| **Distributed Cloud Execution** | Not built (local store + sync/verify primitives) | Not built | Yes (Unison Cloud, commercial) |
| **Ecosystem & Library Maturity** | Small (self-contained, Bankai parity) | Small | Much larger (Unison Share + 1.0 ecosystem) |
| **JIT / Optimizing Backend** | Tree-walking evaluator (`eval.blood`) | BEAM bytecode / JIT | Bytecode runtime + optional LLVM JIT |

**Trade-off summary:** Pick `bloodunison` when you want a tiny, zero-dependency, native content-addressed runtime with built-in trust/evidence/MCP primitives for agent toolchains. Pick **Unison 1.0** for a mature general-purpose language ecosystem and managed distributed cloud execution; pick **`gleamunison`** if you already deploy inside Erlang/OTP supervision trees.

## Package Structure

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for the full subsystem map across all 81 `.blood` files (76 runtime modules plus 5 site sources) and port receipts in [`docs/`](docs/).

## Release

- **Version:** `v0.3.0`
- **Binary:** `bloodunison` (`1,236 KB` native Mach-O `arm64`, 1266008 bytes)
- **Checksum:** `sha256:f8e562c129b1b39ed7b367f2097cc9c192f366724faef8975a495aeb028e85c0`
- **Verification:** `565/565` tests passing (`0` failed, `0` skipped, `0` refused), `blood check` ok. One version across binary, manifest, README and tag: see [CHANGELOG.md](CHANGELOG.md).
- **Format contract:** `format` is a fixed point on whole documents — comments and newline structure survive, and `format(format(src)) == format(src)` over all 76 runtime `.blood` modules. See [CHANGELOG.md](CHANGELOG.md).
- **Rendering contract:** one value renderer (`repl.blood`), so `json.encode 1` prints `1` on `eval`, `repl` and `repl --json` alike. See [docs/BLOODUNISON-REPL-FOR-THESEUS-NREPL.md](docs/BLOODUNISON-REPL-FOR-THESEUS-NREPL.md).
