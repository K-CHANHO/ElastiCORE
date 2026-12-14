### Bug Fixes (HTTP port runtime - form fields)

#### A form post (`application/x-www-form-urlencoded`) writes what the JSON of the same object writes
- Why (issue 520): `HttpApiClient.toFormData` read the object's Java fields: the name was `field.getName()`, the value
  `toString()`. A GET query and a JSON body of the same DTO go through Jackson, so the three did not agree:
  - `grantType: string @json("grant_type")` was `grant_type` in a query and in a JSON body, and `grantType` in a
    form - not what an OAuth token endpoint reads;
  - an enum with a code went out by its name (`kind=AUTH`, not `kind=ac`);
  - a list went out as one value (`scopes=[read, write]`).
- After: a form's names and values follow the JSON.
  - `HttpApiClient.toFormData` asks `HttpCodecs` for the fields, and `HttpCodecs` reads them from the tree of the
    object: a property under its JSON name, a list as one field for each element (`scopes=read&scopes=write`, as
    `HttpQuery.of` writes a query), nothing for null. A value goes as its JSON text, a decimal in plain digits, and
    when that JSON text is a string, as the string's content.
  - An enum is its `@json` value. A date is the text the DTO's JSON has: a `date` is `2026-12-12` and a `datetime`
    `2026-12-12 10:15:30`, or as their `@format` says, and a `time` `09:30:00`.
  - A `@writeonly` field (`WRITE_ONLY`) is still sent. A form is a request, and a client secret is what a token form
    sends. The JSON leaves it out when it writes, so the form's mapper reads `WRITE_ONLY` as read-write and writes it
    as it writes the rest: under the name the JSON gives it (its `@json`, a class's `@JsonNaming`), in its
    `@JsonFormat` (a `@writeonly` `datetime` is `2026-12-12 10:15:30` too), and also when `WRITE_ONLY` is said on
    a getter or a setter. The form mapper only writes; nothing is read with it.
  - This is 3.1. On 3.0 a date or time value goes as its `toString()`, as before, and a `@writeonly` field is added
    from the field.
  - `elasticore-springboot3` reads the tree with a Jackson 2 mapper that has the Java time and JDK 8 modules (the
    mapper of a JSON body has neither and refuses a date); its `build.gradle` now names the two, which came with
    `spring-boot-starter-webflux` before. `elasticore-springboot4` reads it with a copy of the Jackson 3 mapper that
    writes a JSON body, which has both built in; the JSON body itself is not changed.
  - The port guide (2.2, en and ko) says what a form sends, and that a `MultiValueMap` parameter is sent as it is.
- Upgrading: this changes what goes out for a DTO that uses `@json`, an enum with a code, or a list. Those forms
  were wrong for the server, so nothing has to be done for them. A model that worked around it by naming the Java
  field `grant_type` keeps working. What else changes, because the JSON writes it differently from `toString()`:
  - a `datetime` field of a generated DTO goes in the DTO's JSON format, `2026-12-12 10:15:30` (before,
    `2026-12-12T10:15:30`): the generator gives every `datetime` a `@JsonFormat`, `yyyy-MM-dd HH:mm:ss` or its
    `@format`. A `date` with a `@format` goes in that format (`20261212`, before `2026-12-12`);
  - a fraction of a second of a generated `datetime` is left out, as its pattern has none and the JSON writes it
    (`2026-12-12 10:15:30`, before `2026-12-12T10:15:30.123`);
  - a `time` without seconds gets them (`09:30:00`, before `09:30`);
  - a `LocalDateTime` without a `@JsonFormat` (a hand-written class) keeps its `T` and gets its seconds
    (`2026-12-12T10:15:00`, before `2026-12-12T10:15`). A `LocalDateTime`, a `LocalTime`, an `OffsetDateTime` and a
    `ZonedDateTime` lose the trailing zeros of a fraction of a second (`09:30:15.12`, before `09:30:15.120`); an
    `Instant` keeps them (`.120Z`). An `OffsetDateTime` without seconds gets them too, a `ZonedDateTime` loses its
    zone name, and a `java.util.Date` or a `java.sql.Timestamp` is ISO 8601 text in UTC;
  - a `BigDecimal` that `toString()` writes with an exponent goes in plain digits, as a `money` always did
    (`1000` and `0.00000001`, before `1E+3` and `1E-8`), alone and inside the JSON text of an object. Jackson
    writes no decimal of a scale past 9999 in plain digits; that one goes as the JSON writes it (`1E+10000`), which
    for a `money` that large is a change (before, its 10001 digits);
  - an object or a map inside the object is its JSON text (before, its `toString()`), an `Optional` is its value,
    an empty list is no field (before, `[]`), and a `byte[]` is its Base64 text. A `@JsonRawValue` that holds a
    JSON string is that string's content (`q"1`, before `"q\"1"`);
  - a field the JSON does not write is not sent: `@JsonIgnore`, or a field with no getter in a hand-written class.
    A getter without a field is sent;
  - an object whose JSON cannot be written - a getter that throws, an object that holds itself - fails the call
    (before, the form was sent: the getter not called, the object as its `toString()`);
  - a plain `Map` given as the form is sent as its entries (before, the call failed with
    `InaccessibleObjectException`);
  - the fields go in the order the JSON writes them, the `@writeonly` ones among them (before, in the order the
    class declares them). A server should not depend on that order.

  A port that has to send a form some other way can take a `MultiValueMap` in place of the DTO.
