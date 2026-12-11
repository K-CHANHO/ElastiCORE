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
  - The search DTO now has its entity's parent, so issue 483's rule reaches it: a field the entity inherits through
    `@extend`, or from `X` of a `@rollup(entity=X)` without a key of its own, has the model's type in the 3.0 code, as
    in the search DTO of an `@expose` child, but for a bare `@search` over JPA (the entry below). Over JPA, Java and
    Kotlin, that is the type #507 and #510 already declare for such a field read as the search DTO's own
    (`search-dto-model-type.md`, `kotlin-search-dto-matches-java.md`): with `Agent: entity @dto @extend(Company)` and
    `bizInfo: BusinessInfo @Embedded @dtype(BusinessInfoDTO)` on `Company`, `AgentSrchDTO.bizInfo` is `BusinessInfo`
    before and after, and so is the `bizInfo` of a keyless
    `RpGiftPayment: entity @rollup(entity=RpPayment, type=GIFT) @dto`. Over MongoDB, Java and Kotlin, layered,
    hexagonal and DDD, `AgentSrchDTO.bizInfo` is now `BusinessInfo`, with its import, where it was `BusinessInfoDTO`
    (an inherited `status: CompanyStatus @dtype(String)` the same: `CompanyStatus`, where it was `String`); code that
    sets such a property with the DTO's type no longer compiles. A `@rollup` child has no parent over MongoDB and
    keeps the DTO's type. MyBatis has no such search DTO: it refuses an `@extend` of an entity that is not `@abstract`
    and a `@rollup`, and an `@abstract` parent's fields are not in the child's search DTO. The 2.x-compatible output
    declares the model's type for every field already (`v2-search-dto-model-type.md`).
  - `@search(words: ...)` on a search DTO written `dto @searchable(X)` searches `X`'s text fields. Before, each path was
    read against no entity and said (`VendorQuery.keyword @search(words: ...): vendorNm - the DTO names no entity, so
    the search does not look there`), and the build stopped (`VendorQuery.keyword @search(words:...) names no text
    field of the entity to search - name one, as @search(words:name, description)`). Now every output (2.x-compatible;
    3.0 Java and Kotlin over JPA, Java over MyBatis and MongoDB; the TypeScript client) is the one
    `@searchable(entity=Vendor)` gives: the 3.0 `toSpec` matches the words
    (`Words.match(r, q, c, keyword, "vendorNm", "region")`), and the 2.x-compatible run says it does not search by them.
  - A search through a relation to an encrypted field is refused there, as on a `@searchable(entity=X)` one (Java and
    Kotlin over JPA, Java over MyBatis): `phone: string @ref(customer.phone) @search(eq)` of
    `EnOrderFind: dto @searchable(EnOrder)` was generated without a word and now stops the build with
    `EnOrderFind.phone: the search through customer.phone reaches EnCustomer.phone, which is encrypted - a search
    through a relation compares the column, whose text differs each time, and finds nothing; search EnCustomer.phone
    by its own @search(eq), on its entity`; a words path through it (`@search(words: memo, customer.phone)`) the same,
    where the build stopped as for any words path above. So is a search of an encrypted field of `X` itself that its
    column cannot answer, with the messages `@searchable(entity=X)` gives: `phone: string @search(like)`
    (`@search(like) on phone, which is encrypted - an encrypted column is searched by equality only (@search(eq))`),
    or `@search(eq)` where `X` does not mark the field `@search(eq)`
    (`phone is encrypted and has no blind index to search by - mark it @search(eq) on the entity`; MyBatis says
    `phone is encrypted, and an encrypted column is searched by equality only, ...` for both). Where `X` marks it, the
    new `toSpec` compares its blind index (`c.equal(r.get("phoneBidx"), ...Bidx.of(phone))`).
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
  `dto @searchable(X)`: the files that differ are the ones listed above, the same on the current `main`. Also
  generated before and after: `Agent` and the two `@rollup` children above (Java and Kotlin, layered, hexagonal and
  DDD, over JPA, MyBatis and MongoDB, with an `@abstract` parent too; the 2.x-compatible output; the TypeScript
  client), `Agent` with the inherited `status`, and `@search(words: ...)`, `@ref` and the encrypted fields above on a
  `dto @searchable(X)`, against the same written `@searchable(entity=X)`: the search DTOs differ as said, and the
  messages are the ones quoted. The 2.x-compatible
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

### Bug Fixes (v3 search DTO over JPA - an inherited field searched by a bare `@search`, issue 483)

