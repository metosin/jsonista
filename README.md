# jsonista

[![Continuous Integration status](https://github.com/metosin/jsonista/actions/workflows/clojure.yml/badge.svg)](https://github.com/metosin/jsonista/actions/workflows/clojure.yml)
[![cljdoc badge](https://cljdoc.org/badge/metosin/jsonista)](https://cljdoc.org/d/metosin/jsonista/CURRENT)

> *jsonissa / jsonista / jsoniin, jsonilla / jsonilta / jsonille*

Clojure library for fast JSON encoding and decoding.

* Explicit configuration
* Uses [jackson-databind](https://github.com/FasterXML/jackson-databind)
* Mostly written in Java for speed
* [API docs](https://cljdoc.org/d/metosin/jsonista/CURRENT/api/jsonista)
* [FAQ](https://cljdoc.org/d/metosin/jsonista/CURRENT/doc/frequently-asked-questions)

Faster than [data.json](https://github.com/clojure/data.json) or [Cheshire](https://github.com/dakrone/cheshire) in most cases, especially for encoding, while still having the necessary features for web development. Designed for use with [Muuntaja](https://github.com/metosin/muuntaja).

Blogged:
* [Faster JSON processing with jsonista](http://www.metosin.fi/blog/faster-json-processing-with-jsonista/)

> Hi! We are [Metosin](https://metosin.fi), a consulting company. These libraries have evolved out of the work we do for our clients.
> We maintain & develop this project, for you, for free. Issues and pull requests welcome!
> However, if you want more help using the libraries, or want us to build something as cool for you, consider our [commercial support](https://www.metosin.fi/en/open-source-support).

## Latest version

[![Clojars Project](http://clojars.org/metosin/jsonista/latest-version.svg)](http://clojars.org/metosin/jsonista)

Requires Java1.8+

## Quickstart

```clojure
(require '[jsonista.core :as j])

(j/write-value-as-string {"hello" 1})
;; => "{\"hello\":1}"

(j/read-value *1)
;; => {"hello" 1}
```

## Examples

Using explicit ObjectMapper:

```clj
(-> {:dog {:name "Teppo"}}
    (j/write-value-as-bytes j/default-object-mapper)
    (j/read-value j/default-object-mapper))
;; => {"dog" {"name" "Teppo"}}
```

Using keyword keys:

```clj
(-> {:dog {:name "Teppo"}}
    (j/write-value-as-bytes j/keyword-keys-object-mapper)
    (j/read-value j/keyword-keys-object-mapper))
;; => {:dog {:name "Teppo"}}
```

Changing how map keys are encoded & decoded:

```clojure
(defn reverse-string [s] (apply str (reverse s)))

(def mapper
  (j/object-mapper
    {:encode-key-fn (comp reverse-string name)
     :decode-key-fn (comp keyword reverse-string)}))

(-> {:kikka "kukka"}
    (doto prn)
    (j/write-value-as-string mapper)
    (doto prn)
    (j/read-value mapper)
    (prn))
; {:kikka "kukka"}
; "{\"akkik\":\"kukka\"}"
; {:kikka "kukka"}
```

Reading & writing directly into a file:

```clojure
(def file (java.io.File. "hello.json"))

(j/write-value file {"hello" "world"})

(slurp file)
;; => "{\"hello\":\"world\"}"

(j/read-value file)
;; => {"hello" "world"}
```

Adding support for [joda-time](http://www.joda.org/joda-time) Classes, used by [clj-time](https://github.com/clj-time/clj-time).

```clj
;; [com.fasterxml.jackson.datatype/jackson-datatype-joda "2.9.5"]
(import '[com.fasterxml.jackson.datatype.joda JodaModule])
(import '[org.joda.time LocalDate])

(def mapper
  (j/object-mapper
    {:modules [(JodaModule.)]}))

(j/write-value-as-string (LocalDate. 0) mapper)
; "\"1970-01-01\""
```

Dates and times: `java.time` values are encoded with Jackson's
[`JavaTimeModule`](https://github.com/FasterXML/jackson-modules-java8/tree/2.x/datetime),
which leaves out fractional seconds that are zero: an `Instant` on a whole
second is written as `"2026-11-18T10:19:44Z"`, and a `LocalDateTime` with
100 ms as `"2026-11-18T10:19:44.1"`. To configure it, pass your own
`JavaTimeModule` in `:modules`; it replaces the default one.

```clj
(import '[com.fasterxml.jackson.datatype.jsr310 JavaTimeModule JavaTimeFeature])

(def mapper
  (j/object-mapper
    {:modules [(-> (JavaTimeModule.)
                   (.enable JavaTimeFeature/ALWAYS_WRITE_SUBSECOND_DIGITS))]}))

(j/write-value-as-string (java.time.Instant/parse "2026-11-18T10:19:44Z") mapper)
; "\"2026-11-18T10:19:44.000Z\""
```

`java.util.Date` values are encoded with the `:date-format` option (default
`yyyy-MM-dd'T'HH:mm:ss'Z'`, without milliseconds). To include milliseconds:

```clj
(j/write-value-as-string (java.util.Date. 0)
  (j/object-mapper {:date-format "yyyy-MM-dd'T'HH:mm:ss.SSSX"}))
; "\"1970-01-01T00:00:00.000Z\""
```

### Tagged JSON

Adding support for lossless encoding data using tagged values. This
includes both reading and writing support.

```clj
(def mapper
  (j/object-mapper
    {:encode-key-fn true
     :decode-key-fn true
     :modules [(jt/module
                 {:handlers {Keyword {:tag "!kw"
                                      :encode jt/encode-keyword
                                      :decode keyword}
                             PersistentHashSet {:tag "!set"
                                                :encode jt/encode-collection
                                                :decode set}}})]}))

(-> {:system/status #{:status/good}}
    (j/write-value-as-string mapper)
    (doto prn)
    (j/read-value mapper))
; prints "{\"system/status\":[\"!set\",[[\"!kw\",\"status/good\"]]]}"
; => {:system/status #{:status/good}}
```

In simple [perf tests](https://github.com/metosin/jsonista/blob/master/test/jsonista/json_perf_test.clj), tagged JSON is much faster than EDN or Transit.

## Streaming

See [docs/streaming.md](docs/streaming.md).

## Performance

* All standard encoders and decoders are written in Java
* Protocol dispatch with `read-value` & `write-value`
* Jackson `ObjectMapper` is used directly
* Small functions to support JVM Inlining

Measured using [lein-jmh](https://github.com/jgpc42/lein-jmh),
see [perf-tests](/test/jsonista/jmh.clj) for details.

Results from December 2026 on a Hetzner Cloud `ccx23` server (4 dedicated vCPUs,
AMD EPYC Milan), OpenJDK 21.0.13, Clojure 1.12.6, Jackson 2.23.0, cheshire 6.2.1
and data.json 2.5.2. The charts are generated from the `lein jmh` table output with
[docs/benchmark_charts.py](/docs/benchmark_charts.py); error bars show JMH's 99.9%
confidence interval.

The other libraries have become considerably faster since jsonista was first released.
data.json 2.5 in particular is now close to jsonista on decoding, and slightly faster
for very small documents. jsonista remains clearly faster for encoding small and medium
documents, while Cheshire is on par with it for large (100k) documents.

To re-run the benchmarks,
[scripts/benchmark-hetzner.sh](/scripts/benchmark-hetzner.sh) runs them on a throwaway
Hetzner Cloud server with dedicated vCPUs and deletes it afterwards (needs the `hcloud` CLI and an API token).

### Throughput, relative

![encode](/docs/json-encode.png)

![decode](/docs/json-decode.png)

### Throughput, absolute

![encode](/docs/json-encode-t.png)

![decode](/docs/json-decode-t.png)

### Throughput, data

```bash
lein jmh '{:file "benchmarks.edn", :type :quick, :format :table}'
```

```
:benchmark                     :name    :mode        :samples  :score              :score-error  :params
-----------------------------  -------  -----------  --------  ------------------  ------------  --------------
jsonista.jmh/encode-data-json  :encode  :throughput  5         4732932.079  ops/s  281373.359    {:size "10b"}
jsonista.jmh/encode-data-json  :encode  :throughput  5         921248.081   ops/s  40370.157     {:size "100b"}
jsonista.jmh/encode-data-json  :encode  :throughput  5         146616.028   ops/s  9669.830      {:size "1k"}
jsonista.jmh/encode-data-json  :encode  :throughput  5         11318.009    ops/s  229.015       {:size "10k"}
jsonista.jmh/encode-data-json  :encode  :throughput  5         1158.516     ops/s  42.508        {:size "100k"}
jsonista.jmh/encode-cheshire   :encode  :throughput  5         2205238.880  ops/s  51127.179     {:size "10b"}
jsonista.jmh/encode-cheshire   :encode  :throughput  5         1250454.879  ops/s  39302.989     {:size "100b"}
jsonista.jmh/encode-cheshire   :encode  :throughput  5         294211.409   ops/s  18816.259     {:size "1k"}
jsonista.jmh/encode-cheshire   :encode  :throughput  5         30212.348    ops/s  1802.508      {:size "10k"}
jsonista.jmh/encode-cheshire   :encode  :throughput  5         3317.613     ops/s  156.159       {:size "100k"}
jsonista.jmh/encode-jsonista   :encode  :throughput  5         7690641.989  ops/s  374861.168    {:size "10b"}
jsonista.jmh/encode-jsonista   :encode  :throughput  5         2759986.853  ops/s  216646.369    {:size "100b"}
jsonista.jmh/encode-jsonista   :encode  :throughput  5         521917.027   ops/s  20893.133     {:size "1k"}
jsonista.jmh/encode-jsonista   :encode  :throughput  5         43880.046    ops/s  1888.819      {:size "10k"}
jsonista.jmh/encode-jsonista   :encode  :throughput  5         3113.333     ops/s  312.223       {:size "100k"}
jsonista.jmh/encode-jackson    :encode  :throughput  5         8277846.000  ops/s  299233.005    {:size "10b"}
jsonista.jmh/encode-jackson    :encode  :throughput  5         2878665.719  ops/s  112603.609    {:size "100b"}
jsonista.jmh/encode-jackson    :encode  :throughput  5         547269.755   ops/s  28268.047     {:size "1k"}
jsonista.jmh/encode-jackson    :encode  :throughput  5         42339.689    ops/s  3211.533      {:size "10k"}
jsonista.jmh/encode-jackson    :encode  :throughput  5         3173.015     ops/s  125.788       {:size "100k"}
jsonista.jmh/decode-data-json  :decode  :throughput  5         6852585.837  ops/s  278640.475    {:size "10b"}
jsonista.jmh/decode-data-json  :decode  :throughput  5         1486095.910  ops/s  84862.078     {:size "100b"}
jsonista.jmh/decode-data-json  :decode  :throughput  5         265932.879   ops/s  7300.806      {:size "1k"}
jsonista.jmh/decode-data-json  :decode  :throughput  5         22429.263    ops/s  673.098       {:size "10k"}
jsonista.jmh/decode-data-json  :decode  :throughput  5         2281.382     ops/s  80.981        {:size "100k"}
jsonista.jmh/decode-cheshire   :decode  :throughput  5         2217986.337  ops/s  42935.520     {:size "10b"}
jsonista.jmh/decode-cheshire   :decode  :throughput  5         1031510.112  ops/s  47996.518     {:size "100b"}
jsonista.jmh/decode-cheshire   :decode  :throughput  5         268651.483   ops/s  15317.555     {:size "1k"}
jsonista.jmh/decode-cheshire   :decode  :throughput  5         25159.456    ops/s  1010.675      {:size "10k"}
jsonista.jmh/decode-cheshire   :decode  :throughput  5         2725.298     ops/s  111.732       {:size "100k"}
jsonista.jmh/decode-jsonista   :decode  :throughput  5         6389375.588  ops/s  127900.908    {:size "10b"}
jsonista.jmh/decode-jsonista   :decode  :throughput  5         1569414.535  ops/s  64092.853     {:size "100b"}
jsonista.jmh/decode-jsonista   :decode  :throughput  5         293241.575   ops/s  13386.725     {:size "1k"}
jsonista.jmh/decode-jsonista   :decode  :throughput  5         26917.827    ops/s  1830.735      {:size "10k"}
jsonista.jmh/decode-jsonista   :decode  :throughput  5         2690.972     ops/s  285.628       {:size "100k"}
jsonista.jmh/decode-jackson    :decode  :throughput  5         6628734.514  ops/s  501965.314    {:size "10b"}
jsonista.jmh/decode-jackson    :decode  :throughput  5         1780907.479  ops/s  98621.048     {:size "100b"}
jsonista.jmh/decode-jackson    :decode  :throughput  5         369321.694   ops/s  6088.920      {:size "1k"}
jsonista.jmh/decode-jackson    :decode  :throughput  5         34711.332    ops/s  2254.557      {:size "10k"}
jsonista.jmh/decode-jackson    :decode  :throughput  5         3346.898     ops/s  348.036       {:size "100k"}
```

## Origin story

As [Miikka Koskinen, @miikka](https://github.com/miikka/), tells it on [his blog](https://quanttype.net/p/speed-up-code-with-pi-autoresearch/#fn:1):

> At that time, I was working at Metosin, a Clojure agency. Tommi Reiman ([@ikitommi](https://github.com/ikitommi)), one of the founders and a prolific open source developer, had an idea for how to make a fast JSON library. I thought Tommi’s idea was stupid and to show him that it won’t work, I started to implement a toy version.
>
> The idea wasn’t easy to implement and I figured I’d make something simpler first to have a baseline. The baseline was faster than Cheshire, the number one JSON library for Clojure, and we decided to ship it. Kalle Lehikoinen ([@kalekale](https://github.com/kalekale)) packaged it into jsonista. Tommi’s original idea never got implemented and I don’t even remember what it was anymore!

## Making a release

- Update `CHANGELOG.md` and increment the version number in `project.clj`
- Commit and push to Github
- Create a Github release [here](https://github.com/metosin/jsonista/releases)
  - Use the version number of the release for the tag name
- The [Github Actions release workflow](.github/workflows/release.yml) should fire and deploy a release to clojars

## License

Copyright &copy; 2016-2026 [Metosin Oy](http://www.metosin.fi).

Distributed under the Eclipse Public License 2.0.
