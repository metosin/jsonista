(ns jsonista.tagged
  (:import (jsonista.jackson FunctionalSerializer TaggedValueOrPersistentVectorDeserializer)
           (com.fasterxml.jackson.core JsonGenerator)
           (com.fasterxml.jackson.databind.module SimpleModule)
           (clojure.lang Keyword)
           (java.util List)
           (com.fasterxml.jackson.databind ObjectMapper)))

(defn serializer ^FunctionalSerializer [^String tag encoder]
  (FunctionalSerializer.
    (fn [value ^JsonGenerator gen]
      (.writeStartArray gen)
      (.writeString gen tag)
      (encoder value gen)
      (.writeEndArray gen))))

(defn encode-keyword [^Keyword x ^JsonGenerator gen]
  (.writeString gen (.toString (.sym x))))

(defn encode-collection [es ^JsonGenerator gen]
  ;; Write the elements with the generator, not as separate strings with
  ;; writeRawValue, so that they get the right indentation when pretty printing.
  ;; JsonGenerator/writeObject would flush the generator after every element.
  (let [provider (.getSerializerProviderInstance ^ObjectMapper (.getCodec gen))]
    (.writeStartArray gen)
    (doseq [e es] (.defaultSerializeValue provider e gen))
    (.writeEndArray gen)))

(defn encode-str [^Object o ^JsonGenerator gen]
  (.writeString gen (.toString o)))

(defn module
  "Create a Jackson Databind module to support losslessly encoded tagged values.

   This provides both encoders and decoders and is a means of using jsonista to replace something
   like transit, while still maintaining support for more EDN types. Types are encoded using a JSON
   list and a customizable tag. For example, `:foo/bar` would serialize to `[\"!kw\", \"foo/bar\"]`
   by default, where the first string in the JSON list is a tag for what follows.

       (def mapper (j/object-mapper
                     {:decode-key-fn true
                      :modules [(jt/module
                                  {:handlers {Keyword {:tag \"!kw\"
                                                       :encode jt/encode-keyword
                                                       :decode keyword}
                                              PersistentHashSet {:tag \"!set\"
                                                                 :encode jt/encode-collection
                                                                 :decode set}}})]}))

      (-> {:kikka #{:kukka :kakka}}
          (j/write-value-as-string mapper)
          (doto prn)
          (j/read-value mapper))
      ; prints \"{\\\"kikka\\\":[\\\"!set\\\",[[\\\"!kw\\\",\\\"kukka\\\"],[\\\"!kw\\\",\\\"kakka\\\"]]]}\"
      ; => {:kikka #{:kukka :kakka}}"
  ^SimpleModule
  [{:keys [handlers]}]
  (let [tags (->> handlers (vals) (map :tag))]
    (assert (apply distinct? tags) (str "non-distinct tags found: " tags)))
  (let [decoders (->> (for [[_ {:keys [tag decode]}] handlers] [tag decode]) (into {}))]
    (reduce-kv
      (fn [^SimpleModule module t {:keys [tag encode] :or {encode encode-str}}]
        (.addSerializer module t (serializer tag encode)))
      (doto (SimpleModule. "TaggedValue")
        (.addDeserializer List (TaggedValueOrPersistentVectorDeserializer. decoders)))
      handlers)))
