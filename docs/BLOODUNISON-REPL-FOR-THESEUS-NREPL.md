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
| Hang recovery | interrupt plus restart-server!, repl.clj:493 | no fuel or step budget in eval.blood / eval_host.blood | moderate |
| Transport | bencode over TCP with .nrepl-port discovery | no socket, listen or bind (grep: 0 hits) | moderate |

## Where bloodunison is genuinely better

1. Warm per-eval latency. bb.edn:690 advertises 0.04-0.12ms warm eval. The nREPL loop pays a
   socket round trip plus EDN print/read per form. For thousands of tiny probes this is cheaper.
2. Startup. Measured on this build: ~7.6ms mean per cold process launch (20 version runs, warm);
   a persistent session skips even that.
3. Content addressing is native. Every eval record carries a hash - d6507e935276... for
   (define x 41) in my probe. nREPL has no notion of definition identity, only :value.
4. Error recovery already holds. Verified live: bogus then (+ 1 2) in one stream yields
   ok:false then ok:true output 3 - the session survives a bad form. An unclosed (+ 1 reports
   parse error at 1:1: Unclosed ( and the stream keeps its shape.

## It is already a lane, which is the right shape

bb.edn:690-691 defines blood:unison-repl (interactive or batch persistent REPL: maps, host I/O,
require :reload, :undo) alongside blood:repl at bb.edn:506. nREPL for Clojure state,
bloodunison for language and store experiments. Replacing nREPL would mean Theseus stops being
able to inspect itself.

## Not verified - do not treat as fact

- bb blood:unison-repl end to end. I read its wiring, never executed it.
- repl --json under a long stream (1000+ lines) or interleaved :save / :open / :undo. I probed
  only 2-4 line streams; framing at scale is unmeasured.
- default_type_cache still types exactly 7 names (inference.blood:333-354: + - * / < > concat),
  so the type field on stdlib calls is the open b-sentinel bug, bead bd-8015. No argument about
  a typed REPL beating nREPL may rest on that field yet.
- Whether any Theseus feature SHOULD move to Blood. Different question: that is about the runtime
  being built in Blood, not the dev loop.

## If you still want the overlap to grow, ordered

1. Fix bd-8015 so type is trustworthy. Prerequisite for any typed-REPL claim.
2. Echo a caller id per record and split stdout from stderr, so the NDJSON record can satisfy the
   bound-str contract Theseus already applies to :value and :stdout.
3. Add a step/fuel budget to eval_host.blood so a runaway eval returns instead of hanging - the
   one property nREPL users get from interrupt and take for granted.
4. Only then consider a bb adapter presenting blood:unison-repl behind a repl_eval-shaped tool for
   Blood workspaces.