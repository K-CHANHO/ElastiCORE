### Bug Fixes (label bundle - `{0}` of a field error)

#### The label bundle keys every field of a DTO by the DTO, so `{0}` of a request's field error says its label (issue 468)
- Why: a field's message that says `{0}` (issue 398) names the field by the label bundle's `<Type>.<field>`, the class
  that holds the field - for a request, its DTO (`ItemDTO.name`, `BeanValidation.labelKeyOf`). The bundle had keys for
  the entities' fields and for the fields a DTO holds itself, not for those it takes from its entity or its
  `@template`, so `{0}` said the property name (`name is required`) where the TypeScript client and an export's titles
  said the label. A DTO generated from an entity had keys only for its relations and enumerations, which the loader
  puts in its own body; declaring the DTO with `@template` lost even those.
- What: `LabelCatalog` writes, for every DTO of the model - generated from an entity, declared with `@template`, a
  search DTO - a `<Dto>.<field>` key for each field it carries: the fields it holds itself, as before, then each field
  it takes from its entity, `@template`, `@searchable` entity or parent DTO under a name it does not hold, with that
  field's label - the `--` text in the default file, `@label(en=...)` in `_en`, and so on, the `labelLanguage` file as
  before. A field the DTO declares keeps its own label, and has no key when its line gives none: the line replaces the
  template's field as a whole, and the TypeScript client and OpenAPI say the property name there, so `{0}` does too.
  An `@extend` DTO's inherited fields get keys under its own name, as Bean Validation names a violation after the leaf
  bean's class. The runtime is unchanged.
- Changed output: `i18n/<domain>-labels*.properties` gains these lines; no line written before changes or goes away. A
  domain whose DTO takes a translated label from another domain's entity (`@template(lib:Book)`) now writes the
  bundle, or a file for a language it had none in (`desk-labels_ja.properties`); as a domain's label file counts as a
  translation (`SearchExport`, `SchemaInfo`), a `ja` request to its export is then answered in Japanese, with the raw
  column names where the domain has no Japanese label. A message of the project's own that says `{0}` says the label
  for these fields too, as issue 398 describes; the generated message bundles have no such message.
- Checked: `LabelTranslationGenerationTest.everyFieldOfADtoHasTheLabelOfTheFieldItComesFrom` (a generated `ItemDTO`
  and `ItemSrchDTO`, a `@template(Post)` DTO with a field of its own and one declared again without a label) failed
  before the change with `expected: <Item name> but was: <null>` for `ItemDTO.name`.
  `FieldErrorValuesTest.aDtosFieldIsSaidByItsLabel` names its bean as the request body is named, `AccountDTO` - the
  other tests name it `Account`, the entity, which is why they did not see this - and failed with `expected: <Annual
  revenue can be at most 100> but was: <annualRevenue can be at most 100>` until its label bundle had the line the
  build now writes. `prCheck` passes, `elcoreRulesCheck -Pstrict` 158 MATCH / 0 DIFF / 2 ACCEPTED, `elcoreTreeCheck` 0
  differ / 0 missing / 0 extra; tests: `elasticore-base` (2280), `elasticore-springboot3` (510),
  `elasticore-springboot4`, the pet store (206), whose `petstore-labels_en.properties` gains `ItemDTO.unitCost` and
  `ItemSrchDTO.unitCost`.
- Files: `LabelCatalog.java`, `LabelTranslationGenerationTest.java`, `FieldErrorValuesTest.java`,
  `elasticore-springboot3/src/test/resources/i18n/crm-labels.properties`, `crm-labels_en.properties`,
  `crm-labels_ko.properties`.
