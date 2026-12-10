### Bug Fixes (2.x-compatible output - what 2.x writes, issue 475)

#### A search DTO field with `@dtype` keeps the model's type in the 2.x-compatible output
- Why: the `srchdto-type` rule (`SearchDtoBaseRules`) declared a search DTO field with its `@dtype` in every output. 2.x
  declares every search property with the model's type (`SearchDtoSrcFilePublisher`). A field an `@extend` child
  inherits from `bizInfo: BusinessInfo @Embedded @dtype(BusinessInfoDTO)` was `private BusinessInfoDTO bizInfo;` in
  the child's search DTO, with an `import ...dto.*;` 2.x does not write; in 2.x it is `private BusinessInfo bizInfo;`.
  A 2.x project moving to `elcore3` with `output = 'v2'` saw the type of the property change.
- After: in the 2.x-compatible output the rule leaves the model's type, and the search DTO's import list takes the
  packages of the model types, as 2.x's shadow model does (`SpecFactory`; only the 2.x-compatible file rules read
  that list). The file is the one 2.x writes.
- Not changed: the 3.0 Java and Kotlin search DTOs, where a field of the entity's own keeps its `@dtype` and one an
  `@extend` child inherits has the model's type (issue 483).
- Checked: `SearchDtoTest.dtoType_compatibleOutputKeepsTheModelType` (the rule, both outputs),
  `SearchDtoFileTest.anInheritedFieldWithADtoTypeIsDeclaredWithTheModelType` (the issue's `SupplierSrchDTO`, loaded and
  rendered, for four substrings: `private BusinessInfo bizInfo;`, no `BusinessInfoDTO`, `import io.acme.crm.entity.*;`
  and no `import io.acme.crm.dto.*;`) and `InheritedKeyTest.theIssuesModelWritesWhat2xWrites` (the 2.x-compatible
  `SupplierSrchDTO` of the issue's model, without `Plain`, is the 2.x generator's file, stamp aside) fail before the
  change. `elcoreRulesCheck -Pstrict` and `elcoreTreeCheck` report what they did.
- Files: `SearchDtoBaseRules.java`, `SpecFactory.java` (`collectShadowImports`), `SearchDtoTest`, `SearchDtoFileTest`,
  `InheritedKeyTest`.