- Not changed: a `MultiValueMap` and a `String` are sent as they are. A `date` without a `@format`, a number
  (but for the `BigDecimal` above), a `money` in its plain digits (`12350`, not the JSON number's `1.235E+4`), a
  boolean, a NaN, a field of a superclass and a null field go as before, and so does a `@JsonRawValue` that holds
  anything but a JSON string: the text it holds, `{"a":1}`. A `multipart/form-data` request still takes its parts
  from the Java fields.
- Checked: `PortFormTest`, through the runtime proxy against a local server, in `elasticore-springboot3` (Jackson 2)
  and `elasticore-springboot4` (Jackson 3):
  - the token form of the issue: `grant_type`, `kind=ac`, `scopes=read&scopes=write`;
  - a `datetime` and a `date` with a `@format` as the generator writes them, and a `time`; a `LocalDateTime`
    without a `@JsonFormat`; a `@writeonly` field with a JSON name, a `@writeonly` `datetime` in the DTO's format, a
    `@writeonly` enum, list and `money`; a `byte[]`; a `@JsonRawValue` that holds a JSON string; an object, a map,
    an `Optional`, a null in a list, a `@JsonIgnore` field, a field without a getter, a getter without a field and
    an object the JSON writes nothing of; a `money` inside an object; a `money` of a scale past 9999. These fail on
    the code before the change;
  - a `date`, a `LocalDate` and a `Duration` without a `@JsonFormat`, a `@writeonly` field without a JSON name,
    `WRITE_ONLY` on a getter and on a setter, also with a getter that is not public, a form of `@writeonly` fields
    alone, a superclass's fields, a number, a decimal and a boolean, a NaN, a `money` (`12350`, `1000`), a
    `@JsonRawValue` that holds an object or text that is not JSON, a `MultiValueMap` and a `String`. These pass
    there too and keep that behaviour.

  `Jackson2CodedEnumFormTest` (Jackson 2 only): an enum written by the `CustomSerializer` the generator gives it on
  Spring Boot 3, alone and in a list. `Jackson2NamingFormTest` and `Jackson3NamingFormTest`: a class-level
  `@JsonNaming` names a `@writeonly` property too (`client_secret`); each fails on the code before the change.
- Files: `HttpApiClient.java`, `HttpCodecs.java` (Jackson 2 and Jackson 3), `elasticore-springboot3/build.gradle`,
  `PortFormTest.java`, `Jackson2CodedEnumFormTest.java`, `Jackson2NamingFormTest.java`, `Jackson3NamingFormTest.java`,
  `elasticore-dsl-port-guide.md` (en, ko).
