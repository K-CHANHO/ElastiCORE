### Bug Fixes (2.x-compatible output - what 2.x writes, issue 475)

#### A search DTO field with `@dtype` keeps the model's type in the 2.x-compatible output
- Why: the `srchdto-type` rule (`SearchDtoBaseRules`) declared a search DTO field with its `@dtype` in the
  2.x-compatible output too. 2.x declares every search property with the model's type (`SearchDtoSrcFilePublisher`).
  A field an `@extend` child inherits from `bizInfo: BusinessInfo @Embedded @dtype(BusinessInfoDTO)` was
  `private BusinessInfoDTO bizInfo;` in the child's search DTO, with an `import ...dto.*;` 2.x does not write; in 2.x
  it is `private BusinessInfo bizInfo;`. A 2.x project moving to `elcore3` with `output = 'v2'` saw the type of the
  property change.
- After: in the 2.x-compatible output the rule leaves the model's type, returning before it reads the `@dtype` (so
  `inheritedKeepsTheModelType` and `readByToSpecAsTheModelType`, which it asks after, are reached by the 3.0 code
  only and no longer ask for the output), and the search DTO's import list takes the packages of the model types, as
  2.x's shadow model does (`SpecFactory`; only the 2.x-compatible file rules read that list). The file is the one 2.x
  writes. So is a `@dtype` of another base type: `code: string(20) @dtype(Integer)` is `private String code;` where it
  was `Integer`, and the two ends of `qty: int @dtype(Long) @search(between)` are `Integer qtyFrom` and
  `Integer qtyTo`, as 2.x writes them, where they were `Long qtyFrom` and `Integer qtyTo` (the DTO and the mapper of
  such a field still do not compile in this output, as 2.x's do not: `dtype-other-base-type.md`).
- Not changed: the 3.0 Java and Kotlin search DTOs. There a field an `@extend` child inherits has the model's type
  (issue 483), except one searched by a bare `@search` over JPA, which is typed as one of the entity's own
  (`searchable-positional-entity.md`); a field of the entity's own keeps its `@dtype`, except in the Java and Kotlin
  code over JPA, where a property `toSpec` compares is declared with the model's type (`search-dto-model-type.md`,
  `kotlin-search-dto-matches-java.md`), and a `@dtype` of another base type, which `dtype-other-base-type.md` decides;
  and one a search DTO declares itself keeps its `@dtype`. A search DTO declared `@searchable(X)` now gets its
  entity's parent, so issue 483's rule reaches its inherited fields too (`searchable-positional-entity.md`).
- Checked: `SearchDtoTest.dtoType_compatibleOutputKeepsTheModelType` (the rule, both outputs: a field a search DTO
  declares itself, `bizInfo: BusinessInfo @dtype(BusinessInfoDTO) @search(eq)`, is `private BusinessInfo bizInfo;` in
  the 2.x-compatible output and `private BusinessInfoDTO bizInfo;` in the 3.0 one; before, the 2.x-compatible output
  was `private BusinessInfoDTO bizInfo;` too),
  `SearchDtoFileTest.anInheritedFieldWithADtoTypeIsDeclaredWithTheModelType` (the issue's `SupplierSrchDTO`, loaded and
  rendered, for four substrings: `private BusinessInfo bizInfo;`, no `BusinessInfoDTO`, `import io.acme.crm.entity.*;`
  and no `import io.acme.crm.dto.*;`) and `InheritedKeyTest.theIssuesModelWritesWhat2xWrites` (the 2.x-compatible
  `SupplierSrchDTO` of the issue's model, without `Plain`, is the 2.x generator's file, stamp aside) fail before the
  change. `BaseTypeDtypeTest.jpaSearchesByTheModelTypeButABareSearchKeepsItsText`, which #514 wrote with the
  2.x-compatible `Integer code`, asserts `String code` since this branch merged it; the 2.x generator writes
  `private String code;`, `private Long amount;` and `Integer qtyFrom`, `Integer qtyTo` for that model.
  `elcoreRulesCheck -Pstrict` and `elcoreTreeCheck` report what they did.
- Files: `SearchDtoBaseRules.java`, `SpecFactory.java` (`collectShadowImports`), `SearchDtoTest`, `SearchDtoFileTest`,
  `InheritedKeyTest`, `BaseTypeDtypeTest`.
