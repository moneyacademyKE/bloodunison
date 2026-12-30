# Can bloodunison's REPL replace nREPL for Theseus?

Assessed 2026-12-29 against bloodunison dfba602 / tag v0.2.0 (binary sha256 07fd1b21a887...) and
Theseus src/bb_agent/repl.clj + repl_session.clj (ADR 0122). Each claim is either measured on the
live binary this turn or cited to file:line.

## Verdict

No - not as a replacement, and the blocker is not closable by effort. bloodunison evaluates ITS OWN
language; Theseus repl_eval evaluates Clojure INSIDE the live Theseus/Babashka process. The entire
value of repl_eval is that it reaches a heap already holding Theseus loaded namespaces, running
atoms, defonce locks and tap collectors. A bloodunison child process cannot acquire that:
there is no FFI/JVM bridge in the repo. grep for ffi|extern|java|jvm over main.blood and
eval_host.blood returns only a doc comment at main.blood:4.

repl_session.clj:143-155 starts bb nrepl-server 127.0.0.1:0 per workspace with sticky clone
sessions. Its own docstring (line 6-8): sticky nREPL session IDs preserve *1, *2, *3, *e, in-ns,
defs, and add-tap collectors across evaluations. That is the thing being replaced, not a transport.

## Gap table

| Theseus need | nREPL today | bloodunison v0.2.0 | class |
|---|---|---|---|
| Eval the language under development | Clojure forms via op eval | own prefix/infix language | fatal |
| Live app state | same heap: atoms, defonce, var metadata | separate process | fatal |
| Hot reload | :action :reload plus dependent reload, repl.clj:382-425 | require :reload of .blood only | fatal |
| Test selection | :ns :var :vars :file :run-id, repl.clj:220-231 | :test prefix name pattern, repl_persist.blood:56-62 | severe |
| Namespace introspection | ns-aliases / ns-refers / dependents, repl.clj:321-367 | none | severe |
| Streams | value, stdout, err, root-exn kept separate, repl.clj:154-162 | one output plus one error string | moderate |
| Concurrency | id-keyed multiplexed messages | strictly one line in, one line out | moderate |
| Recovery after a typo | unbalanced form errors, the next form still evaluates | CLOSED v0.2.2: a stranded form gets its own incomplete record and the next form evaluates | severe -> closed |
| Hang recovery | interrupt plus restart-server!, repl.clj:493 | no fuel or step budget in eval.blood / eval_host.blood - but no reachable runaway to budget either (measured, see step 3 finding); the real door is host `Process.run`, host_io.blood:163 | moderate -> low |
| Transport | bencode over TCP with .nrepl-port discovery | no socket, listen or bind (grep: 0 hits) | moderate |

## Where bloodunison is genuinely better

1. Warm per-eval latency. bb.edn:690 advertises 0.04-0.12ms warm eval. The nREPL loop pays a
   socket round trip plus EDN print/read per form. For thousands of tiny probes this is cheaper.
2. Startup. Measured on this build: ~7.6ms mean per cold process launch (20 version runs, warm);
   a persistent session skips even that.
3. Content addressing is native on definitions. A define record carries a real content hash -
   (define z 7) gave b48a9a8bcd0f6d4c... - while eval records come back hash empty (measured this
   turn, so the field is definition-scoped, not eval-scoped). nREPL has no notion of definition
   identity at all.
