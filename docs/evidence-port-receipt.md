# evidence.gleam → evidence.blood port

**Source:** `/Users/moe/gleamunison/src/gleamunison/evidence.gleam` (333 lines)
**Target:** `/Users/moe/bloodunison/evidence.blood` (726 lines, `namespace bloodunison`)
**Verdict:** shipped — `blood check` ok, `blood test` 93/93 green, `blood lint` clean on this file.

## What landed

| Gleam | Blood |
|---|---|
| `type Kind { Test Review PropertyCheck Io }` | `@derive(Copy, Eq) enum Kind` + one `kind_name` (tag and public word were the same string behind two names in Gleam) |
| `type Evidence { Evidence(subject, kind, verdict, payload, ts, signer, signature) }` | `@derive(Eq) struct Evidence` (`ts: i64`) |
| `type Signer { Signer(id, secret: BitArray) }` / `signer/2` | `struct Signer { id: str, secret: str }` / `new_signer` |
| `sign` / `sign_with_hmac` + `crypto` HMAC | `sign` → `hmac_sha256_hex` (`std.crypto.hmac_sha256` + `std.enc.hex_32`), `sign_with_hmac` takes an injectable `(str, str) -> str` digest |
| constant-time compare | `secure_compare_hex` — folds the length difference into the accumulator, consumes both lengths, no early exit |
| `serialize` / `parse` + `fields/1` | `serialize` / `parse` over `protocol_fields(e, signature)` — signature in slot 7 on the wire, `.None` in the bound input, so a new field is rendered and bound together or not at all |
| `namespace_codec.encode_text/decode_text` | local RFC 4648 padded base64 (`encode_text` / `decode_text`), because `bloodunison` has no namespace-codec module yet |
| `ref_hex` / `DefinitionRef` / `hash_bytes` | reused from `identity.blood`: `evidence_ref` (a `DefinitionRef`) and `evidence_id` (64 hex) |

Tests: 10 `test` blocks — kind tags, base64 vectors + framing-hostile round-trips, decode
rejections, pinned byte-for-byte framing, `sign_with_hmac` (fake digest seam), real-digest
determinism, `verify` as a signature check not a name check (six single-field forgeries),
`parse` exclusion of nine junk frames, `evidence_ref` == the ref `store.put_object` derives
(live `provide { std.sys.MemFs }` round-trip), and `secure_compare_hex` edge cases.

## Deliberate omissions (each is a missing dependency, not a shortcut)

- **`attach` / `attach_signed` / `snapshot` / `StorageAdapter` / `AttachError`.** The Gleam
  adapter stored a chunk and then *scanned every ref in the store* to rebuild a snapshot.
  `bloodunison.store` keys refs by name in one `<branch>.ns` file — there is no all-chunks
  enumeration to scan, so an adapter here would have invented a storage shape the store
  module does not have. Storage composes at the call site instead: `put_object(root,
  serialize(e))` and `evidence_ref(e)` agree by construction. `StoreFailed` /
  `SigningFailed` and their two renderers (`describe_attach_error`, `attach_error_sentence`)
  go with them.
- **`production_signer()`.** Reads `GLEAMUNISON_EVIDENCE_SIGNING_KEY` via `env.get`;
  `env.blood` gates on `BLOODUNISON_TEST_MODE` and is a mock-only seam. A half-ported
  capability reader is worse than none — callers build `new_signer` from their own key.
- **`has_effect_witness` / `has_property_witness` / `evidence_for_ref` / `evidence_exists` /
  `list_evidence`** are not in this module in Gleam either (they live in
  `effect_evidence.gleam`, which already has its own `effect_evidence.blood`), so they were
  not in scope.
- **`evidence_ref_hex` / `evidence_id`** collapse the Gleam `#(DefinitionRef, String)` attach
  tuple into ref + hex, same two values.

## Behaviour changes worth naming

- **`sign` returns `Evidence`, not `Result`.** Gleam's HMAC could fail as a backend
  operation, so signing needed an explicit error case rather than a blank-signature lie.
  `std.crypto.hmac_sha256` is total, so that state is unreachable — and the invariant still
  holds structurally: `verify` recomputes the digest, so a record with an empty signature can
  never pass.
- **`signature` is stored hex, not base64,** and rendered verbatim into the frame. Hex cannot
  contain `:`, so the 9-field split stays unambiguous and no second codec pass is needed.
- **`serialize`/`parse`/`evidence_ref`/`secure_compare_hex` are `pub`** (Gleam had them
  private behind the adapter): with no adapter inside the module, they are the only way in.
- **Errors are one shape:** `EvidenceParseError { reason }`. `parse` has exactly one
  non-error input (a frame with 9 fields, magic `evidence`, version `1`, decodable base64, a
  decimal `i64` ts); it never re-checks the signature.

## Crypto caveat (unchanged from the source port)

HMAC here is a **shared-key** authenticator, not a transferable signature: the verifier must
already hold the signer's secret, so any holder can forge — `verify` proves *integrity*, not
authorship. Same as `crypto.gleam` / `identity.blood` (`hash_hmac`, `secure_equal`). Blood
crypto is unaudited pre-alpha; not for production. The port also drops the `BitArray` secret,
so there is no zeroization path either side.

## Receipts

```
$ /Users/moe/.blood/bin/blood check
ok: check

$ BLOOD_NO_VERDICT_CACHE=1 /Users/moe/.blood/bin/blood test
ok listed=0 picked=93 executed=93 passed=93 failed=0 skipped=0 refused=0

$ /Users/moe/.blood/bin/blood lint | grep evidence.blood
(no output)
```

Note on beads: `/Users/moe/bloodunison` is not a git repo and has no `.beads/tasks.edn`, so
this task has no bead to claim — the witness above is the record.
