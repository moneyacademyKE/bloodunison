(ns lint-gate
  "Fingerprint baseline gate for `blood lint` (bd-abc5).

   The repo carries ~1056 lint findings today, so a bare count cannot tell
   a new finding from the debt already there. This gate compares the CURRENT
   lint output against a COMMITTED baseline of site fingerprints and fails
   only on debt the baseline does not know about.

   Site keys are the default. Each occurrence consumes one baseline row.

     :site  file:rule:snippet -- stable when a line shifts. Inserting one
            line above a finding would otherwise turn every finding below it
            into \"new\" debt, and a gate that is red on every unrelated edit
            is a gate nobody trusts.
     :line  file:line:rule -- the literal positional key.

   The line number is always reported next to a failing fingerprint.

   No rule is ever disabled here. A `blood-lint.json` allow entry hides a
   whole rule class, which is the same false green as never checking it."
  (:require [clojure.string :as str]))

(def ^:private site-header "# lint-gate: escaped site fingerprints")

(defn- escape-site [key]
  (str/escape key {\\ "\\\\" \newline "\\n" \return "\\r"}))

(defn lg-fingerprint
  "One key for a lint finding."
  [f mode]
  (let [span (get f "span")
        file (get span "file" "?")
        rule (get f "rule" "?")]
    (if (= mode :line)
      (str file ":" (get span "line" "?") ":" rule)
      (escape-site (str file ":" rule ":" (str/trim (str (get span "snippet"))))))))

(defn lg-fingerprints
  "Sorted keys with one row per finding in site mode."
  [payload mode]
  (let [keys (sort (map #(lg-fingerprint % mode) (get payload "findings" [])))]
    (vec (if (= mode :line) (distinct keys) keys))))

(defn- unmatched [findings allowance]
  (second
   (reduce (fn [[remaining excess] key]
             (let [available (get remaining key 0)]
               (if (pos? available)
                 [(assoc remaining key (dec available)) excess]
                 [remaining (conj excess key)])))
           [(frequencies allowance) []]
           findings)))

(defn lg-diff
  "Compare occurrence counts per key and keep the order of each input."
  [current baseline]
  {:new (unmatched current baseline)
   :fixed (unmatched baseline current)})

(defn lg-load-baseline
  "Read rows and select their mode. The previous default wrote positional rows without a header."
  [path requested-mode]
  (let [rows (if (.exists (java.io.File. path))
               (->> (str/split-lines (slurp path))
                    (map str/trim)
                    (remove str/blank?)
                    vec)
               [])
        escaped? (= site-header (first rows))
        mode (or requested-mode (if (and (seq rows) (not escaped?)) :line :site))]
    {:mode mode
     :rows (cond
             escaped? (subvec rows 1)
             (= mode :site) (mapv escape-site rows)
             :else rows)}))

(defn lg-read-baseline
  "Return fingerprint rows from a baseline."
  ([path] (lg-read-baseline path nil))
  ([path mode] (:rows (lg-load-baseline path mode))))

(defn lg-write-baseline!
  "Write one row per fingerprint, with a header for escaped site rows."
  ([path fps] (lg-write-baseline! path fps :line))
  ([path fps mode]
   (let [rows (if (= mode :site) (cons site-header fps) fps)]
     (spit path (str (str/join "\n" rows) "\n")))
   path))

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

