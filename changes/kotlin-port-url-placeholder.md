### Bug Fixes (Kotlin - an HTTP port whose `@url` holds a `${...}`)

#### The Kotlin interface of an HTTP port escapes the `$` of its url, so `@url("${...}")` compiles
- Why (issue 516): the runtime proxy resolves a Spring placeholder in `@url`
  (`http-port-url-from-configuration.md`), and the generated Spring client always did. The Kotlin interface wrote
  the url as the model has it,
  `@ExternalService(protocol="http", id="shop.PlaceholderPort" ,url="${probe.base-url}")`, and Kotlin reads
  `"${...}"` in a string as a template of its own, so the file did not compile:
  `PlaceholderPort.kt:21:69: error: unresolved reference: probe` and `an annotation argument must be a
  compile-time constant`. A Kotlin project could write a placeholder in `@url` only by escaping the `$` by hand in
  the model, `@url("\${...}")`.
- After: `PortBaseRules.serviceAnnotation` escapes in Kotlin a `$` of the url that the model has not escaped and
  that stands before `{`, `_`, an ASCII letter or a backtick-quoted name - where Kotlin reads a template:
  `url="\${probe.base-url}"`, as the gRPC client's `@Value` and the outbox relay's already are. The compiled
  annotation holds the url as the model wrote it, so the runtime sees the same value in both languages. A `$` the
  model escaped by hand is left as it is: escaped again, the interface would stop compiling. So is any other `$`:
  before a digit, a `-` or a `/`, or at the end of the url, it compiled already. A url that compiled to the url the
  model has is written as before. One with a template Kotlin could evaluate as a constant - a `${1}`, or a `$NAME`
  naming a `const val` the interface sees - compiled to another value, `@url("http://h/${1}")` to `http://h/1`, and
  now holds the model's text.
- Not changed: the Java interface, of the 3.0 code and of the 2.x-compatible output, and a Kotlin url with no `$`
  of the kind above. Three things keep the problem in Kotlin, as before. A `$` before a letter outside ASCII
  (`http://h/a$é`) is left as 3.0 wrote it: Kotlin reads some of those as a template, which ones depends on its
  Unicode tables, and escaping one could change a url that compiles. An `@auth` value and an operation's url
  (`@get("/p/${x}")`) are written as the model has them; the runtime resolves a placeholder in neither.
- Checked:
  - `PortArtifactTest.aPlaceholderInTheUrl_isEscapedInKotlinOnly`:
    `http://${partner.host:localhost}:${partner.port}/api` is as written in the 2.x-compatible and the 3.0 Java
    text and has each `$` escaped in Kotlin, which fails before the change; a url the model escaped,
    `http://\${partner.host}/api`, one whose `$` Kotlin does not read as a template, `http://h/a$1/b$`, and one with
    a `$` before a letter outside ASCII, `http://h/a$é`, are the same text in Kotlin.
  - `HttpPortAddressTest` in `elasticore-template-kt`: `PlaceholderPort` (`@url("${probe.base-url}")`) is in the
    Kotlin sample's model (`blueprint/integration/port/http_address_port.yml`), generated and compiled with it,
    registered by `PortServiceRegistrar` and called against a server in the test's JVM; the compiled interface
    holds `${probe.base-url}`. Before the change the sample does not compile:
    `PlaceholderPort.kt:21:76 Unresolved reference: probe`.
  - By hand, with kotlinc 1.9.24 against the runtime annotations, a port generated from the model for each of
    `${probe.base-url}`, `${probe.missing:http://127.0.0.1:1}`, `http://h/a$b`, `http://h/a$$b`, `http://h/a$_b`,
    ``http://h/a$`x`/c``, `http://h/a$1/b$`, `http://h/a$-b/c$/d$$`, ``http://h/a$`b/c`` and the hand-escaped
    `\${probe.base-url}`: each compiles, and `javap` shows the model's value on the interface (for the
    hand-escaped one, `${probe.base-url}`). The Kotlin text changes only for the urls that did not compile
    before the change; `http://h/a$é` does not compile, before and after.
- Files: `PortBaseRules.java`, `PortArtifactTest.java`, `elasticore-template-kt` (`http_address_port.yml`,
  `HttpPortAddressTest`).
