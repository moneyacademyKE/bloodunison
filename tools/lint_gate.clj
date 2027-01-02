(ns lint-gate
  "Fingerprint baseline gate for `blood lint` (bd-abc5).

   The repo carries ~1056 lint findings today, so a bare count cannot tell
   a new finding from the debt already there. This gate compares the CURRENT
   lint output against a COMMITTED baseline of site fingerprints and fails
   only on debt the baseline does not know about.

   Two site keys are supported:

     :site  file:rule:snippet -- stable when a line shifts. Inserting one
            line above a finding would otherwise turn every finding below it
            into \"new\" debt, and a gate that is red on every unrelated edit
            is a gate nobody trusts.
     :line  file:line:rule -- the literal positional key.

   The line number is always reported next to a failing fingerprint.

   No rule is ever disabled here. A `blood-lint.json` allow entry hides a
   whole rule class, which is the same false green as never checking it."
  (:require [clojure.string :as str]))

(defn lg-fingerprint
  "One site key for a lint finding."
  [f mode]
  (let [span (or (get f "span") {})
        file (str (or (get span "file") "?"))
        line (str (or (get span "line") "?"))
        rule (str (or (get f "rule") "?"))
        snippet (str/trim (str (or (get span "snippet") "")))]
    (if (= mode :line)
      (str file ":" line ":" rule)
      (str file ":" rule ":" snippet))))

(defn lg-fingerprints
  "Sorted distinct site keys of a lint payload."
  [payload mode]
  (->> (get payload "findings" [])
       (map #(lg-fingerprint % mode))
       sort
       distinct
       vec))

(defn lg-diff
  "current vs baseline -> {:new [...] :fixed [...]}. :new is debt the
   baseline does not know about; :fixed is debt that went away."
  [current baseline]
  (let [bs (set baseline)
        cs (set current)]
    {:new (vec (remove bs current))
     :fixed (vec (remove cs baseline))}))

(defn lg-read-baseline
  "Baseline site keys, one per line."
  [path]
  (if (.exists (java.io.File. path))
    (->> (str/split-lines (slurp path))
         (map str/trim)
         (remove str/blank?)
         vec)
    []))

(defn lg-write-baseline!
  "Write the baseline, one site key per line."
  [path fps]
  (spit path (str (str/join "\n" fps) "\n"))
  path)

(defn lg-validate-payload
  "Guard against reading an incomplete lint scan as a clean one.

   `blood lint` exits 1 when it finds something and non-zero when the scan
   itself dies. A scan that died can print an empty findings array, and an
   empty array read as \"the repo is clean\" would green-light every change
   in the repo. So:

     - a payload whose declared count disagrees with its findings is corrupt
     - a payload with zero findings against a non-empty baseline is refused:
       the only way to have zero findings is a scan that did not run
     - a lint exit code that is neither 0 nor 1 means the scan did not finish

   Returns nil when the payload is credible, else {:error ..}."
  [payload exit-code baseline-count]
  (let [findings (get payload "findings")
        declared (get payload "count")]
    (cond
      (not (map? payload))
      {:error "lint output is not a JSON object"}

      (not (vector? findings))
      {:error "lint output has no findings array"}

      (and (number? declared) (not= declared (count findings)))
      {:error (str "lint count " declared " disagrees with " (count findings) " findings")}

      (and (empty? findings) (pos? (long (or baseline-count 0))))
      {:error (str "lint reported 0 findings while the baseline has "
                   baseline-count " — the scan did not complete")}

      (and (some? exit-code) (not (contains? #{0 1} (long exit-code))))
      {:error (str "lint exited " exit-code " — the scan did not complete")}

      :else nil)))