4. Error recovery holds for whole-form failures. Verified live: bogus then (+ 1 2) yields
   ok:false then ok:true output 3 - the session survives a bad form. An unclosed (+ 1 reports
   parse error at 1:1: Unclosed ( and the stream keeps its shape.

## It is already a lane, which is the right shape

bb.edn:690-691 defines blood:unison-repl (interactive or batch persistent REPL: maps, host I/O,
require :reload, :undo) alongside blood:repl at bb.edn:506. nREPL for Clojure state,
bloodunison for language and store experiments. Replacing nREPL would mean Theseus stops being
able to inspect itself.

## The rendering contract, settled in v0.2.4

**The value renderer owns quoting, and there is exactly one of it.** `format_repl_value`
(repl.blood) is the only `Value -> str` in the language: a text value nested inside a list or map
renders quoted, because there the quotes are structural - they tell a reader where the element ends.
`render_bare` (repl.blood) is what every lane prints for a WHOLE expression result: a top-level text
value prints as itself, and anything else prints exactly as `format_repl_value` renders it. CLI
`eval`, plain `repl`, `repl --json` (the `output`, `stdout` and `stderr` fields all carry the same
string) and the MCP eval result go through `render_bare`, so one expression has one rendering on
every lane. No lane is allowed to re-derive a second rendering, and no consumer strips or adds quotes
on top of what the renderer chose.

The consequence, stated plainly because it is a behaviour change: `json.encode 1` is `1` on the
stream lane too, not `"1"`. A caller that wants to know the value was text reads the `type` field
(`"Text"`), which is what it is for - quoting a result is not a type tag. This retired three near-
identical renderers that had drifted apart (`format_value` in main.blood, `format_map_item` in
maps.blood, the bare-text carve-out in cli_value_text), which is the class the divergence came from.

## Lane divergence, measured on dfba602 (historical, closed by the contract above)

The same expression rendered differently per lane, which mattered before a second consumer wrapped one:

| lane | input | output |
|---|---|---|
| CLI eval | (json-encode 1) | 1 |
| CLI eval | json.encode 1 | 1 |
| repl --json | (json-encode 1) | output '"1"' and type 'Text' (type was 'b' before v0.2.1; quoting divergence still open) |
| bb blood:unison-repl | (json-encode 1) | '"1"' |
| bb blood:unison-repl --json | (json-encode 1) | '"1"' |

The CLI stripped quotes from a bare text result; the REPL and the bb adapter kept them. Theseus
already ships an adapter (src/bb_agent/blood_unison_repl.clj, resolves ~/.local/bin/bloodunison,
parses repl --json lines) and it read the lane that kept the quotes. Settled in `v0.2.4` by the
contract above; the parity rows in `test "lane rendering agrees on every lane"` (main.blood) are the
guard, so a future lane cannot drift again without reddening the suite.

## Stream behaviour, measured on dfba602

| probe | input | result |
|---|---|---|
| multi-line form | (+ 1 / 2) then (+ 9 9) | 3 then 18 - an open form does continue across lines |
| unclosed at EOF | (+ 1 then end of input | was parse error at 1:1: Unclosed (; **fixed in v0.2.2** - now kind incomplete |
| swallowed tail | (+ 1 / (+ 2 3) / (+ 3 4) | was ONE record for three lines; **fixed in v0.2.2** - now 3 records: incomplete, 5, 7 |
| stray close | ) then (+ 4 4) | Unexpected ) then 8 - recovers cleanly |
| binding survives error | (define z 7) / (zoom 1) / (* z 2) | defined / error / 14 |
| throughput | 500 forms in one stream | 500 records, 0.011s wall, exit 0 - about 22us per eval including process startup |
| bb lane | bb blood:unison-repl (+ 1 2) | 3 |
| bb lane json | bb blood:unison-repl --json (json-encode 1) | "1" |

Two measurements change the assessment:

- **The swallowed tail is the real REPL hazard, not the transport.** nREPL reports an unbalanced form
  as an error on that message and the next message still evaluates. Here one missing paren silently
  discards every subsequent expression until EOF and returns a single record. An agent scripting a
  stream of probes sees one error and cannot tell whether the rest never ran or ran and went
  unreported - the same class c62b338 removed from the exit codes, still live in this lane. **Resolved in
  v0.2.2** exactly that way: repl_should_resync (repl_ext.blood) abandons the stranded buffer with its own
  incomplete record and re-reads the next net-zero-depth line as its own form, while a line that itself
  opens depth still joins the buffer so intended multi-line forms are unaffected.
- **No inline recursion.** (define (f n) (f n)) fails with no definition found for f: the name is not
  in scope inside its own body. That is a hard ceiling for a dev loop - no recursive helper to probe -
  and it means the missing fuel budget matters less than the table implies, because the easy infinite
  loop is already unavailable.

## Still not verified - do not treat as fact

- CLOSED in `v0.2.4` (bd-b610): interleaved `:save` / `:open` / `:test` / `:undo` inside one `--json`
  stream, and framing past ~500 lines, are assertions now (`test "a 600-line tagged stream frames to
  one record per line"` and `test "one stream interleaves define, :save, :open, :test, :undo"`,
  repl_ext.blood), not notes.
- CLOSED in `v0.2.1` (bead bd-8015): `builtin_signature` declares 13 stdlib names read off their
  argument guards, and negative type variables render as words (`?` / `any`) instead of binder letters.
  The `type` field is now trustworthy about what it knows and honest about what it does not.
- Whether any Theseus feature SHOULD move to Blood. Different question: the runtime, not the dev loop.

## If you still want the overlap to grow, ordered

1. Done in `v0.2.1` (bd-8015) -- `type` is trustworthy. See the closing section below.
1b. Done in `v0.2.2` -- the REPL stream resyncs after a stranded form, so no input line is unaccounted for.
2. Echo a caller id per record and split stdout from stderr, so the NDJSON record can satisfy the
   bound-str contract Theseus already applies to :value and :stdout.
3. NOT BUILT, and it should not be: the step/fuel budget this list asked for guards a hazard the
   language cannot express. Measured on the v0.2.3 binary, `bloodunison eval`:

| probe | result |
|---|---|
| `while` / `iterate` / `repeat` / bare `map` | elaborate error: no definition found for <name> |
| `(range 100000000)` | `<builtin:range>` - the builtin is a value; nothing forces a sequence |
| `(define (f n) (f n))` | elaborate error: no definition found for f (name absent from its own body) |
| `(define (w x) (w x))` then `(w 1)` in a stream | both lines elaborate errors; nothing evaluates |
| `(loop 1)` / `(forever 1)` / `(seq 1 2)` / `(list-range 5)` / `(list-map ... (lambda ...))` | elaborate errors: no such name; `lambda` is not the syntax (`lam`) |

   There is no reachable runaway evaluation to budget: no loop form, no recursion, no lazy-seq
   forcing. A step counter would be a timeout for a hazard that does not exist. **What does exist is
   a different door**: `(shell "sleep 20")` returns a map, and while that subprocess runs the
   evaluator is genuinely blocked (killed by a 5s alarm, rc=142). That is a host-process timeout
   question, not an eval-fuel question, and a step budget would not have touched it. Left unbuilt on
   purpose; whoever wants it should start from `host_io.blood:163` (`std.sys.Process.run_status`),
   not from `eval_host.blood`.
4. Only then consider a bb adapter presenting blood:unison-repl behind a repl_eval-shaped tool for
   Blood workspaces.

## Closing receipt - step 1 done in v0.2.1 (2026-12-29)

`builtin_signature` (inference.blood) declares the host-stdlib names whose shapes were readable
off their own argument guards; `type_to_doc` (type_pretty.blood) renders negative type variables as
words. Measured on the installed v0.2.1 binary, `bloodunison type`:

| expression | v0.2.0 | v0.2.1 |
|---|---|---|
| `str.upper` | `b` (meant "no idea") | `Text -> Text` |
| `json.encode` | `b` | `any -> Text` |
| `range` | `b` | `Int -> Int -> List` |
| `(json.encode 1)` | `b` | `Text` |
| `nth`, `map.get`, `list-map` | `b` | `?` |
| `nope` | elaborated to a binder | elaboration error, exit 1 |

`b` was never the second type variable here - it was `TypeVar(-1)`, the sentinel for "nothing is known
about this name", run through the same alphabet walk as a real binder. The fix separates the two: `-1`
prints `?`, any other negative index prints `any`, and 13 builtins now report real signatures instead of
falling through to the sentinel. Deliberately unlisted: `nth` (element type unknowable), the `map-*`
family (no map type in `BuiltinType`), the higher-order `list-*` combinators (no way to tie a callback to
the element type), and every host effect. Those print `?`, which is true, rather than a confident letter.

Suite: `534/534` passing (`4` new, `0` failed, `0` skipped, `0` refused), `blood check` ok, binary
`1167288` bytes, sha256 `48c0910f90f9b30503f55299a32f8e61ecd39109fb879b9dcbceff6bf5252eca`. `eval`
behaviour is untouched - `json.encode 1` is still `1` and `2 + 3 * 4` still `14` - this release changed
only what `type` reports, not what `eval` computes.

What was still open **as of v0.2.1** - this is that release's view, not today's: step 2 (caller `id`
echo, stdout/stderr split), step 3 (step/fuel budget), and the swallowed-tail resync rule, which then
looked the most dangerous of the three because it silently lost work rather than reporting it.

The record since, measured on the installed v0.2.4 binary: step 2 is **done** (`v0.2.3` - every
`repl --json` record carries its caller `id`, and `stdout` / `stderr` are separate fields; an
elaboration failure returns `stdout: ""` with the message in `stderr`, a success returns the value in
`stdout` with `stderr: ""`), the resync rule is **done** (`v0.2.2`), and step 3 is **deliberately not
built** for the runaway-hazard reason recorded above. What genuinely remains is the grammar gap this
doc has always been honest about - dependent signatures (`nth`-shaped) and the format/verify/lsp
syntax divergence. The latter closed in v0.2.5, recorded below; the former is still open.## One parse seam for every lane (v0.2.5, bd-84cc)

The rendering contract settled in v0.2.4; the *reading* contract had not. Four lanes shared a
normalizing parser and six went through the raw prefix grammar, so identical bytes meant different
programs depending on which command was asked. v0.2.5 makes the fold the single entry point -
`parse_string` for one expression, `parse_surface_forms` plus `surface_tokens` for a whole document -
and deletes the formatter's private grammar outright (`parse_one`, `SexprOut`, -102 lines).

What a caller over this pipe can now assume:

- `define`, `eval`, `type`, `hash`, `repl`, `format`, `verify`, `lsp`, `elaborate`, `pipeline` and the
  MCP session all read `json.encode 1` and `2 + 3` as the folded prefix application. The core grammar
  is still prefix-only; this is a surface lane, not a syntax change.
- Spans, comments and closing-delimiter positions stay recoverable in the source lanes - the fold runs
  on the token stream and preserves token count and every span.
- Content addresses are unaffected: no lane rewrites source text.
- The parity rows are a test now, not a doc claim: `one parse seam answers every lane` (main.blood),
  which reddens if the seam is reverted to the raw grammar.

Measured on the installed v0.2.5 binary (sha256 decbd43e83d8b67d): `eval 2 + 3` -> `5`,
`format 2 + 3` -> `(+ 2 3)` where v0.2.4 emitted three stray atoms, `eval json.encode 1` -> `1`,
pure-prefix output byte-identical to v0.2.4, gates 543/543.

## v0.2.6 - the input class the seam was built for

The seam fixed *who parses*; it could not fix *what the lexer admits*. `tokenize` glues every
non-delimiter scalar into an atom, so `{`, `}`, `[`, `]` were symbol characters and one stray
bracket read as three different programs across lanes - formatted into a shape nobody wrote, or
refused as `no definition found for {1`. One arm in `tokenize` now ends the scan at a bracket and
emits one refusal with the glyph and its position; `eval`, `format` and `repl --json` answer with
the same words. The parity test carries the three bracket spellings, and reddens at main.blood:752
without the lexer arm (542/1). Measured on the installed v0.2.6 binary (sha256 89e27f65a57ed576):
`eval {1 2}` and `format {1 2}` -> `parse error at 1:1: unexpected "{"...`, `(add 1 [2])` ->
position 1:8 in both lanes, `eval 2 + 3` -> `5`, gates 543/543, pure-prefix output byte-identical
to v0.2.5.

## The format contract (v0.2.8, bd-5427)

`format` is a **document formatter**, not a single-expression printer. It takes a whole source
text and returns a whole source text; it is not a pretty-printer of one parsed term. The contract
is now stated before the code that enforces it:

1. **Fixed point over the whole corpus.** For every accepted `.blood` document in the repository
   (72 files at v0.2.8) and every accepted surface expression, `format(format(src)) == format(src)`.
   A second pass must not move a comment, a delimiter, or a blank line. The corpus is the test, not
   a hand-picked set of seven documents.
2. **Form-preserving, one parse seam.** A document is a sequence of top-level tokens, not a
   surface expression fold: `format_source` lexes with `surface_tokens`, partitions raw tokens into
   top-level forms at paren depth 0, and renders each form with the existing `render` (which owns
   comment placement and 72-column wrapping). It never re-parses the whole file into one term, so
   a multi-form file can never be mistaken for a single malformed expression. Refusals are unchanged:
   an unparseable document returns one `ParseError` with the glyph and position, on `format` as on
   every other lane.
3. **Newline structure is data, not incidental.** Blank-line separation between top-level forms is
   preserved (collapsed to at most one blank line), comments keep their side (above a form, trailing
   the line where the form closes, or inside the form that encloses them), and there is exactly one
   trailing newline.
4. **The guard is a test in `main.blood`.** A corpus idempotence test formats every `*.blood` file
   in the repo root twice from disk and asserts equality; it reddens if the placement fix is
   reverted. Single-expression expectations remain in `formatter.blood`.

Measured on v0.2.7: 20 of 20 sampled `.blood` files were non-idempotent
(`format(format(src)) != format(src)`), and earlier measurement on v0.2.4/v0.2.6 found 33 of 72.
The cause was the assumption that a multi-form document is one surface expression: after parsing,
`format` reassembled whole-file comments against shifted line numbers, so the second read saw a
different document than the first write. The fix formats a file as what it is — a sequence of
top-level forms — while keeping the same lexer, the same `render`, and the same refusal shape.
