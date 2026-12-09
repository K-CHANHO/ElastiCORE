### Bug Fixes (search DTO - `@searchable(X)`, issue 475)

#### A search DTO declared `@searchable(X)` is searched by `X`, and the mapper writes its `toSpec`
- Why: a plain `entity @dto` declares its search DTO with the positional `@searchable(BusinessInfo)`, and a model may
  write one so. 2.x reads the entity from `@searchable(entity=X)` or `@searchable(X)` (`AbstractDataModel`), but the
  rule engine read only `searchable.entity` (`SpecFactory.viewedEntityOf`): the search DTO was not seen as a view of
  its entity, and no output wrote its `toSpec`. A hand-written call to `toSpec(BusinessInfoSrchDTO)` that compiled
  with 2.x did not compile with the 2.x-compatible output. `RulesGenRunner.warnSearchedElsewhere` read only
  `searchable.entity` too, so a positional one declared in another domain than its entity was not said.
- After: both read `DataTransferAnnotation.META_SEARCHABLE_NAME`, as 2.x does. The 2.x-compatible mapper has the
  2.x generator's `toSpec(XSrchDTO)` pair. The 3.0 Java and Kotlin mappers write it too, and the 3.0 search DTO lists
  what its sort may name (`sortableProperties`), as a search DTO declared `@searchable(entity=X)` already does. A
  positional one declared in another domain is said as `@searchable(entity=X)` is, and the warning quotes the
  declaration as written.
- Who sees it: a model with a plain `entity @dto` (no `@expose`, `@service` or `@pageable`), or a search DTO written
  `@searchable(X)`. The templates and samples declare neither, so no committed file changes.
- Checked: `MapperSpecTest.aPositionalSearchableNamesTheEntitySearched` (the spec of the issue's
  `BusinessInfoSrchDTO`, loaded: its `toSpec` is the 2.x generator's text, and the 3.0 one's head),
  `DeclaredSearchDtoRelationTest.aPositionalSearchableIsSearchedByItsEntity` (`toSpec(VendorSrchDTO)` of
  `Vendor: entity @dto` and `toSpec(BranchQuery)` of `BranchQuery: dto @searchable(Branch)`, in the 2.x-compatible
  and the 3.0 run) and `aPositionalSearchableOfAnotherDomainsEntityIsReported` fail before the change.
  `elcoreRulesCheck -Pstrict` and `elcoreTreeCheck` report what they did.
- Files: `SpecFactory.java` (`viewedEntityOf`), `RulesGenRunner.java` (`warnSearchedElsewhere`), `MapperSpecTest`,
  `DeclaredSearchDtoRelationTest`.
