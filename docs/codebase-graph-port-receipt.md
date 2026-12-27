# codebase_graph.gleam → codebase_graph.blood port

**Source:** `/Users/moe/gleamunison/src/gleamunison/codebase_graph.gleam` (63 lines)
**Target:** `/Users/moe/bloodunison/codebase_graph.blood` (namespace `bloodunison`)
**Verdict:** shipped — `blood check` ok, `blood test codebase_graph.blood` 8/8 green, full package `blood test` 118/118 green, `blood lint` adds no new warning class.

## What landed

| Gleam | Blood |
|---|---|
| `type Datom { Datom(entity: Int, attr: String, value: String) }` (lives in `codebase_index.gleam`) | `@derive(Eq) struct Datom { entity: i64, attr: str, value: str }` + `datom/3` ctor, ported locally |
| `callers_of(entries, name)` | `callers_of(datoms, name) -> Vec<str>` |
| `deps_of(entries, name)` | `deps_of(datoms, name) -> Vec<str>` |
| `defs_by_kind(entries, kind)` | `defs_by_kind(datoms, kind) -> Vec<str>` |
| `entities_with(datoms, attr, value)` (`list.filter_map` → `Ok/Error` + `list.unique`) | `entities_with` — bounded `while` collect, dedup on push, first-seen order preserved |
| `values_for_entity(datoms, entity, attr)` (`list.filter_map`) | `values_for_entity(..., mut out)` — pushes into the caller's accumulator |
| `entities_with |> list.flat_map(values_for_entity)` | `collect_via(datoms, match_attr, match_value, want_attr)` — reverse lookup, then forward read across hits in hit order |
| (no equivalent) | `has_name` / `has_kind` — separates "empty answer" from "unindexed subject"; `kind_of_definition` / `refs_by_kind` — same three questions answered straight off the `Codebase` store |

Reused, not re-declared: `DefinitionRef`, `Definition`, `Term`, `Type`, `LocalVar`,
`BuiltinType`, `TypeDeclaration` from `ast.blood`; `Codebase`, `empty_codebase`,
`insert_term`, `insert_type`, `ref_hex` from `codebase.blood`.

## Deliberate divergences

- **Input is `Vec<Datom>`, not `List(agent_read_model.Entry)`.** `bloodunison` has no
  agent read model and no `codebase_index` module (verified: no `Datom`, no `datoms`
  anywhere in the package — `grep -rn "graph\|Datom\|datom" *.blood` hits only a prose
  line in `effect_evidence.blood`). Datoms are the graph's only real input; taking them
  keeps this a pure reader instead of importing a read model it would immediately unwrap.
  `Datom` is ported here for the same reason and moves to the index module when it lands.
- **`entity` is `i64`**, the width `ast.blood`'s `LocalVar.index` already commits to,
  not a platform-sized `Int`.
- **`kind` stays a `str`.** The index vocabulary is four labels; a `DefinitionKind`
  enum would be an abstraction that gets stringified again on the way in.
- **`Datom` derives `Eq` only, never `Copy`.** The compiler enforced this
  (`invalid_copy: field attr holds text, which never copies`) — text is cloned exactly
  once, where it leaves the borrowed graph and enters the caller's answer.
- **While-collects instead of `map`/`filter` closures.** `Vec` has no
  `filter_map`/`flat_map` in this compiler snapshot, and the explicit loop keeps one
  accumulator rather than rebuilding a Vec per hop.
- **No `main` / MCP surface.** Nothing in `bloodunison` consumes the graph yet — this is
  the port, not the wiring (see residual risk).

## Tests (8 blocks)

Three mirror the Gleam suite's intent — `callers_of` returns referrers in index order,
`deps_of` returns references in dependency order plus the unindexed-name empty case,
`defs_by_kind` returns a kind's names — and one pins the empty graph on all three
queries plus both predicates. Three are added because they are the failure modes a
flat-map pipeline hides: a repeated entity must contribute one answer (dedup happens
before the forward read), a reverse-lookup hit with no forward datom must not leak a
ghost into the result, and the `def/name` / `def/kind` / `def/dep` namespaces must never
cross-match on a colliding value. The eighth covers the store-shaped reader with real
content-addressed refs.

## Verification receipts

```
$ blood --db /tmp/blood-db-graph check
ok: check                                                  exit 0
$ blood --db /tmp/blood-db-graph test codebase_graph.blood
ok listed=0 picked=8 executed=1 passed=8 failed=0 skipped=0 refused=0 cached=7   exit 0
$ blood --db /tmp/blood-db-graph test          # whole package
ok listed=0 picked=118 executed=6 passed=118 failed=0 skipped=0 refused=0 cached=112  exit 0
$ blood --db /tmp/blood-db-graph show bloodunison.callers_of --sig
pub fn callers_of(datoms: Vec<Datom>, name: str) -> Vec<str>
```

## Incidental fix: `repl.blood`

The package-wide gate was already red on arrival at `repl.blood:56` — three
`view_escapes` on `as_define`, where `name` (a view into `items`) was moved into the
owning `DefineForm`. Left alone, `blood check` could not pass for any module, so the
port would have shipped into a broken gate. Fixed with `name.clone()` at the boundary —
the same class the compiler caught in my own `Datom` twice. `/Users/moe/bloodunison` is
not a git repo, so there is no SHA to cite; both edits are on disk and verified above.

## Residual risk / not built

- **Class still open, guard is compiler-side:** the `Copy`-on-text error class is caught
  mechanically by `blood check` (that is what refused `Datom`), so no prose rule or new
  absence-gate is needed. Sibling structs audited: all 17 other `@derive(Copy)` sites in
  the package hold only numeric/enum fields — no latent instances.
- **Not wired:** `blood lint` reports `unwired_export` on the six new public items. That
  is the package's standing state (80 such warnings across every module — `sign`,
  `serialize`, `strip_located`, …), not a regression this port introduced. The wiring
  belongs to the read-model / MCP port that has no Blood counterpart yet.
- **No `codebase_index.blood` port:** the datom *producer* (entry → datoms) does not
  exist yet, so `Datom` here is a placeholder home. When the index module is ported,
  move the struct and keep these three queries as its read surface.
