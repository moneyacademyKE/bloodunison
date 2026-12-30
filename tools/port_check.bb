#!/usr/bin/env bb
;; bloodunison toolchain port seam.
;;
;; A hand-resolved port is a promise written in a commit message. This is the
;; same claim as a gate that can fail:
;;   1. does package.blood pin the Blood toolchain that is actually installed?
;;   2. is every `port:` commit still a seam (few files, few lines) or has it
;;      grown into a rewrite?
;;
;; The budget lives in tools/port-budget.edn, so raising it is a visible,
;; reviewable edit rather than an accident nobody noticed.
;;
;; Usage: bb tools/port_check.bb [--max-lines N] [--max-files N] [--json] [--skip-check]
(ns port-check
  (:require [babashka.fs :as fs]
            [babashka.process :as p]
            [clojure.edn :as edn]
            [clojure.string :as str]))

(def root (str (fs/parent (fs/parent (fs/absolutize *file*)))))
(def budget-file (str (fs/path root "tools" "port-budget.edn")))

(defn sh-out [cwd & args]
  (let [r (apply p/shell {:out :string :err :string :continue true :dir cwd} args)]
    {:exit (:exit r) :out (str/trim (or (:out r) "")) :err (str/trim (or (:err r) ""))}))

(defn read-pin []
  (let [txt (slurp (str (fs/path root "package.blood")))]
    (second (re-find #"toolchain:\s*\"([^\"]+)\"" txt))))

(defn installed-version []
  (let [{:keys [out err]} (sh-out root "blood" "--version")]
    (last (re-find #"(\d+\.\d+\.\d+)" (str out " " err)))))

(defn port-commits []
  ;; Subject only. `git log --grep` matches anywhere in the message, so a body
  ;; line - or this very tooling commit, which mentions ports - was counted as
  ;; a port and blocked the gate on itself. The subject is the claim.
  (->> (str/split-lines
        (:out (sh-out root "git" "log" "-n" "400" "--format=%h|%s")))
       (remove str/blank?)
       (filter (fn [row]
                 (str/starts-with?
                  (or (second (str/split row #"\|" 2)) "")
                  "port:")))))

(defn churn [row]
  (let [[sha subject] (str/split row #"\|" 2)
        {:keys [out]} (sh-out root "git" "show" "--numstat" "--format=" sha)
        lines (remove str/blank? (str/split-lines out))
        nums (keep (fn [l]
                     (let [[ins del] (str/split l #"\t")]
                       (when (and ins del (not= ins "-"))
                         [(parse-long ins) (parse-long del)])))
                   lines)]
    {:sha sha
     :subject subject
     :files (count lines)
     :lines (reduce + 0 (map (fn [[i d]] (+ i d)) nums))}))

(defn blood-check []
  (let [{:keys [exit out err]} (sh-out root "blood" "check")]
    {:ok (zero? exit)
     :detail (or (last (str/split-lines (str err "\n" out))) "")}))

(defn run [{:keys [max-lines max-files skip-check]}]
  (let [budget (merge {:max-port-lines 40 :max-port-files 8}
                      (when (fs/exists? budget-file) (edn/read-string (slurp budget-file))))
        cap-lines (or max-lines (:max-port-lines budget))
        cap-files (or max-files (:max-port-files budget))
        pin (read-pin)
        installed (installed-version)
        drift? (not= pin installed)
        commits (mapv churn (port-commits))
        worst (last (sort-by :lines commits))
        check (when-not skip-check (blood-check))
        problems (cond-> []
                   drift? (conj (str "toolchain pin " pin " != installed " installed))
                   (and worst (> (:lines worst) cap-lines))
                   (conj (str "port commit " (:sha worst) " cost " (:lines worst)
                              " lines, budget " cap-lines))
                   (and worst (> (:files worst) cap-files))
                   (conj (str "port commit " (:sha worst) " touched " (:files worst)
                              " files, budget " cap-files))
                   (and check (not (:ok check)))
                   (conj (str "blood check failed: " (:detail check))))]
    {:pin pin :installed installed :drift? drift?
     :port-commits (count commits) :worst worst
     :cap-lines cap-lines :cap-files cap-files
     :check check :problems problems :pass? (empty? problems)}))

(defn format-report [{:keys [pin installed drift? port-commits worst cap-lines
                            cap-files check problems pass?]}]
  (str/join "\n"
            (concat
             ["bloodunison toolchain port check"
              (format "  pin           %s (package.blood)" pin)
              (format "  installed     %s (blood --version)" installed)
              (format "  drift         %s" (if drift? "YES - pin is not what is running" "none"))
              (format "  port commits  %d%s" port-commits
                      (if worst
                        (format " (worst %s: %d files, %d lines)" (:sha worst) (:files worst) (:lines worst))
                        ""))
              (format "  budget        %d lines / %d files per port commit" cap-lines cap-files)]
             (when check
               [(format "  blood check   %s (%s)" (if (:ok check) "ok" "FAILED") (:detail check))])
             (when (seq problems)
               (into ["  problems"] (map #(str "    - " %) problems)))
             [(format "VERDICT: %s" (if pass? "ok" "blocked"))])))

(let [argv *command-line-args*
      opt (fn [flag] (some (fn [[a b]] (when (= a flag) b)) (partition-all 2 argv)))
      opts {:max-lines (some-> (opt "--max-lines") parse-long)
            :max-files (some-> (opt "--max-files") parse-long)
            :skip-check (boolean (some #{'--skip-check} argv))}
      result (run opts)]
  (if (some #{'--json} argv)
    (println (pr-str result))
    (println (format-report result)))
  (System/exit (if (:pass? result) 0 1)))
