### Bug Fixes (search DTO - `@searchable(X)`, issue 475)

#### A search DTO declared `@searchable(X)` is searched by `X`, and the JPA mappers write its `toSpec`
- Why: a plain `entity @dto` declares its search DTO with the positional `@searchable(BusinessInfo)`, and a model may
  write one so. 2.x reads the entity from `@searchable(entity=X)` or `@searchable(X)` (`AbstractDataModel`), but the
  rule engine read only `searchable.entity` (`SpecFactory.viewedEntityOf`): the search DTO was not seen as a view of
  its entity, and no output wrote its `toSpec`. The 2.x-compatible `CoreService` of a plain `entity @dto` with a key
  calls `CrmMapper.toSpec(searchDTO)`, as 2.x's does, and did not compile
  (`no suitable method found for toSpec(ProfileSrchDTO)`); a hand-written call that compiled with 2.x did not either.
  `RulesGenRunner.warnSearchedElsewhere` read only `searchable.entity` too, so a positional one declared in another
  domain than its entity was not said.
- After: both read `DataTransferAnnotation.META_SEARCHABLE_NAME`, as 2.x does, so such a search DTO is a view of `X`
  in every output. What changes:
  - The JPA mappers write its `toSpec` pair, in the 2.x-compatible output and in the 3.0 Java and Kotlin code
    (layered, hexagonal, DDD), as for a search DTO declared `@searchable(entity=X)`. In the 2.x-compatible output it
    is the pair 2.x writes for the `XSrchDTO` of a plain `entity @dto`. For a search DTO written `dto @searchable(X)`
    it also sets the fields that search DTO already held and 2.x's does not (`lineId` and `order` of
    `LineQuery: dto @searchable(OrderLine)`); for a `@rollup` child it is a `Specification` of the child where 2.x's
    is of the target, as for an exposed child already. MyBatis and MongoDB write no `toSpec`: their mappers do not
    change.
  - The 3.0 search DTO, Java and Kotlin, over JPA, MyBatis and MongoDB, lists what its sort may name
    (`SORTABLE_PROPERTIES` / `sortableProperties()`: the values the search's response shows, its key and its default
    order), as one declared `@searchable(entity=X)` does. A sort by a property not in the list - by `sortCode` or
    `sortColumn` - is now refused (400, code `no-such-property`) by its `getSort()`; before, any property sorted. A
    project that names its own `interface.sortable` is not checked, and the run says so, as before. The
    2.x-compatible search DTO lists nothing, so any property may be sorted by, as before.
  - The default order now comes from the entity's `@sort` when the search DTO declares none: with
    `Vendor: entity @dto @sort(vendorNm-)`, `VendorSrchDTO` has `sortCode="vendorNm-"` in the 2.x-compatible output
    and the 3.0 Java and Kotlin code (over JPA, MyBatis and MongoDB), as a search DTO declared `@searchable(entity=X)`
    has (2.x has no `@sort`); before, it had none. A positional search DTO's own `@sort` was left out with a DSL
    warning, no entity being known (`region is not a field of VendorQuery`); it is now its default order.
  - Under a DDD or hexagonal bundle, the search DTO of an aggregate member (held through cascade, a root's
    `@OneToMany`, or `@aggregate(X)`) declared so is still written, now with the above. Read as the member's view, it
    stood inside the member's aggregate, and `ddd-search-dto` declined it; that rule now declines a member's search
    DTO only when it names the member by `@template` or `@searchable(entity=X)`, as before.
  - A positional one declared in another domain than its entity is said as `@searchable(entity=X)` is, and the
    warning quotes the declaration as written (`@searchable(Company)`).
  - The TypeScript client does not change (for a 3.0 and a 2.x-compatible server alike).
- Who sees it: a model with a plain `entity @dto` (no `@expose`, `@service` or `@pageable`), or a search DTO written
  `@searchable(X)`. The templates and samples declare neither, so no committed file changes.
- Checked: `MapperSpecTest.aPositionalSearchableNamesTheEntitySearched` (the spec of the issue's
  `BusinessInfoSrchDTO`, loaded: its `toSpec` is the 2.x generator's text, and the 3.0 one's head),
  `DeclaredSearchDtoRelationTest.aPositionalSearchableIsSearchedByItsEntity` (`toSpec(VendorSrchDTO)` of
  `Vendor: entity @dto` and `toSpec(BranchQuery)` of `BranchQuery: dto @searchable(Branch)`, in the 2.x-compatible
  and the 3.0 run) and `aPositionalSearchableOfAnotherDomainsEntityIsReported` fail before the change.
  `AggregateMemberSearchDtoTest` (DDD, Java and Kotlin: the search DTOs of members held through cascade, a root's
  `@OneToMany` and `@aggregate(X)`, and a `dto @searchable(X)` of one, are written and have their `toSpec`; a member's
  `@pageable` and `@template` search DTOs are still not written) fails without the `ddd-search-dto` change
  (`ProfileSrchDTO.java ... expected: <1> but was: <0>`). `InheritedKeyTest.theIssuesModelWritesWhat2xWrites`: the
  2.x-compatible `BusinessInfoSrchDTO` and `CrmMapper` of the issue's model are the 2.x generator's. Generated before
  and after: the issue's model with `Vendor: entity @dto` (2.x-compatible; 3.0 layered, hexagonal, DDD and Kotlin over
  JPA; layered Java and Kotlin over MyBatis and MongoDB; the TypeScript client), aggregate members under DDD and
  hexagonal (Java and Kotlin, JPA; Java over MyBatis and MongoDB), and `@sort` on a plain `entity @dto` and on a
  `dto @searchable(X)`: the files that differ are the ones listed above. Compiled (javac 17): the 2.x-compatible
  output of `AggregateMemberSearchDtoTest`'s model without `NoteQuery` failed with 9
  `no suitable method found for toSpec(...)` (`ProfileSrchDTO`, `NoteSrchDTO`, `LineQuery`, 3 each) and compiles now.
  `NoteQuery: dto @template(Note) @searchable` brings 10 errors of its own in `NoteCoreService`
  (`NoteDTO cannot be converted to NoteQuery`, ...), before and after, so the whole model has 19 before and 10 now
  (2.x's own output has 3 there). The 3.0 layered, DDD and hexagonal Java outputs of the whole model, and the
  2.x-compatible and 3.0 layered output of the issue's model with `Vendor`, compile.
  `elcoreRulesCheck -Pstrict` and `elcoreTreeCheck` report what they did.
- Files: `SpecFactory.java` (`viewedEntityOf`), `RulesGenRunner.java` (`warnSearchedElsewhere`),
  `DddAggregateRules.java` (`ddd-search-dto`), `MapperSpecTest`, `DeclaredSearchDtoRelationTest`,
  `AggregateMemberSearchDtoTest` (new), `InheritedKeyTest`.
