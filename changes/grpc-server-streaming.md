### Features (v3 gRPC port - server streaming)

#### A `return:` written `stream X` generates a server-streaming rpc, its stubs and its .proto line
- Why: one unary gRPC message carries up to the default 4 MB, so a file cannot go back in a single
  call. A `.proto` says that with `returns (stream X)`, and the DSL had no way to declare it: ports
  were unary only, and the generated `.proto` never wrote `stream`. A project that needed it wrote
  the `.proto` by hand, outside the model (issue 462).
- Before: `return: stream FileChunk` was taken as a type name of its own - the `.proto` wrote
  `returns (stream FileChunk)` as the output message's name and collected a message that does not
  exist, and the stubs named `stream FileChunk` as a Java type.
- After: the `stream` is read off the return type and kept on the rpc.
  - `.proto`: `rpc fetch (FileFetchReq) returns (stream FileChunk);`
  - client: an `Iterator`, one message read at a time, in Java and in Kotlin. For a plain `dto:`
    return each `next()` converts the message with `Mapper.of`, as a unary call does (issue 462,
    2026-12-09); a type marked `proto` returns the stub's own `Iterator<FileChunk>`.
  - server stub: the signature is unchanged (`StreamObserver<FileChunk>` already takes many
    messages); the example body says to call `onNext` for each message before `onCompleted`.
  - The message collected is `FileChunk` itself: the `stream` is on the rpc, not on the type.
- The conversion is per message, as it is read: nothing is gathered first. A caller that wants no
  copy per message marks the type `proto` and reads the message itself.
- `stream` on a method of a port that is not a `proto` port is a warning, not a failure: the method
  still generates, returning the type without `stream` (`FileChunk download(...)`), which compiles.
- Client streaming and bidirectional streaming are not read - they change the input side as well.
  The 2.x generator (`output = 'v2'`) is unchanged, and a port without `stream` generates exactly
  what it did.
- Checked: `ProtoArtifactTest.serverStreamingRpc_returnsStreamOfItsOutputMessage` for the `.proto`
  line and the collected message; `GrpcStubTest.javaProvider_ofAStreamingRpcSendsEachMessage`,
  `javaClient_ofAStreamingRpcReturnsAnIterator`, `kotlinClient_ofAStreamingRpcReturnsAnIterator`,
  `javaClient_ofAStreamingRpcConvertsEachMessageToTheDto` and
  `kotlinClient_ofAStreamingRpcConvertsEachMessageToTheDto` for the stubs in both languages;
  `GrpcServerStreamingTest` from the model through the generator, a plain and a `proto` return and
  the generated interface of an HTTP port. The shape was confirmed against a hand-written `.proto` serving
  10 MB as 160 x 64 KB chunks over Armeria 1.32 / grpc-java 1.72, reassembled byte for byte.
- Files: `ProtoServiceSpec`, `SpecFactory`, `ProtoBaseRules`, `GrpcStubRules`, `ProtoArtifactTest`,
  `GrpcStubTest`, `elasticore-dsl-port-guide.md` (and `ko/`).
