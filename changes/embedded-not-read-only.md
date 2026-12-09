### Bug Fixes (2.x generator - an embedded value in the DTO)

#### The nested DTO of an embedded value declared with `@dtype` is no longer documented READ_ONLY
- Why (issue 467): in the DTO an entity gets (`@expose`, `@service` or `@dto`), the 2.x generator marked every
  nested DTO it added - `bizInfo: BusinessInfo @Embedded @dtype(BusinessInfoDTO)` as well as
  `branch: Branch @ManyToOne` - with `@Schema(..., accessMode = Schema.AccessMode.READ_ONLY)`. The mark (2.2.260703)
  is for a relation, whose request sets it through the flattened FK id field (`branchBranchId`). An embedded value
  has no such field: its nested DTO is the only way a request sends it. With `@dtype`, Swagger UI left `bizInfo` out
  of the request body of save and update, and client generators made it read-only (orval:
  `readonly bizInfo?: BusinessInfoDTO;`), while the server still read and saved it (the mapper's `toEntity` copies
  it). It was also uneven: the entity that declares the field got the mark, one that inherits it through `@extend`
  did not. `SrcFilePublisher.processDeferredField` knew whether the field's type is `@embeddable` and did not use it.
- Without `@dtype`, or when `@dtype` names no DTO the model has (a bare `@dtype` or `@dto`, or a misspelled name), the
  mark is right and stays: the 2.x mapper copies such a field into the DTO (`toDTO`) but not back. Toward the entity
  it looks for the DTO that `@dtype` names - without a value, one named after the type (`BusinessInfo`) - finds none
  and skips the field (`MapperSrcPublisher`, in the `mapping` method with an `EntityManager` too), so a request cannot
  set it. The new check copies the mapper's value test and DTO lookup: `@dtype` has a value, and `findDTO` finds the
  DTO it names. Issue 484 is about how the rule engine (v3 and the 2.x-compatible output) writes the field without
  `@dtype`.
- After: the 2.x `CustomerDTO` has `@Schema(description = "bizInfo"  )` on `private BusinessInfoDTO bizInfo;`, as an
  inheriting entity's DTO already had. A `@ManyToOne`/`@OneToOne` nested DTO keeps `accessMode = READ_ONLY`, and so
  does an embedded value without `@dtype` (`Plain.bizInfo: BusinessInfo @Embedded`) or whose `@dtype` names no DTO
  the model has.
- 2.x: a DTO field whose type is an `@embeddable` entity with a DTO and whose `@dtype` names a DTO
  (`bizInfo: BusinessInfo @Embedded @dtype(BusinessInfoDTO)`, or `@dto(BusinessInfoDTO)`, or the same field without
  `@Embedded`) loses `accessMode = Schema.AccessMode.READ_ONLY`, in the DTO of an `@expose`, `@service` or `@dto`
  entity. The OpenAPI document lists the field in request bodies again; the JSON (de)serialization does not change.
  Nothing else moves. The rule engine (v3, the 2.x-compatible output, Kotlin) never wrote the mark on an embedded
  value - its `SpecFactory.resolveDeferredFields` leaves embeddables out - so its output does not change, and the
  `@Schema` line of such a field is now the same in 2.x and in the 2.x-compatible output. (Without `@dtype` the two
  still differ as before: 2.x writes the field, the 2.x-compatible output leaves it out.)
- Checked: `EmbeddedDtoFieldTest` on the issue's model: the 2.x `CustomerDTO` (`bizInfo` without `accessMode`,
  `branch` still READ_ONLY), the 2.x `CompanyDTO` against the inheriting `SupplierDTO`, and the three 2.x DTOs against
  the 2.x-compatible output fail before the change and pass after; the 2.x `PlainDTO` (`bizInfo` without `@dtype`
  keeps READ_ONLY), the 2.x `BareDtoDTO`, `BareDtypeDTO` and `TypoDtypeDTO` (a bare `@dto` / `@dtype`, and
  `@dtype(BizInfoDTO)` with no such DTO: READ_ONLY too) and the v3 `CustomerDTO` pass before and after.
  `NestedRelationSchemaTest` and `RequiredReferenceDtoTest` pass. `./gradlew build` leaves the template as committed
  (its `Address` has no `@dto`, so no DTO of the template carries it).
- Files: `SrcFilePublisher.java` (`processDeferredField`), `EmbeddedDtoFieldTest.java`.
