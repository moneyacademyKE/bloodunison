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
(check "site fingerprints dedupe by file:rule:snippet"
       (= ["a.blood:silent_catch:let x = 1" "b.blood:needless_clone:y.clone()"]
          (lint-gate/lg-fingerprints payload :site)))
(check "line fingerprints are file:line:rule"
       (= ["a.blood:10:silent_catch" "b.blood:3:needless_clone"]
          (lint-gate/lg-fingerprints payload :line)))

;; -- the decision --------------------------------------------------------
(check "a finding the baseline does not know is NEW debt"
       (= ["b.blood:needless_clone:y.clone()"]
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
(spit stale "a.blood:silent_catch:let x = 1\n")
(def fresh (str (fs/path tmp "fresh-baseline.txt")))
(spit fresh "a.blood:silent_catch:let x = 1\nb.blood:needless_clone:y.clone()\n")

(defn run-gate [baseline & extra]
  (apply p/shell {:out :string :err :string :continue true}
         "bb" (str (fs/path root "tools" "lint-gate.bb"))
         "--lint-json" lint-json "--baseline" baseline
         "--fingerprint" "site"
         extra))

(def r-stale (run-gate stale))
(check "RED: a stale baseline makes the gate exit nonzero" (= 1 (:exit r-stale)))
(check "RED: the gate names the new fingerprint"
       (str/includes? (str (:err r-stale) (:out r-stale)) "b.blood:needless_clone"))
(def r-fresh (run-gate fresh))
(check "GREEN: an equal baseline exits 0" (= 0 (:exit r-fresh)))
(check "a gate run does NOT rewrite the baseline"
       (= "a.blood:silent_catch:let x = 1\n" (slurp stale)))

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
(spit upd "stale\n")
(def r-upd (run-gate upd "--update"))
(check "--update exits 0" (= 0 (:exit r-upd)))
(check "--update rewrites the baseline from the fixture"
       (= (lint-gate/lg-fingerprints (json/parse-string (slurp lint-json)) :site)
          (lint-gate/lg-read-baseline upd)))

(fs/delete-tree tmp)
(println (str "\n" @checks " checks, " @failures " failures"))
(System/exit (if (zero? @failures) 0 1))
