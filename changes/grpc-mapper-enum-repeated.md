### Bug Fixes (runtime - `Mapper` between a DTO and a protobuf message)

#### `Mapper.of` converts an enumeration by its constant's name, and a nested DTO or a list of them to protobuf messages
- Why (issue 528): the gRPC client of a proto port with `@client` - the one the code 2.x generates (`output = 'v2'`),
  and the 3.0 code's again since issue 485, in Java and Kotlin - converts a plain `dto:` type with
  `Mapper.of(input, builder)` and `Mapper.of(response, output)`.
  - An enumeration was not copied, either way. Its target type is the other enum, so `MappingUtils.copy` took it for a
    nested object and called a constructor an enum does not have: the field was left unset, with only
    `Warning: Failed to copy field orderType -> orderType` on standard error, and the request went out with
    protobuf's default.
  - A `List<OrderLine>` went into `addAllLines(Iterable<? extends OrderLine>)` with the DTOs themselves: the item type
    is a wildcard, so the list was passed on as it was. The call failed when the message was written
    (`ClassCastException`: the DTO cannot be cast to the message). With the type known, the mapper would still have
    called a constructor a protobuf message does not have. A list of DTO enums for a repeated enum never got in:
    `addAllXxx` threw a `ClassCastException` at its first item, and the mapper left the field empty.
  - A single nested DTO sent as a message (`setOptions(MessageOptions)`, or `setOptions(MessageOptions.Builder)`) took
    that constructor too, and was left unset with the warning.
- After (`MappingUtils.convertObject`, for a field and for each item of a list):
  - An enumeration goes to the other enumeration's constant of the same name, both ways, the items of a repeated enum
    too. By the name, not the code of an `@json(code)` enumeration: the `.proto` declares the enumeration's constants
    by name, numbered from 0. A constant with no counterpart is null: protobuf's `UNRECOGNIZED` makes the DTO's field
    null; a builder refuses null, so a DTO constant the protobuf enum lacks leaves its field unset, as a null value
    did. With `skipNull(true)` such a null is skipped like any other, and the target keeps its value.
  - A protobuf message is made through its `newBuilder()`, filled by `Mapper` and built. A setter that takes the
    message's `Builder` gets the builder. A message of that very type goes into such a setter as its own
    `toBuilder()`, and a builder of the message goes into a setter of the message built (into one of the `Builder`
    as it is): copied field by field either would have every member of a oneof set and every field marked present. For
    `addAllXxx(Iterable<? extends Item>)` the item type is the wildcard's bound. A target that has only
    `addXxx(Item)` for the list gets each item, made the same way; before, the whole list was taken for one nested
    object.
  - A message is made only from an object that has a property of one of its names. An enum, an array, a value of a class
    in `java.` or `javax.` - a number, a text, a date - or an object with no such property (a date class of another
    library) is not made into one, which would hold only defaults; nor is a protobuf message or builder of another class
    (an `Int64Value` for a `UInt64Value`), which would be copied by name. A message-typed field (`Int64Value`,
    `Timestamp`, `Any`) stays unset with the warning, as before. A repeated message stays empty, with the same warning;
    before, such items went into its list as they were, and the call failed when the message was written. A DTO with a
    property of the message's name is made into one even when that property is null.
  - A null in a list - a null item, or an enumeration constant with no counterpart - is left out, for `addAllXxx` and
    for `addXxx` alike (`addXxx` already left a null item out). A protobuf builder takes no null: it refuses a list of
    messages that holds one, and stops adding an enum list at the null.
  - A list setter with a wildcard - `setItems(List<? extends OrderItemDTO>)`, as Kotlin writes it for a list of an
    open class - takes the bound as its item type, so the list of a message read into such a DTO holds DTOs. Before,
    it held the messages themselves.
  - A protobuf class is told by the name of the class it extends (`com.google.protobuf.GeneratedMessage...`), as the
    mapper already told a message to read from, so the library still runs without protobuf-java.
  - A null list or enumeration adds nothing, and `build()` succeeds; an empty list stays empty.
