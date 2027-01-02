#!/usr/bin/env bb
;; lint-gate.bb -- fingerprint baseline gate for `blood lint` (bd-abc5).
;;
;; The repo carries ~1043 lint findings today. Without a gate, a new finding
;; is indistinguishable from the debt already there. This gate compares the
;; CURRENT lint output against a COMMITTED baseline of site fingerprints and
;; fails only on debt the baseline does not know about.
;;
;; No rule is ever disabled here. A `blood-lint.json` allow entry hides a
;; whole rule class, which is the same false green as never checking it.
;;
;; Usage: bb tools/lint-gate.bb [--update] [--baseline PATH] [--lint-json PATH]
;;                              [--fingerprint line|site] [--json]
;;
;; Exit: 0 equal or improved, 1 on any new finding, 2 on an incomplete scan.
(require '[babashka.classpath :as cp]
         '[babashka.fs :as fs]
         '[babashka.process :as p]
         '[cheshire.core :as json]
         '[clojure.string :as str])

(def root (str (fs/parent (fs/parent (fs/absolutize *file*)))))
(cp/add-classpath (str (fs/path root "tools")))
(require 'lint-gate)

(def default-baseline (str (fs/path root "tools" "lint-baseline.txt")))

(defn lint-bin []
  (or (System/getenv "BLOOD_BIN")
      (let [p (str (fs/path (System/getProperty "user.home") ".blood" "bin" "blood"))]
        (if (fs/exists? p) p "blood"))))

(defn opt
  "The value of a flag, read order-independently: `--update --fingerprint site`
   must read --fingerprint as site, not as --update's value. A naive
   pair-wise scan silently loses the flag and the gate compares in the
   wrong mode."
  [argv flag]
  (loop [xs (vec argv)]
    (if (empty? xs)
      nil
      (let [a (first xs) b (second xs)]
        (if (and (= a flag) b (not (str/starts-with? b "--")))
          b
          (recur (rest xs)))))))

(defn current-payload
  "The lint JSON: from --lint-json when given, else from `blood lint`.

   Returns {:payload .. :exit ..}. The exit code matters: a lint run that
   died prints an empty findings array, and an empty array read as \"clean\"
   is exactly the false green this gate exists to prevent."
  [argv]
  (let [fixture (opt argv "--lint-json")]
    (if fixture
      {:payload (json/parse-string (slurp fixture)) :exit nil}
      (let [r (p/shell {:out :string :err :string :continue true}
                       (lint-bin) "lint" "--format=json")]
        (try
          {:payload (json/parse-string (or (:out r) "")) :exit (:exit r)}
          (catch Exception e
            (binding [*out* *err*]
              (println "lint-gate: cannot parse lint JSON:" (ex-message e)))
            (System/exit 2)))))))

(let [argv *command-line-args*
      baseline (or (opt argv "--baseline") default-baseline)
      requested-mode (case (opt argv "--fingerprint")
                       "line" :line
                       "site" :site
                       nil)
      {mode :mode base :rows} (lint-gate/lg-load-baseline baseline requested-mode)
      update? (boolean (some #{"--update"} argv))
      as-json (boolean (some #{"--json"} argv))
      scan (current-payload argv)
      payload (:payload scan)
      current (lint-gate/lg-fingerprints payload mode)
      bad (lint-gate/lg-validate-payload payload (:exit scan) (count base))
      {:keys [new fixed]} (lint-gate/lg-diff current base)]
  (if bad
    (do (binding [*out* *err*]
          (println (str "lint-gate: refusing to compare: " (:error bad))))
        (System/exit 2))
    (if update?
      (do (lint-gate/lg-write-baseline! baseline current mode)
          (println (str "lint-gate: baseline updated -> " baseline
                        " (" (count current) " fingerprints, mode " mode ")"))
          (System/exit 0))
      (do
        (when (seq new)
          (binding [*out* *err*]
            (println (str "lint-gate: " (count new) " NEW lint finding(s) vs baseline "
                          baseline))
            (let [by-key (group-by #(lint-gate/lg-fingerprint % mode) (get payload "findings"))
                  counts (frequencies new)]
              (doseq [key (distinct new)]
                (let [lines (->> (get by-key key)
                                 (keep #(get-in % ["span" "line"]))
                                 distinct
                                 sort)]
                  (println (str "  " key " (" (get counts key) " new; current lines "
                                (str/join ", " lines) ")")))))))
        (when as-json
          (println (json/generate-string {:new new :fixed fixed
                                           :current (count current)
                                           :baseline (count base)
                                           :mode (str mode)})))
        (println (str "lint-gate: " (count current) " current, " (count base)
                      " baseline, " (count new) " new, " (count fixed) " fixed"))
        (System/exit (if (seq new) 1 0))))))
