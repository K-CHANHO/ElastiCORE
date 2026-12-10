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
  writes.
- Not changed: the 3.0 Java and Kotlin search DTOs. There a field an `@extend` child inherits has the model's type
  (issue 483), except one searched by a bare `@search` over JPA, which keeps its `@dtype`
  (`searchable-positional-entity.md`); a field of the entity's own keeps its `@dtype`, except in the Java code over JPA,
  where a property `toSpec` compares is declared with the model's type (`search-dto-model-type.md`); and one a search
  DTO declares itself keeps its `@dtype`. A search DTO declared `@searchable(X)` now gets its entity's parent, so issue
  483's rule reaches its inherited fields too (`searchable-positional-entity.md`).
- Checked: `SearchDtoTest.dtoType_compatibleOutputKeepsTheModelType` (the rule, both outputs: a field a search DTO
  declares itself, `bizInfo: BusinessInfo @dtype(BusinessInfoDTO) @search(eq)`, is `private BusinessInfo bizInfo;` in
  the 2.x-compatible output and `private BusinessInfoDTO bizInfo;` in the 3.0 one; before, the 2.x-compatible output
  was `private BusinessInfoDTO bizInfo;` too),
  `SearchDtoFileTest.anInheritedFieldWithADtoTypeIsDeclaredWithTheModelType` (the issue's `SupplierSrchDTO`, loaded and
  rendered, for four substrings: `private BusinessInfo bizInfo;`, no `BusinessInfoDTO`, `import io.acme.crm.entity.*;`
  and no `import io.acme.crm.dto.*;`) and `InheritedKeyTest.theIssuesModelWritesWhat2xWrites` (the 2.x-compatible
  `SupplierSrchDTO` of the issue's model, without `Plain`, is the 2.x generator's file, stamp aside) fail before the
  change. `elcoreRulesCheck -Pstrict` and `elcoreTreeCheck` report what they did.
- Files: `SearchDtoBaseRules.java`, `SpecFactory.java` (`collectShadowImports`), `SearchDtoTest`, `SearchDtoFileTest`,
  `InheritedKeyTest`.
