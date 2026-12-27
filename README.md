# bloodunison

Content-addressed functional language runtime, compiler pipeline, trust/evidence kernel, and agent/MCP surface — ported from [`gleamunison`](https://github.com/moneyacademyKE/gleamunison) to native **Blood (`v0.0.23`)** with **zero external dependencies**.

## Highlights

- **Single native binary:** compiles to a `684 KB` Mach-O `arm64` executable with zero external runtime dependencies.
- **65 `.blood` modules / ~32,307 LOC / 497/497 tests passing.**
- **Full compiler & runtime pipeline:** lexer, parser, AST, formatter, elaborator, unification, Hindley-Milner type inference, typechecker, effect/evidence kernel, lowering, evaluator, REPL, and test runner.
- **Content-addressed store & governance:** immutable definitions/refs, branch scoping, dependency snapshots, append-only store log & reports, patches, publications, trust policies, signers, sandbox policy, and turnstile admission checks.
- **Agent & Bankai-parity surface:** JSON-RPC 2.0 stdio MCP server & tools, LSP diagnostics, SAP schema parsing, BM25 ranking (`rank_bm25.blood`), LLM wire/budget/controls (`llm.blood`), metrics (`metrics.blood`), TOML config parsing (`config.blood`), and transcript serialization.

## Install / Build

Requires Blood toolchain `v0.0.23` (`blood`).

```sh
blood check
blood test
blood build bloodunison.main -o ~/.local/bin/bloodunison
```

## CLI Usage

```sh
bloodunison <eval|type|hash|format> <expr>
bloodunison <repl|mcp|version>
```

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

## Package Structure

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for the full subsystem map across all 65 `.blood` files and port receipts in [`docs/`](docs/).

## Release

- **Version:** `v0.1.0`
- **Binary:** `bloodunison-v0.1.0-darwin-arm64` (`684 KB` native Mach-O `arm64`)
- **Verification:** `497/497` tests passing (`0` failed, `0` skipped, `0` refused).
