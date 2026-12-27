# BloodUnison Architecture

`bloodunison` is organized as a single flat Blood package (`namespace bloodunison`) with zero external dependencies.

## Subsystem Map

| Layer | Modules |
|---|---|
| **Syntax & Formatting** | `lexer.blood`, `parser.blood`, `ast.blood`, `formatter.blood`, `source_budget.blood` |
| **Elaboration & Typing** | `elab_types.blood`, `elaborate.blood`, `unify.blood`, `inference.blood`, `typecheck.blood`, `type_pretty.blood` |
| **Effects & Evidence** | `effects.blood`, `effect_evidence.blood`, `evidence.blood` |
| **Execution** | `lower.blood`, `eval.blood`, `pipeline.blood`, `repl.blood`, `test_runner.blood`, `cancellation.blood` |
| **Identity & Store** | `identity.blood`, `definition_refs.blood`, `namespace.blood`, `codebase.blood`, `codebase_index.blood`, `codebase_graph.blood`, `store.blood`, `store_deps.blood`, `store_log.blood`, `store_report.blood`, `branch_scope.blood`, `dependency_snapshot.blood`, `patch.blood`, `manifest.blood`, `pkg.blood`, `publication.blood`, `publication_index.blood`, `sync.blood`, `verify.blood`, `genesis.blood` |
| **Security & Trust** | `trust.blood`, `turnstile.blood`, `sandbox_policy.blood` |
| **Agent / MCP / LSP** | `agent_surface.blood`, `generation_loop.blood`, `mcp_session.blood`, `mcp_tools.blood`, `lsp.blood`, `sap.blood`, `codecs.blood`, `transcript.blood`, `transcript_json.blood`, `run_ref.blood` |
| **Search, LLM & Metrics** | `rank.blood`, `rank_bm25.blood`, `llm.blood`, `llm_budget.blood`, `llm_controls.blood`, `llm_wire.blood`, `metrics.blood`, `config.blood` |
| **Entrypoints** | `lib.blood`, `main.blood`, `cli_ext.blood` |

## Port Receipts

- [codebase-graph-port-receipt.md](codebase-graph-port-receipt.md)
- [evidence-port-receipt.md](evidence-port-receipt.md)
- [formatter-port-receipt.md](formatter-port-receipt.md)
