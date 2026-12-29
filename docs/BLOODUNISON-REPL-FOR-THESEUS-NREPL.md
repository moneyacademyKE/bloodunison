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
| Recovery after a typo | unbalanced form errors, the next form still evaluates | an unclosed ( swallows every following line until EOF: 3 inputs, 1 record | severe |
| Hang recovery | interrupt plus restart-server!, repl.clj:493 | no fuel or step budget in eval.blood / eval_host.blood | moderate |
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

## Lane divergence, measured on dfba602

The same expression renders differently per lane, which matters before a second consumer wraps one:

| lane | input | output |
|---|---|---|
| CLI eval | (json-encode 1) | 1 |
| CLI eval | json.encode 1 | 1 |
| repl --json | (json-encode 1) | output '"1"' and type 'b' |
| bb blood:unison-repl | (json-encode 1) | '"1"' |
| bb blood:unison-repl --json | (json-encode 1) | '"1"' |

The CLI strips quotes from a bare text result; the REPL and the bb adapter keep them. Theseus already
ships an adapter (src/bb_agent/blood_unison_repl.clj, resolves ~/.local/bin/bloodunison, parses
repl --json lines) and it reads the lane that keeps the quotes. Settle one rendering contract.

## Stream behaviour, measured on dfba602

| probe | input | result |
|---|---|---|
| multi-line form | (+ 1 / 2) then (+ 9 9) | 3 then 18 - an open form does continue across lines |
| unclosed at EOF | (+ 1 then end of input | one record, parse error at 1:1: Unclosed ( |
| swallowed tail | (+ 1 / (+ 2 3) / (+ 3 4) | **ONE record for three lines** - the open paren ate both following forms |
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
  unreported - the same class c62b338 removed from the exit codes, still live in this lane. Needs a
  resync rule: track paren depth, drop to the next form boundary, emit one record per input form.
- **No inline recursion.** (define (f n) (f n)) fails with no definition found for f: the name is not
  in scope inside its own body. That is a hard ceiling for a dev loop - no recursive helper to probe -
  and it means the missing fuel budget matters less than the table implies, because the easy infinite
  loop is already unavailable.

## Still not verified - do not treat as fact

- Interleaved :save / :open / :test / :undo inside a --json stream, and framing past ~500 lines.
- default_type_cache still types exactly 7 names (inference.blood:333-354: + - * / < > concat), so
  the type field on stdlib calls is the open b-sentinel bug, bead bd-8015. No typed-REPL claim may
  rest on that field yet.
- Whether any Theseus feature SHOULD move to Blood. Different question: the runtime, not the dev loop.

## If you still want the overlap to grow, ordered

1. Fix bd-8015 so type is trustworthy. Prerequisite for any typed-REPL claim.
2. Echo a caller id per record and split stdout from stderr, so the NDJSON record can satisfy the
   bound-str contract Theseus already applies to :value and :stdout.
3. Add a step/fuel budget to eval_host.blood so a runaway eval returns instead of hanging - the
   one property nREPL users get from interrupt and take for granted.
4. Only then consider a bb adapter presenting blood:unison-repl behind a repl_eval-shaped tool for
   Blood workspaces.