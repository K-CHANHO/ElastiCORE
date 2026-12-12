### New Features (v3 gRPC client - a deadline for each call)

#### The gRPC client gives each call the deadline `grpc.<client>.deadline-ms` sets
- Why (issue 508): the 3.0 code's `<Service>Client` of a proto port with `@client` built one blocking stub in its
  constructor and called it with no deadline, so a call the server never answered held its caller for good - in a loop
  of calls, every call after it too. The stub is private and the file is regenerated, so a project could not add a
  deadline there; each caller wrapped its calls in an `io.grpc.Context` with a deadline of its own.
- After: the client reads `grpc.<client>.deadline-ms` (`<client>`: the name `@client(...)` gives, as for `.ip` and
  `.port`) - `@Value("${grpc.<client>.deadline-ms:0}") private long deadlineMs;`, Kotlin
  `private var deadlineMs: Long = 0` - and every call goes through a new private `stub()`: with `deadlineMs > 0`,
  `blockingStub.withDeadlineAfter(deadlineMs, java.util.concurrent.TimeUnit.MILLISECONDS)`, otherwise the stored stub.
  The deadline is taken at each call; set once on the stored stub, it would run out that long after start-up. A call
  the server has not answered by then throws `io.grpc.StatusRuntimeException` with `DEADLINE_EXCEEDED`. `0`, the
  default, sets none, as before. No DSL change: a property lets each environment set its own deadline without
  generating again. Java and Kotlin come from the same rule (`GrpcStubRules.client`, through `Syntax`).
- Not changed: the 2.x generator and the 2.x-compatible output (`output = 'v2'`). The Java template is also the 2.x
  generator's (`ProtoSrcPublisher`), so the new lines come from a slot, `${gRpcDeadline}`, on the blank line 2.x writes
  between the constructor and the methods: neither of them sets it, so it stays that blank line, and their calls stay
  on `blockingStub`. The server stub (`...Provider`) and the `.proto` do not change.
- On `main` only (3.1): every client of the 3.0 code changes, Java and Kotlin, with or without the property. The
  migration guide's "3.0 -> 3.1" says so under "Smaller changes", and its "gRPC client: the DTO classes again" no
  longer calls the Java client 2.x's line for line without it; the port guide's "4. gRPC Port" gives the property, its
  default and the exception. A server-streaming call (issue 462, not in yet) goes through the same `stub()`.
- Checked: `GrpcStubTest.javaClient_callsEveryRpcThroughAStubWithTheDeadline` and
  `kotlinClient_callsEveryRpcThroughAStubWithTheDeadline` (two rpcs: the property's placeholder, the field, `stub()`,
  both calls through it and none on `blockingStub`) and `client_readsTheDeadlineUnderTheNameTheDslGaveIt`
  (`@client(interface.syncService)` reads `grpc.interface.syncService.deadline-ms`) fail before the change, as do the
  client tests that now expect `stub()` in the 3.0 code and Kotlin; `compatibleClient_hasNoDeadline` passes before and
  after. `GrpcClientTwoXTest`: the 2.x-compatible client still equals the 2.x generator's, stamp aside;
  `theV3ClientIs2xsWithTheDeadline` holds the 3.0 Java client to 2.x's with exactly the deadline's lines added and the
  three calls through `stub()`. `GrpcClientDeadlineTest` (`elasticore-template`, which has gRPC 1.75.0 on its
  classpath): the 3.0 client, generated and compiled in the test with a stand-in for protoc's classes, made by Spring
  with `grpc.slow.deadline-ms: 300`, against a server in the same JVM (Netty, loopback) that never answers - two calls
  in a row each end with `DEADLINE_EXCEEDED`, each after at least 300 ms; without the property the call is still
  waiting after 900 ms and ends, when the server stops, with another status. Before the change the first call was still
  waiting after 10 s. `GrpcClientTwoXTest`'s model, generated with the 3.0 code in Java and Kotlin, compiles with no
  warning (javac 17 with Lombok, kotlinc 1.9.24) against the classes protoc 3.25.5 and protoc-gen-grpc-java 1.75.0
  write from its `.proto`. `./gradlew build`: 5187 tests, none failed. `elcoreRulesCheck -Pstrict` 158 MATCH / 0 DIFF
  / 2 ACCEPTED, `elcoreTreeCheck` 0 differ / 0 missing / 0 extra, as before.
- Files: `GrpcStubRules.java`, `elasticore-template/grpc_svc_client.tmpl` and `kt/grpc_svc_client.tmpl` (the
  `${gRpcDeadline}` slot), `GrpcStubTest`, `GrpcClientTwoXTest`, `GrpcClientDeadlineTest` (new, `elasticore-template`),
  port guide and migration guide (en, ko).
