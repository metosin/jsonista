(ns jsonista.core-test
  (:require [clojure.test :refer [deftest is testing]]
            [jsonista.core :as j]
            [cheshire.core :as cheshire]
            [cheshire.generate :as generate]
            [clojure.string :as str])
  (:import (clojure.lang PersistentArrayMap PersistentHashMap)
           (java.util UUID Date)
           (java.sql Timestamp)
           (com.fasterxml.jackson.core JsonGenerator)
           (java.io ByteArrayInputStream InputStreamReader File FileOutputStream RandomAccessFile FileWriter)
           (jsonista.jackson FunctionalSerializer)
           (clojure.lang Keyword ExceptionInfo)
           (java.time Instant LocalTime LocalDateTime ZoneOffset)
           (com.fasterxml.jackson.datatype.joda JodaModule)
           (com.fasterxml.jackson.datatype.jsr310 JavaTimeModule JavaTimeFeature)
           (com.fasterxml.jackson.databind ObjectMapper)
           (org.joda.time LocalDate DateTimeZone)
           (org.msgpack.jackson.dataformat MessagePackFactory)))

(set! *warn-on-reflection* true)

(defn stays-same? [x] (= x (-> x j/write-value-as-string j/read-value)))

(defn make-canonical [x] (-> x j/read-value j/write-value-as-string))
(defn canonical= [x y] (= (make-canonical x) (make-canonical y)))

(def +kw-mapper+ (j/object-mapper {:decode-key-fn true}))
(def +upper-mapper+ (j/object-mapper {:decode-key-fn str/upper-case}))
(def +string-mapper+ (j/object-mapper {:decode-key-fn false}))
(def +msgpack-mapper+ (j/object-mapper {:factory (MessagePackFactory.)
                                        :encode-key-fn true
                                        :decode-key-fn true}))

(deftest simple-roundrobin-test
  (is (stays-same? {"hello" "world"}))
  (is (stays-same? [1 2 3]))
  (is (= "0.75" (j/write-value-as-string 3/4))))

(deftest test-nil
  (is (nil? (j/read-value nil)))
  (is (= "null" (j/write-value-as-string nil))))

(deftest options-tests
  (let [data {:hello "world"}]
    (testing ":decode-key-fn"
      (is (= {"hello" "world"} (-> data j/write-value-as-string j/read-value)))
      (is (= {:hello "world"} (-> data (j/write-value-as-string) (j/read-value +kw-mapper+))))
      (is (= {:hello "world"} (-> data (j/write-value-as-string) (j/read-value j/keyword-keys-object-mapper))))
      (is (= {"hello" "world"} (-> data (j/write-value-as-string) (j/read-value +string-mapper+))))
      (is (= {"HELLO" "world"} (-> data (j/write-value-as-string) (j/read-value +upper-mapper+)))))
    (testing ":encode-key-fn"
      (let [data {:hello "world"}]
        (is (= "{\"hello\":\"world\"}" (j/write-value-as-string data (j/object-mapper {:encode-key-fn true}))))
        (is (= "{\"hello\":\"world\"}" (j/write-value-as-string data j/keyword-keys-object-mapper)))
        (is (= "{\":hello\":\"world\"}" (j/write-value-as-string data (j/object-mapper {:encode-key-fn false}))))
        (is (= "{\"HELLO\":\"world\"}" (j/write-value-as-string data (j/object-mapper {:encode-key-fn (comp str/upper-case name)}))))))
    (testing ":pretty"
      (is (= "{\n  \"hello\" : \"world\"\n}" (j/write-value-as-string data (j/object-mapper {:pretty true})))))
    (testing ":strip-nils"
      (let [data-with-nils {:hello "world" :goodbye nil}]
        (is (= "{\"hello\":\"world\"}" (j/write-value-as-string data-with-nils (j/object-mapper {:strip-nils true}))))))
    (testing ":strip-nils doesn't strip other empties"
      (let [data-with-nils {:hello "world" :goodbye nil :empty-string "" :empty-map {}}]
        (is (= "{\"hello\":\"world\",\"empty-string\":\"\",\"empty-map\":{}}" (j/write-value-as-string data-with-nils (j/object-mapper {:strip-nils true}))))))
    (testing ":strip-empties"
      (let [data-with-nils {:hello "world" :goodbye nil :empty-string "" :empty-map {}}]
        (is (= "{\"hello\":\"world\"}" (j/write-value-as-string data-with-nils (j/object-mapper {:strip-empties true}))))))
    (testing ":escape-non-ascii"
      (is (= "{\"imperial-money\":\"\\u00A3\"}" (j/write-value-as-string {:imperial-money "£"} (j/object-mapper {:escape-non-ascii true})))))
    (testing ":date-format"
      (is (= "{\"mmddyyyy\":\"00-01-70\"}" (j/write-value-as-string {:mmddyyyy (Date. 0)} (j/object-mapper {:date-format "mm-dd-yy"}))))
      (testing "with milliseconds"
        (is (= "\"1970-01-01T00:00:00.000Z\"" (j/write-value-as-string (Date. 0) (j/object-mapper {:date-format "yyyy-MM-dd'T'HH:mm:ss.SSSX"}))))))))

