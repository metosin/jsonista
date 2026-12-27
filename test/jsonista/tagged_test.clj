(ns jsonista.tagged-test
  (:require [clojure.test :refer [deftest is testing]]
            [jsonista.core :as j]
            [jsonista.tagged :as jt])
  (:import (clojure.lang Keyword PersistentHashSet)))

(deftest tagged-value-test
  (let [mapper (j/object-mapper {:modules [(jt/module
                                             {:handlers {Keyword {:tag "!kw"
                                                                  :encode jt/encode-keyword
                                                                  :decode keyword}
                                                         PersistentHashSet {:tag "!set"
                                                                            :encode jt/encode-collection
                                                                            :decode set}}})]})
        data {:system/status :status/good
              :system/statuses #{:status/good :status/bad}}]
    (testing "encoding"
      (testing "with defaults"
        (is (= "{\"system/status\":\"status/good\",\"system/statuses\":[\"status/good\",\"status/bad\"]}"
               (j/write-value-as-string data))))
      (testing "with installed module"
        (is (= "{\"system/status\":[\"!kw\",\"status/good\"],\"system/statuses\":[\"!set\",[[\"!kw\",\"status/good\"],[\"!kw\",\"status/bad\"]]]}"
               (j/write-value-as-string data mapper)))))

    (testing "decoding"
      (testing "with defaults"
        (is (= {"system/status" "status/good"
                "system/statuses" ["status/good" "status/bad"]}
               (j/read-value (j/write-value-as-string data)))))
      (testing "with installed module"
        (is (= {"system/status" :status/good
                "system/statuses" #{:status/good :status/bad}}
               (j/read-value (j/write-value-as-string data mapper) mapper)))))

    (testing "empty list"
      (is (= {"foo" []} (j/read-value (j/write-value-as-string {:foo []} mapper) mapper))))))

(deftest encode-collection-pretty-test
  (let [handlers {PersistentHashSet {:tag "!set"
                                     :encode jt/encode-collection
                                     :decode set}}
        tagged-mapper (j/object-mapper {:pretty true
                                        :modules [(jt/module {:handlers handlers})]})
        plain-mapper (j/object-mapper {:pretty true})
        data {:foo #{{:a 1}}}]
    (testing "elements are indented at the depth of the collection when pretty printing"
      (is (= (j/write-value-as-string {:foo ["!set" [{:a 1}]]} plain-mapper)
             (j/write-value-as-string data tagged-mapper))))
    (testing "pretty printed output can be decoded"
      (is (= {"foo" #{{"a" 1}}}
             (j/read-value (j/write-value-as-string data tagged-mapper) tagged-mapper))))))
