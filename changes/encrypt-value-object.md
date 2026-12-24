### Features (`@encrypt` on a field of a value object)

#### A value object's field can be `@encrypt` - kept encrypted in every place the value is embedded, not searched (issue 554, step 1)
- Why: `@encrypt` on a field of an `@embeddable` stopped the build, so a phone or an e-mail kept in a contact, a company's
  details or a payment card had to leave its value object, or be encrypted with the env.yml converter - whose column keeps
  the declared length (the ciphertext of a `string(20)` is 147 characters, of a `string(100)` 575) and which writes no index. The parts that encrypt were
  already there: the JPA converter, MyBatis's type handler and the column lengths of the entity and of the DDL.
- Now: `@encrypt` / `@encrypt(digits)` on a value object's string field is kept encrypted like an entity's own, under
  `@Embedded` and under `@embedded(prefix)`, in JPA and MyBatis, Java and Kotlin, layered, ddd and hexagonal. The other
  refusals hold for it (not a single string, a key, `@unique`, `@formula`, an unknown mode); MongoDB and the
  2.x-compatible output still stop the build.
- Not searched: a value object has no blind index (its owner's row would have to write it - step 2 of issue 554). A search
  the model writes on the field (`@s(eq)`, `@search(...)`) stops the build ("a search (@s(eq)) of an encrypted field of a value
  object is not written yet"). What the loader adds to an `@dto` value object's fields (`autosearch`) counts as no search: no
  `phoneBidx`, no error, and the value object's own search DTO and the TypeScript client's search type leave the field out.
  An entity's own `@encrypt` field is as before, an `@dto` entity's included: it keeps its index.
- `@embedded(prefix)` wrote the column's name alone in each `@AttributeOverride`, which replaces the field's own `@Column`: with
  Hibernate's `ddl-auto` an encrypted column was 255 characters, not 575. The override of an encrypted field now says
  its `length` (`columnDefinition` for a `text` field); every other override is written as it was.
- A search by a whole value object that holds an encrypted field would compare its ciphertext columns and find nothing. It can
  happen in a declared search DTO (`@searchable(entity=...)`), and the model's own words decide, as the same model without `@encrypt`
  would search it: a search mark the model wrote - `buyer: Contact @search(eq)` in the DTO, or `@s(eq)` on the entity's field that
  the DTO carries - or `buyer: Contact` declared in an `@expose` DTO (which derives an equality) stops the build, with a message that
  names the DTO and the field. Where that model would search the value without the model saying so - the entity's field carried into an
  `@expose` DTO, or the loader's `autosearch` - the value object is left out, and nothing is said. In any other DTO it is written as
  for a value object without `@encrypt` (no condition; a plain property where the DTO declares it). With no declared search DTO,
  `@s(eq)` on the entity's field builds, and the entity's generated search has its own fields only, as with a plain value object.
  `@ref(buyer.phone) @search(eq)` and `words:` over it were refused already, a sort by `buyer.phone` answers 400
  `no-such-property`, and the Ossie model leaves the columns out - each now has a test. A default `@sort(buyer.phone)` or `@sort(buyer)` of the
  entity is warned about, as `@sort(phone)` on an entity's own encrypted field is: the default order stays, and every search
  without a sort answers in the order of the ciphertext.
- Output change: a model without `@encrypt` in a value object generates what it did (the existing
  `aModelWithoutEncryptIsWrittenAsBefore` is unchanged).
- Checked: `EncryptFieldTest` (JPA and MyBatis x Java and Kotlin x layered, ddd and hexagonal: the converter or the handler on both
  values, the lengths, the override, the DDL and the migration, no index anywhere, the value object's search DTO and the sort,
  the TypeScript client, the Ossie model, the refusals); over HTTP with the database read by JDBC: `elasticore-template-ddd`
  `HandoverEncryptTest` (JPA, hexagonal: a create, PUT, PUT /batch, an update by condition, a command and GraphQL leave `v1:` in the
  four columns; Hibernate makes the prefixed ones 147 and 575) and `elasticore-template-mybatis`
  `ShopApi.anEncryptedFieldOfAValueObjectIsKeptEncryptedInBothColumns`.
- Guides: annotation guide `@encrypt` and DSL guide, English and Korean.
- Files: `SpecFactory.java`, `SortablePaths.java`, `EncryptRules.java`, `JpaEntityBaseRules.java`, `EntitySpec.java`, `EncryptFieldTest.java`, `SortablePathsTest.java`,
  `elasticore-template-ddd` (`Party`, `Handover`, `HandoverEncryptTest`), `elasticore-template-mybatis` (`Party`, `Handover`,
  `ShopApi`), `elasticore-annotation-guide.md`, `elasticore-dsl-guide.md` (en, ko).
