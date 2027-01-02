#!/usr/bin/env bb
;; Fixture tests for the lint gate (bd-abc5).
;;
;; The gate is driven by a FIXTURE lint payload, never by a real
;; `blood lint`: these tests assert the GATE's decision, not the linter's.
;; No linter runs here, and the committed baseline is never touched.
(require '[babashka.classpath :as cp]
         '[babashka.fs :as fs]
         '[babashka.process :as p]
         '[cheshire.core :as json]
         '[clojure.string :as str])

(def root (str (fs/parent (fs/parent (fs/absolutize *file*)))))
(cp/add-classpath (str (fs/path root "tools")))
(require 'lint-gate)

(def tmp (str (fs/path root "tools" "tmp-lint-gate-test")))
(def failures (atom 0))
(def checks (atom 0))

(defn check [label ok?]
  (swap! checks inc)
  (if ok?
    (println (str "ok   " label))
    (do (swap! failures inc) (println (str "FAIL " label)))))

(defn finding [file line rule snippet]
  {"rule" rule "span" {"file" file "line" line "snippet" snippet}})

(def payload {"findings" [(finding "a.blood" 10 "silent_catch" "let x = 1")
                           (finding "b.blood" 3 "needless_clone" "y.clone()")
                           (finding "a.blood" 10 "silent_catch" "let x = 1")]})

;; -- pure: the fingerprint set -------------------------------------------
(check "site fingerprints retain every occurrence"
       (= ["a.blood:silent_catch:let x = 1" "a.blood:silent_catch:let x = 1"
           "b.blood:needless_clone:y.clone()"]
          (lint-gate/lg-fingerprints payload :site)))
(check "line fingerprints are file:line:rule"
       (= ["a.blood:10:silent_catch" "b.blood:3:needless_clone"]
          (lint-gate/lg-fingerprints payload :line)))

;; -- fingerprint regressions --------------------------------------------
(let [a (finding "x.blood" 10 "needless_clone" "x.clone()")
      moved (finding "x.blood" 20 "needless_clone" "x.clone()")
      current (fn [& findings] (lint-gate/lg-fingerprints {"findings" (vec findings)} :site))]
  (check "moving an unchanged diagnostic does not add debt"
         (= {:new [] :fixed []} (lint-gate/lg-diff (current moved) (current a))))
  (check "an extra matching occurrence still adds one finding"
         (= (current a) (:new (lint-gate/lg-diff (current a moved) (current a)))))
  (check "removing one matching occurrence fixes one finding"
         (= (current a) (:fixed (lint-gate/lg-diff (current a) (current a moved))))))

(let [snippet "try\n  x.clone()"
      fingerprint #(lint-gate/lg-fingerprint (finding "a.blood" 4 "r" %) :site)]
  (check "a multiline snippet occupies a single baseline row"
         (= 1 (count (str/split-lines (fingerprint snippet)))))
  (check "an escaped newline differs from a literal backslash and n"
         (not= (fingerprint snippet) (fingerprint "try\\n  x.clone()"))))

;; -- the decision --------------------------------------------------------
(check "a finding the baseline does not know is NEW debt"
       (= ["a.blood:silent_catch:let x = 1" "b.blood:needless_clone:y.clone()"]
          (:new (lint-gate/lg-diff (lint-gate/lg-fingerprints payload :site)
                                   ["a.blood:silent_catch:let x = 1"]))))
(check "equal baseline -> no new debt"
       (empty? (:new (lint-gate/lg-diff ["a.blood:silent_catch:let x = 1"]
                                        ["a.blood:silent_catch:let x = 1"]))))
(check "a finding that went away is an improvement, not a failure"
       (= ["a.blood:silent_catch:let x = 1"]
          (:fixed (lint-gate/lg-diff ["b.blood:needless_clone:y.clone()"]
                                    ["a.blood:silent_catch:let x = 1"]))))

;; -- an incomplete scan must never read as a clean one ------------------
(check "an empty findings array against a non-empty baseline is refused"
       (some? (lint-gate/lg-validate-payload {"count" 0 "findings" []} 1 937)))
(check "a count that disagrees with the findings array is refused"
       (some? (lint-gate/lg-validate-payload {"count" 7 "findings" []} 1 937)))
(check "a lint exit code that is neither 0 nor 1 is refused"
       (some? (lint-gate/lg-validate-payload payload 2 937)))
(check "a credible payload is accepted"
       (nil? (lint-gate/lg-validate-payload payload 1 937)))

;; -- the CLI: a stale baseline must make the gate exit nonzero ----------
(fs/create-dirs tmp)
(def lint-json (str (fs/path tmp "lint.json")))
(spit lint-json
      (json/generate-string {:count 2
                              :findings [(finding "a.blood" 10 "silent_catch" "let x = 1")
                                         (finding "b.blood" 3 "needless_clone" "y.clone()")]}))
(def empty-json (str (fs/path tmp "empty.json")))
(spit empty-json (json/generate-string {:count 0 :findings []}))
(def stale (str (fs/path tmp "stale-baseline.txt")))
(lint-gate/lg-write-baseline! stale ["a.blood:silent_catch:let x = 1"] :site)
(def stale-before (slurp stale))
(def fresh (str (fs/path tmp "fresh-baseline.txt")))
(lint-gate/lg-write-baseline! fresh ["a.blood:silent_catch:let x = 1"
                                    "b.blood:needless_clone:y.clone()"] :site)

(defn run-gate [baseline & extra]
  (apply p/shell {:out :string :err :string :continue true}
         "bb" (str (fs/path root "tools" "lint-gate.bb"))
         "--lint-json" lint-json "--baseline" baseline
         extra))

(def r-stale (run-gate stale))
(check "RED: a stale baseline makes the gate exit nonzero" (= 1 (:exit r-stale)))
(check "RED: the gate names the new fingerprint"
       (str/includes? (str (:err r-stale) (:out r-stale)) "b.blood:needless_clone"))
(def r-fresh (run-gate fresh))
(check "GREEN: an equal baseline exits 0" (= 0 (:exit r-fresh)))
(check "a gate run does NOT rewrite the baseline"
       (= stale-before (slurp stale)))

(def legacy-line (str (fs/path tmp "legacy-line.txt")))
(spit legacy-line "a.blood:10:silent_catch\nb.blood:3:needless_clone\n")
(check "default CLI reads an existing positional baseline" (= 0 (:exit (run-gate legacy-line))))
(def legacy-site (str (fs/path tmp "legacy-site.txt")))
(spit legacy-site "a.blood:silent_catch:let x = 1\nb.blood:needless_clone:y.clone()\n")
(check "explicit site mode reads an existing unescaped baseline"
       (= 0 (:exit (run-gate legacy-site "--fingerprint" "site"))))

;; -- default CLI handles shifts, repeated findings, and multiline keys --
(def stable-json (str (fs/path tmp "stable.json")))
(def stable-base (str (fs/path tmp "stable-baseline.txt")))
(def stable-one (finding "x.blood" 10 "needless_clone" "x.clone()"))
(def stable-moved (finding "x.blood" 30 "needless_clone" "x.clone()"))
(def stable-multiline (finding "x.blood" 40 "silent_catch" "try\n  x.clone()"))
(defn write-findings [xs]
  (spit stable-json (json/generate-string {:count (count xs) :findings xs})))
(defn run-stable [& extra]
  (apply p/shell {:out :string :err :string :continue true}
         "bb" (str (fs/path root "tools" "lint-gate.bb"))
         "--lint-json" stable-json "--baseline" stable-base extra))
(write-findings [stable-one stable-multiline])
(check "site baseline can be created with a multiline snippet" (= 0 (:exit (run-stable "--update"))))
(write-findings [stable-moved stable-multiline])
(check "default CLI accepts a moved finding" (= 0 (:exit (run-stable))))
(write-findings [stable-one stable-moved stable-multiline])
(def r-duplicate (run-stable))
(check "default CLI rejects an additional identical finding" (= 1 (:exit r-duplicate)))
(check "duplicate report includes current line numbers"
       (and (str/includes? (:err r-duplicate) "10") (str/includes? (:err r-duplicate) "30")))
(write-findings [stable-one stable-multiline])
(check "site baseline round-trips a multiline snippet" (= 0 (:exit (run-stable))))

;; -- an incomplete scan must fail the gate, not pass it -----------------
(def r-empty (p/shell {:out :string :err :string :continue true}
                       "bb" (str (fs/path root "tools" "lint-gate.bb"))
                       "--lint-json" empty-json "--baseline" fresh
                       "--fingerprint" "site"))
(check "an empty scan against a non-empty baseline exits 2" (= 2 (:exit r-empty)))
(check "an empty scan is refused by name"
       (str/includes? (str (:err r-empty) (:out r-empty)) "did not complete"))

;; -- --update is the only thing that rewrites the baseline --------------
(def upd (str (fs/path tmp "upd-baseline.txt")))
(lint-gate/lg-write-baseline! upd ["stale"] :site)
(def r-upd (run-gate upd "--update"))
(check "--update exits 0" (= 0 (:exit r-upd)))
(check "--update rewrites the baseline from the fixture"
       (= (lint-gate/lg-fingerprints (json/parse-string (slurp lint-json)) :site)
          (lint-gate/lg-read-baseline upd)))

(fs/delete-tree tmp)
(println (str "\n" @checks " checks, " @failures " failures"))
(System/exit (if (zero? @failures) 0 1))