- Changes for other mappings: `Mapper.of` between two of your own classes, and `JoinSpec.findAll(em, dtoClass)`, which
  maps the rows of its query with it, take the same path:
  - an enum whose target is an enum of another class was left unset with the warning; it gets the constant of the
    same name now, or null (skipped with `skipNull(true)`);
  - an enum constant with a body (a class of its own) was left unset with the warning even into its own enum; it is
    copied now;
  - a list setter with a wildcard whose bound is a class gets items of that class where the source's items are of
    another one; before, it got the source's items as they were. A bound that is generic itself
    (`List<? extends Map<String, ?>>`) gets the items as they are, as before;
  - an `addAllXxx` method no longer receives null items: `[a, null, b]` gives `[a, b]`;
  - a target with only `addXxx(Item)` for a list gets each item: before, `addTag(String)` got `"[a, b]"` as one tag,
    and `addItem(ItemDto)` one `ItemDto` made from the list itself.

  Every other nested object is still made with its constructor.
- Not changed: `bytes`, and a date or a decimal read back from a message.
- Checked: `MapperProtobufTest`, in `elasticore-springboot3` and `elasticore-springboot4`, with protobuf-java's own
  messages (3.25.5, a test dependency of both, the version the template and the port guide's gRPC build use):
  - `DescriptorProto` and `FieldDescriptorProto` (proto2): a DTO enum with codes to `Label` and back, by name; a list
    of DTOs to `addAllField`, written and read back, and the repeated message to a list of DTOs, also through a setter
    with a wildcard; a nested DTO to `setOptions` and back; a setter that takes `MessageOptions.Builder`, with a DTO
    and with a `MessageOptions`, and a `DescriptorProto` into its own builder: its options equal to the source's; a
    target with only `addField`; `FieldOptions.targets`, a repeated enum, both ways; a null item and a constant with
    no counterpart in a list, left out, also for a target with only `addKind`; a `MessageOptions.Builder` and a
    `Value.Builder` into a setter of the message: built, equal to the source;
  - `Field` (proto3): its `Kind` both ways, and `UNRECOGNIZED` (`setKindValue(99)`) to null over the DTO's value;
  - a text for `Option.value` (an `Any`), a `Long` for an `Int64Value`, a value class with no property of `Timestamp`'s
    names and an `Int64Value` for a `UInt64Value`: unset; a `List<String>` for `ListValue`: empty, with the warning; a
    DTO whose only property of `MessageOptions`' names is null: made into one;
  - an enum between two DTOs, to the other class's constant and to null, and with `skipNull`; an enum constant with a
    body; a `Map` row, as `JoinSpec.findAll` maps one; a wildcard with a generic bound: the same `Map`s;
  - a DTO constant `Label` lacks; a null list, an empty list and a null enum: unset or empty, and `build()` succeeds.

  On the code before the change 20 of the 26 fail; the six that pass there too keep that behaviour: a text or a
  `Long` for a message, an `Int64Value` for a `UInt64Value`, `skipNull`, the wildcard with a generic bound, the
  constant `Label` lacks, and null or empty values. The same mapping, run outside the build against protobuf-java
  4.33.2, gives the same result.
- Guides: the port guide's "4. gRPC Port" and the migration guide's "3.0 -> 3.1" (en, ko) listed an enumeration and a
  nested DTO sent as a message among what `Mapper` leaves unset; they say what it converts now. The gRPC client's entry
  of this release (`grpc-client-dto-signature.md`, issue 485) listed them too, and no longer does.
- Files: `MappingUtils.java`, `MapperProtobufTest.java`, `build.gradle` of `elasticore-springboot3` and
  `elasticore-springboot4`, `elasticore-dsl-port-guide.md` and `elasticore-migration-guide.md` (en, ko),
  `changes/grpc-client-dto-signature.md`.