(deftest java-time-module-test
  (let [data [(Instant/parse "2026-11-18T10:19:44Z")
              (LocalDateTime/parse "2026-11-18T10:19:44.100")]
        subsecond-module #(.enable (JavaTimeModule.) JavaTimeFeature/ALWAYS_WRITE_SUBSECOND_DIGITS)]
    (testing "default JavaTimeModule"
      (is (= "[\"2026-11-18T10:19:44Z\",\"2026-11-18T10:19:44.1\"]"
             (j/write-value-as-string data))))
    (testing "JavaTimeModule in :modules replaces the default one"
      (is (= "[\"2026-11-18T10:19:44.000Z\",\"2026-11-18T10:19:44.100\"]"
             (j/write-value-as-string data (j/object-mapper {:modules [(subsecond-module)]})))))
    (testing "JavaTimeModule registered on :mapper is kept"
      (is (= "[\"2026-11-18T10:19:44.000Z\",\"2026-11-18T10:19:44.100\"]"
             (j/write-value-as-string data (j/object-mapper {:mapper (doto (ObjectMapper.) (.registerModule (subsecond-module)))})))))
    (testing "other options still apply"
      (is (= "{\"t\":\"2026-11-18T10:19:44.000Z\",\"d\":\"1970-01-01T00:00:00Z\"}"
             (j/write-value-as-string {:t (first data) :d (Date. 0)}
                                      (j/object-mapper {:modules [(subsecond-module)]})))))))

(deftest roundrobin-tests
  (let [data {:numbers {:integer (int 1)
                        :long (long 2)
                        :double (double 1.2)
                        :float (float 3.14)
                        :big-integer (biginteger 3)
                        :big-decimal (bigdec 4.5)
                        :ratio 3/4
                        :short (short 5)
                        :byte (byte 6)
                        :big-int (bigint 7)}
              :boolean true
              :string "string"
              :character \c
              :keyword :keyword
              :q-keyword :qualified/:keyword
              :set #{1 2 3}
              :queue (conj clojure.lang.PersistentQueue/EMPTY 1 2 3)
              :list (list 1 2 3)
              :bytes (.getBytes "bytes")
              :uuid (UUID/fromString "fbe5a1e8-6c91-42f6-8147-6cde3188fd25")
              :symbol 'symbol
              :java-set (doto (java.util.HashSet.) (.add 1) (.add 2) (.add 3))
              :java-map (doto (java.util.HashMap.) (.put :foo "bar"))
              :java-list (doto (java.util.ArrayList.) (.add 1) (.add 2) (.add 3))
              :dates {:date (Date. 0)
                      :timestamp (Timestamp. 0)
                      :instant (Instant/ofEpochMilli 0)
                      :local-time (LocalTime/ofNanoOfDay 0)
                      :local-date-time (LocalDateTime/ofEpochSecond 0 0 ZoneOffset/UTC)}}
        expected {:numbers {:integer 1
                            :long 2
                            :double 1.2
                            :float 3.14
                            :big-integer 3
                            :big-decimal 4.5
                            :ratio 0.75
                            :short 5
                            :byte 6
                            :big-int 7}
                  :boolean true
                  :string "string"
                  :character "c"
                  :keyword "keyword"
                  :q-keyword "qualified/:keyword"
                  :set [1 3 2]
                  :queue [1 2 3]
                  :list [1 2 3]
                  :bytes "Ynl0ZXM="
                  :uuid "fbe5a1e8-6c91-42f6-8147-6cde3188fd25"
                  :symbol "symbol"
                  :java-set [1 2 3]
                  :java-map {:foo "bar"}
                  :java-list [1 2 3]
                  :dates {:date "1970-01-01T00:00:00Z"
                          :timestamp "1970-01-01T00:00:00Z"
                          :instant "1970-01-01T00:00:00Z"
                          :local-time "00:00:00"
                          :local-date-time "1970-01-01T00:00:00"}}
        without-java-time #(update % :dates dissoc :instant :local-time :local-date-time)
        expected-with-byte-arrays (assoc expected :bytes (:bytes data))]

    (testing "cheshire"
      (testing "fails with java-time"
        (is (thrown? Exception (cheshire/generate-string data))))
      (testing "parses others nicely"
        (is (= (without-java-time expected)
               (cheshire/parse-string (cheshire/generate-string (without-java-time data)) true)))))

    (testing "jsonista"
      (testing "works like cheshire"
        (let [data (without-java-time data)]
          (is (canonical= (cheshire/generate-string data) (j/write-value-as-string data)))))
      (is (= expected (j/read-value (j/write-value-as-string data) j/keyword-keys-object-mapper))))

    (testing "msgpack"
      (testing "works like standard json reading/writing"
        ;; When roundtripping binary representations, some types may shift resolution
        ;; within a tolerance when encoding/decoding.  Accounting for that..
        (let [result (j/read-value (j/write-value-as-bytes data +msgpack-mapper+) +msgpack-mapper+)]
          ;; Confirm our byte arrays are correct via string equality
          (is (= (String. ^bytes (:bytes expected-with-byte-arrays))
                 (String. ^bytes (:bytes result))))
          ;; Confirm floats match when rounded to 2 decimal places
          (is (= (/ (Math/round (float (* (get-in expected-with-byte-arrays [:numbers :float] 100))))
                    100.0)
                 (/ (Math/round (float (* (get-in result [:numbers :float] 100))))
                    100.0)))
          ;; Confirm everything else matches exactly
          (is (= (-> expected-with-byte-arrays
                     (update-in [:numbers] dissoc :float)
                     (dissoc :bytes))
                 (-> result
                     (update-in [:numbers] dissoc :float)
                     (dissoc :bytes)))))))))

(deftest write-vaue-as-bytes-test
  (is (= (j/write-value-as-string "kikka")
         (String. (j/write-value-as-bytes "kikka")))))

(deftest modules-test
  (let [mapper (j/object-mapper {:modules [(JodaModule.)]})
        data {:date (LocalDate. 0 DateTimeZone/UTC)}]
    (testing "fails with missing joda-module"
      (is (thrown-with-msg?
            Exception
            #"Joda date/time type `org.joda.time.LocalDate` not supported by default"
            (j/write-value-as-string data))))
    (testing "with installed module"
      (is (= "{\"date\":\"1970-01-01\"}" (j/write-value-as-string data mapper))))))

(deftest bigdecimals-test
  (let [get-class #(-> "{\"value\": 0.2}" (j/read-value %) (get "value") class)]
    (testing "by default, doubles are used"
      (is (= Double (get-class j/default-object-mapper))))
    (testing ":bigdecimals"
      (is (= BigDecimal (get-class (j/object-mapper {:bigdecimals true})))))))

(defrecord StringLike [value])

(defn serialize-stringlike
  [x ^JsonGenerator jg]
  (.writeString jg (str (:value x))))

(generate/add-encoder StringLike serialize-stringlike)

(deftest custom-encoders
  (let [data {:like (StringLike. "boss")}
        expected {:like "boss"}
        mapper (j/object-mapper {:decode-key-fn true
                                 :encoders {StringLike serialize-stringlike}})]

    (testing "cheshire"
      (is (= expected (cheshire/parse-string
                        (cheshire/generate-string data)
                        true))))

    (testing "jsonista"
      (is (canonical= (cheshire/generate-string data) (j/write-value-as-string data mapper)))
      (is (= expected (-> data (j/write-value-as-string mapper) (j/read-value mapper)))))

    (testing "using JsonSerializer instances"
      (let [mapper (j/object-mapper {:decode-key-fn true
                                     :encoders {StringLike (FunctionalSerializer. serialize-stringlike)}})]
        (is (canonical= (cheshire/generate-string data) (j/write-value-as-string data mapper)))
        (is (= expected (-> data (j/write-value-as-string mapper) (j/read-value mapper)))))))

  (testing "invalid encoder can't be registered"
    (is (thrown-with-msg?
          ExceptionInfo
          #"Can't register encoder 123 for type class clojure.lang.Keyword"
          (j/object-mapper {:encoders {Keyword 123}})))))

(defn- str->input-stream [^String x] (ByteArrayInputStream. (.getBytes x "UTF-8")))

(defn tmp-file ^File [] (File/createTempFile "temp" ".json"))

(deftest read-value-types
  (let [original {"ok" 1}
        input-string (j/write-value-as-string original)
        file (tmp-file)]
    (spit file input-string)

    (testing "nil"
      (is (= nil (j/read-value nil))))

    (testing "byte-array"
      (is (= original (j/read-value (j/write-value-as-bytes original)))))

    (testing "File"
      (is (= original (j/read-value file))))

    (testing "URL"
      (is (= original (j/read-value (.toURL file)))))

    (testing "String"
      (is (= original (j/read-value input-string))))

    (testing "InputStream"
      (is (= original (j/read-value (str->input-stream input-string)))))

    (testing "Reader"
      (is (= original (j/read-value (InputStreamReader. (str->input-stream input-string))))))))

(deftest read-values-types
  (let [original [{"ok" 1}]
        input-string (j/write-value-as-string original)
        file (tmp-file)]
    (spit file input-string)

    (testing "nil"
      (is (= nil (j/read-values nil))))

    (testing "byte-array"
      (is (= original (j/read-values (j/write-value-as-bytes original)))))

    (testing "File"
      (is (= original (j/read-values file))))

    (testing "URL"
      (is (= original (j/read-values (.toURL file)))))

    (testing "String"
      (is (= original (j/read-values input-string))))

    (testing "InputStream"
      (is (= original (j/read-values (str->input-stream input-string)))))

    (testing "Reader"
      (is (= original (j/read-values (InputStreamReader. (str->input-stream input-string))))))))

(deftest write-value-types
  (let [original {"ok" 1}
        expected (j/write-value-as-string original)
        file (tmp-file)]

    (testing "File"
      (j/write-value file original)
      (is (= expected (slurp file)))
      (.delete file))

    (testing "OutputStream"
      (j/write-value (FileOutputStream. file) original)
      (is (= expected (slurp file)))
      (.delete file))

    (testing "DataOutput"
      (j/write-value (RandomAccessFile. file "rw") original)
      (is (= expected (slurp file)))
      (.delete file))

    (testing "Writer"
      (j/write-value (FileWriter. file) original)
      (is (= expected (slurp file)))
      (.delete file))))

(deftest write-values-types
  (let [original [{"ok" 1} {"ok" 2}]
        expected-array (j/write-value-as-string original)
        expected-lines (str/join "\n" (mapv j/write-value-as-string original))
        file (tmp-file)]

    (testing "File"
      (j/write-values file original)
      (is (= expected-lines (slurp file)))
      (.delete file)
      (j/write-values-as-array file original)
      (is (= expected-array (slurp file)))
      (.delete file))

    (testing "OutputStream"
      (j/write-values (FileOutputStream. file) original)
      (is (= expected-lines (slurp file)))
      (.delete file)
      (j/write-values-as-array (FileOutputStream. file) original)
      (is (= expected-array (slurp file)))
      (.delete file))

    (testing "DataOutput"
      (j/write-values (RandomAccessFile. file "rw") original)
      (is (= expected-lines (slurp file)))
      (.delete file)
      (j/write-values-as-array (RandomAccessFile. file "rw") original)
      (is (= expected-array (slurp file)))
      (.delete file))

    (testing "Writer"
      (j/write-values (FileWriter. file) original)
      (is (= expected-lines (slurp file)))
      (.delete file)
      (j/write-values-as-array (FileWriter. file) original)
      (is (= expected-array (slurp file)))
      (.delete file))))

(deftest read-values-iteration
  (let [original [{"ok" 1}]
        ^java.util.Iterator it (j/read-values (j/write-value-as-bytes original))]
    (is (instance? java.util.Iterator it))
    (is (.hasNext it))
    (is (= (first original) (.next it)))
    (is (false? (.hasNext it)))))

(deftest read-values-reduction
  (let [original [{"ok" 1}]
        ^java.util.Iterator it (j/read-values (j/write-value-as-bytes original))
        xf (map #(update % "ok" inc))]
    (is (= (into [] xf original) (into [] xf it)))))

(deftest reduce-without-init-test
  (doseq [[label read-fn] [["read-values" j/read-values]
                           ["read-root-values" j/read-root-values]]]
    (testing label
      ;; reduce/2 uses IReduce directly, so the result doesn't depend on
      ;; which CollReduce impl the JVM picks
      (is (instance? clojure.lang.IReduce (read-fn "1 2 3")))
      (is (= 6 (reduce + (read-fn "1 2 3"))))
      (is (= 1 (reduce + (read-fn "1"))))
      (is (= 3 (reduce (fn [acc x] (if (= 3 x) (reduced acc) (+ acc x)))
                       (read-fn "1 2 3 4"))))
      (is (= [:none] (reduce (fn ([] [:none]) ([acc x] (conj acc x)))
                             (read-fn "")))))))

(deftest read-root-values-types
  (let [input-string "[1, 2] [3, 4]\n{\"ok\":1} 5 \"s\" null"
        expected [[1 2] [3 4] {"ok" 1} 5 "s" nil]
        file (tmp-file)]
    (spit file input-string)

    (testing "nil"
      (is (= nil (j/read-root-values nil))))

    (testing "byte-array"
      (is (= expected (vec (j/read-root-values (.getBytes input-string "UTF-8")))))
      (is (= expected (seq (j/read-root-values (.getBytes input-string "UTF-8"))))))

    (testing "File"
      (is (= expected (vec (j/read-root-values file))))
      (is (= expected (seq (j/read-root-values file)))))

    (testing "URL"
      (is (= expected (vec (j/read-root-values (.toURL file)))))
      (is (= expected (seq (j/read-root-values (.toURL file))))))

    (testing "String"
      (is (= expected (vec (j/read-root-values input-string))))
      (is (= expected (seq (j/read-root-values input-string)))))

    (testing "InputStream"
      (is (= expected (vec (j/read-root-values (str->input-stream input-string)))))
      (is (= expected (seq (j/read-root-values (str->input-stream input-string))))))

    (testing "Reader"
      (is (= expected (vec (j/read-root-values (InputStreamReader. (str->input-stream input-string))))))
      (is (= expected (seq (j/read-root-values (InputStreamReader. (str->input-stream input-string)))))))
    (.delete file)))

(deftest read-root-values-test
  (testing "several top-level arrays https://github.com/metosin/jsonista/issues/88"
    (is (= [[0] [1]] (vec (j/read-root-values "[0]\n\r[1]"))))
    (is (= [[1 2] [3 4]] (vec (j/read-root-values "[1,2][3,4]")))))
  (testing "a single top-level array is one value"
    (is (= [[1 2 3]] (vec (j/read-root-values "[1, 2, 3]")))))
  (testing "write-values output reads back"
    (let [original [[1 2] {"ok" 1} [] 3]
          file (tmp-file)]
      (j/write-values file original)
      (is (= original (vec (j/read-root-values file))))
      (.delete file)))
  (testing "empty input"
    (is (= [] (vec (j/read-root-values ""))))
    (is (= [] (vec (j/read-root-values " \n ")))))
  (testing "mapper options apply"
    (is (= [{:a 1} [{:b 2}]] (vec (j/read-root-values "{\"a\":1} [{\"b\":2}]" +kw-mapper+)))))
  (testing "iteration"
    (let [^java.util.Iterator it (j/read-root-values "{\"ok\":1} [2]")]
      (is (instance? Iterable it))
      (is (.hasNext it))
      (is (= {"ok" 1} (.next it)))
      (is (.hasNext it))
      (is (= [2] (.next it)))
      (is (false? (.hasNext it)))
      (is (false? (.hasNext it)))))
  (testing "reduced"
    (is (= [[1] [2]] (reduce (fn [acc x] (if (= [3] x) (reduced acc) (conj acc x)))
                             []
                             (j/read-root-values "[1] [2] [3] [4]"))))))

(defn- closing-input-stream [closed? ^String s]
  (proxy [java.io.FilterInputStream] [(str->input-stream s)]
    (close []
      (reset! closed? true)
      (let [^java.io.InputStream this this]
        (proxy-super close)))))

(deftest read-root-values-closes-source-test
  (testing "via reduce without init"
    (let [closed? (atom false)]
      (is (= 3 (reduce + (j/read-root-values (closing-input-stream closed? "1 2")))))
      (is (true? @closed?))))
  (testing "via reduce"
    (let [closed? (atom false)]
      (is (= [[1] [2]] (vec (j/read-root-values (closing-input-stream closed? "[1] [2]")))))
      (is (true? @closed?))))
  (testing "via seq"
    (let [closed? (atom false)]
      (is (= [[1] [2]] (doall (seq (j/read-root-values (closing-input-stream closed? "[1] [2]"))))))
      (is (true? @closed?)))))

(deftest reduce-closes-source-early-test
  (doseq [[label read-fn] [["read-values" j/read-values]
                           ["read-root-values" j/read-root-values]]
          :let [stop-at-2 (fn [acc x] (if (= 2 x) (reduced acc) (+ acc x)))
                boom (fn [_ _] (throw (ex-info "boom" {})))]]
    (testing label
      (testing "reduced"
        (let [closed? (atom false)]
          (is (= 1 (reduce stop-at-2 0 (read-fn (closing-input-stream closed? "1 2 3")))))
          (is (true? @closed?)))
        (let [closed? (atom false)]
          (is (= 1 (reduce stop-at-2 (read-fn (closing-input-stream closed? "1 2 3")))))
          (is (true? @closed?))))
      (testing "reducing fn throws"
        (let [closed? (atom false)]
          (is (thrown-with-msg? ExceptionInfo #"boom"
                                (reduce boom 0 (read-fn (closing-input-stream closed? "1 2 3")))))
          (is (true? @closed?)))
        (let [closed? (atom false)]
          (is (thrown-with-msg? ExceptionInfo #"boom"
                                (reduce boom (read-fn (closing-input-stream closed? "1 2 3")))))
          (is (true? @closed?))))
      ;; Invalid before the end of input: at the end of input, Jackson
      ;; closes the source itself.
      (testing "invalid JSON"
        (let [closed? (atom false)]
          (is (thrown? Exception (reduce + 0 (read-fn (closing-input-stream closed? "1 ] 2 3")))))
          (is (true? @closed?)))
        (let [closed? (atom false)]
          (is (thrown? Exception (reduce + (read-fn (closing-input-stream closed? "{] 2 3")))))
          (is (true? @closed?)))))))

(deftest read-values-top-level-array-test
  (testing "read-values still iterates over the elements of a top-level array"
    (is (= [1 2 3] (vec (j/read-values "[1, 2, 3]")))))
  (testing "read-values reads the root-level values when the first one isn't an array"
    (is (= [{"a" 1} [2] [3]] (vec (j/read-values "{\"a\":1} [2] [3]"))))))

(deftest write-values-iterable
  (let [original [{"ok" 1} {"ok" 2}]
        xf (map #(update % "ok" inc))
        expected "{\"ok\":2}\n{\"ok\":3}"
        file (tmp-file)
        eduction (->Eduction xf original)]

    (j/write-values file eduction)
    (is (= expected (slurp file)))
    (.delete file)))

(deftest write-values-as-array-iterable
  (let [original [{"ok" 1}]
        xf (map #(update % "ok" inc))
        expected (j/write-value-as-string (into [] xf original))
        file (tmp-file)
        eduction (->Eduction xf original)]

    (j/write-values-as-array file eduction)
    (is (= expected (slurp file)))
    (.delete file)))

;; clojure 1.12 seems to have changed delay so that jackson barfs on it
;; this test documents the old behaviour that we preserve with our custom DelaySerializer
(deftest test-delay
  (let [d (delay 1)
        d2 (delay (list :a 1))]
    (is (= "{\"realized\":false}" (j/write-value-as-string d)))
    (is (= "{\"realized\":false}" (j/write-value-as-string d2)))
    (force d)
    (force d2)
    (is (= "{\"realized\":true}" (j/write-value-as-string d)))
    (is (= "{\"realized\":true}" (j/write-value-as-string d2)))))

(deftest map-types-test
  (let [json-object (fn [n] (str "{" (str/join "," (map #(str "\"k" % "\":" %) (range n))) "}"))]
    (is (= [PersistentArrayMap PersistentArrayMap PersistentArrayMap PersistentHashMap]
           (map #(class (j/read-value (json-object %))) [0 7 8 9])))))

(deftest seq-map-keys-test
  (testing "lazy seq keys are printed like list keys"
    (is (= "{\"(:key)\":\"value\"}" (j/write-value-as-string {'(:key) :value})))
    (is (= "{\"(:key)\":\"value\"}" (j/write-value-as-string {(lazy-seq '(:key)) :value})))
    (is (= "{\"(1 2)\":\"value\"}" (j/write-value-as-string {(map inc [0 1]) :value})))
    (is (= "{\"()\":\"value\"}" (j/write-value-as-string {(lazy-seq nil) :value})))
    (is (= "{\"((:a) \\\"b\\\")\":1}" (j/write-value-as-string {(lazy-seq [(lazy-seq [:a]) "b"]) 1}))))
  (testing "with other key options"
    (is (= "{\"(:key)\":\"value\"}" (j/write-value-as-string {(lazy-seq '(:key)) :value} (j/object-mapper {:encode-key-fn false}))))
    (is (= "{\"(:key)\":\"value\"}" (j/write-value-as-string {(lazy-seq '(:key)) :value} (j/object-mapper {:encode-key-fn name}))))))
