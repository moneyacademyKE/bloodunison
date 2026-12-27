# Formatter port receipt — Gleam → Blood

**Deliverable:** `formatter.blood` (758 lines, namespace `bloodunison`), ported from
`/Users/moe/gleamunison/src/gleamunison/formatter.gleam` (358 lines).

**Gate (exact command requested):**

```
$ /Users/moe/.blood/bin/blood --db /tmp/blood-db-fmt check
ok: check
$ /Users/moe/.blood/bin/blood --db /tmp/blood-db-fmt test formatter.blood
ok listed=0 picked=27 executed=27 passed=27 failed=0 skipped=0 refused=0
```

Whole-package suite, run once after the focused gate:

```
$ /Users/moe/.blood/bin/blood --db /tmp/blood-db-fmt test
ok listed=0 picked=145 executed=2 passed=145 failed=0 skipped=0 refused=0 cached=143
```

`executed=2` with `cached=143` is the store replaying results for files whose
content hash did not change; only `formatter.blood` and what it reaches were
re-run. `blood lint formatter.blood` is clean apart from one honest warning
recorded under *Not built yet*.

## What the port keeps

The rule is unchanged and single: flat when the form fits in 72 columns at its
indent, otherwise break after the head with children one per line at +2, and
when the head is an atom let the first child join the opening line if it fits
flat. Comments are data, not casualties — before a form stays before it, on a
form's line trails that line, inside a form stays inside it above the child that
followed. A comment inside a form forces that form to break.

Because the shape is a pure function of the parse tree, idempotence is by
construction, and the suite asserts it at the fixed point rather than trusting
the claim.

## Deliberate divergences

| Gleam | Blood | Why |
| --- | --- | --- |
| `Pos = #(Int, Int)` | `struct Pos { line, col }` (`@derive(Copy, Eq)`) | Named fields; no tuple index arithmetic at call sites. |
| `Dict(Pos, Pos)` closers | `struct Closers { entries: Vec<SpanPair> }` | `std.Map` needs `Hash`; a Span has none, and the pair count is bounded by nesting depth, so the linear scan costs nothing and no hash function was invented to get one. |
| `List(Cmt)` | `Vec<Cmt>` | Same reason the rest of the package uses `Vec`. |
| `list.partition` (twice, keeping order on both halves) | `partition_cmts` | Direct port of the same partition. `Vec` has no `partition`. |
| Second token scan for closers | Closers recorded while the tree is built | The recursive descent stands on the opening paren when it meets its partner, so the index falls out for free — no bookkeeping stack, no extra pass. |
| Grapheme-cluster columns | Unicode scalar value columns | The one cluster whose grouping changes meaning is CRLF, and `lexer.blood` already matches that pair explicitly, so a Windows file formats exactly like its LF twin. Asserted by the CRLF test. |
| `Result(String, ParseError)` | `format_source(input: str) -> str fails { ParseError }` | Blood effect system instead of a hand-carried `Result`. |

## One bug the port does not reproduce

`formatter.gleam`'s `merge` partitions comments into three buckets with three
`list.partition` calls and then reads only the *first* trailing match:
`case trailing { [c, ..] -> ... }`. A second comment that lands in the same
bucket is dropped along with every interior comment that shares its position in
the partition order.

In practice `;` runs to the end of its line, so a given closer can have at most
one trailing comment — the bug is latent in the Gleam source, not observable
through it. The Blood port makes the invariant explicit at the seam:
`place` documents that at most one comment can trail a given closer, and the
`trailing` field is an `Option<Cmt>` (the same shape `Placed` already used for a
trailing comment) rather than a `List(Cmt)` whose tail is silently discarded. No
comment can be lost by construction, so the class is closed instead of patched
per sighting.

## Divergences in behaviour worth naming

1. **`format_source` on an empty-but-whitespace source returns `""`.** The Gleam
   version returns `""` only when both forms and comments are absent, then
   appends a newline to everything else — so a file of pure whitespace came back
   as `"\n"`. A formatter should not invent a line. This is a deliberate
   improvement, covered by `empty and comment-only sources keep their shape`.
2. **`(add\n  ; note)` is a parse error here, not `"(add\n  ; note)\n"`.** A
   comment cannot share a line with the closer that follows it — the `;` owns the
   rest of the line and would swallow the paren, leaving the form open. The
   original test asserted that the *unterminated* input round-tripped into valid
   text, which is a formatter printing a lie about the source. The port asserts
   the terminated form `(add\n  ; note\n)` reaches the same output, and that
   `(add\n  ; note)` fails with `! Unclosed (`. That is the honest reading of the
   fixture, and the reason the ported comment test file was rewritten rather than
   transcribed.

## Tests

27 in `formatter.blood`, in three bands:

- **Ported verbatim in intent** from `test/formatter_test.gleam` (whitespace
  collapse, width break, recursive break at four, multiple top-level forms,
  quote-sugar normalisation, string atoms) and from
  `test/formatter_comment_test.gleam` (trailing comment survives a break,
  interior comment keeps its line, a comment belongs to the form that encloses
  it, several placements reach a fixed point together, semicolon inside a string
  is string content, comment-only file, comment inside a quoted form does not
  escape it, a comment inside a multi-line child survives the next pass, CRLF).
- **Own probes** for the Blood shapes: flat/broken choice at the exact 72-column
  boundary, nested breaks at 2/4/6, `(define name …)` head-inline convention,
  closer index built with the tree, comment-before-head placement,
  `; note` never escaping a closer.
- **Idempotence asserted as a property** on every fixture that breaks: each
  expected output is fed back through `formatted` and required to be a fixed
  point, which is the claim the header comment makes.

## Not built yet

`blood lint` reports `unwired_export` on `bloodunison.format_source`: built and
tested, but nothing on the production path reaches it. That is accurate and
matches the Gleam original, where the formatter is roadmap item 9.2 and not yet
wired into the CLI. `main.blood`'s `handle_cli` has `eval`, `type`, `hash`;
adding a `format` subcommand is a one-line dispatch plus reading the file, and
it was left undone on purpose — the task was the port, and wiring a new user-visible
command is a separate concern with its own decisions (in place vs. stdout, which
paths, whether the store records formatted text). The door is open, not closed.