#### An inherited field searched by a bare `@search` is typed as one of the entity's own, and the JPA `toSpec` compiles
- Why: issue 483's rule (`SearchDtoBaseRules.inheritedKeepsTheModelType`) gives a field a child inherits the model's
  type in its search DTO, because `toSpec` reads a property it compares into a local of that type. A bare `@search` is
  not read so: `toSpec` hands it to `setSpec(sp, name, String)` (`MapperSpecRules`), which is why #507 and #514 leave
  such a field of the entity's own with a `String` `@dtype`. With `status: CompanyStatus @dtype(String) @search` on
  `Company`, the search DTO of `Supplier: entity @expose @extend(Company)` declared `CompanyStatus status`, and the
  mapper did not compile: `incompatible types: CompanyStatus cannot be converted to String` (Kotlin: `type mismatch:
  inferred type is CompanyStatus? but String? was expected`); `amount: long @dtype(String) @search` the same with
  `Long`. The search DTO of `Agent: entity @dto @extend(Company)`, which now has its entity's parent (above), would
  have failed the same way in a model that compiled before.
- After: over JPA, an inherited field searched by a bare `@search` is typed as one of the entity's own is
  (`searchedByTheModelType`, `readByToSpecAsTheModelType`): `status` and `amount` keep their `@dtype(String)` in the 3.0
  Java and Kotlin search DTOs (`private String status;`, `var status: String?`) - `SupplierSrchDTO` and
  `AgentSrchDTO`, layered, hexagonal and DDD - and `toSpec` compiles. The decision is #507's, shared with
  `readByToSpecAsTheModelType` (`handedToSetSpec`). Every other inherited property keeps the model's type: one `toSpec`
  compares (`kind: CompanyStatus @dtype(String)`, searched by equality, stays `CompanyStatus`), and an emptiness check,
  whose property is a `Boolean` either way. A plain property is never an inherited one: only a field a search DTO
  declares itself is. A `@dtype` of another base type that is not `String` follows `dtype-other-base-type.md` for an
  inherited field as for an own one: `code: string(10) @dtype(Integer) @search`, whose `@dtype` is not used, is
  `String code` in the parent's and the children's search DTOs, before and after.
- Not changed: MyBatis and MongoDB, which write no `toSpec`, keep the model's type there; the 2.x-compatible output;
  the TypeScript client.
- Checked: `SearchDtoTest.inheritedFieldWithADtoType_autoConditionKeepsTheDtoType` (Java and Kotlin; `kind` keeps the
  model's type; MyBatis and MongoDB keep it for `status`) and
  `MapperSpecTest.inheritedAutoCondition_searchDtoDeclaresWhatSetSpecTakes` (the model above, loaded through
  `SpecFactory`: `SupplierSrchDTO` and `AgentSrchDTO` declare `String status`, which their `toSpec` hands to `setSpec`,
  and `CompanyStatus kind`, which it reads) fail before the change
  (`private PartyStatus status;`, and `SupplierSrchDTO: ... private CompanyStatus status;`; with the loop reversed,
  `AgentSrchDTO: ...` the same). `SearchDtoTest.childsOwnFieldWithADtoType_mybatisKeepsTheDtoType` (a field the child
  declares itself keeps its `@dtype` over MyBatis) passes before and after. Generated on `main` and after this change,
  and compiled (javac 17; kotlinc 1.9.24 with the allopen and JPA plugins, as `elasticore-template-kt` applies them):
  the 3.0 layered Java and Kotlin code over JPA of `Company`, `Supplier` and `Agent` has 1 error on `main`
  (`toSpec(SupplierSrchDTO)`), and none now, with `amount` too; `Company` and `Agent` alone compile on both, and had 1
  error with the parent above before this change. Under hexagonal and DDD the `setSpec` errors are gone the same way;
  what is left is there on `main` too (an `@extend` child's `creation()`, in Kotlin also `settleOnLoad` and
  `settleOnPersist`, hides its parent's). The 2.x-compatible output, the TypeScript client and MongoDB of these
  models, and every model generated for the entry above, are the same before and after this change.
  `elcoreRulesCheck -Pstrict` and `elcoreTreeCheck` report what they did.
- Files: `SearchDtoBaseRules.java` (`inheritedKeepsTheModelType`, `handedToSetSpec`), `SearchDtoTest`,
  `MapperSpecTest`, `child-dto-inherited-dtype.md`.
