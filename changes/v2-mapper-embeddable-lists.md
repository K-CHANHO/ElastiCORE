### Bug Fixes (2.x-compatible output - what 2.x writes, issue 475)

#### The 2.x-compatible mapper writes no list methods for an `@embeddable`
- Why: `MapperAssembleRules` wrote `to<X>DTOList` (three overloads) and `to<X>List` (five) for every DTO and entity
  pair. 2.x leaves them out when the entity is an `@embeddable` (`MapperSrcPublisher`), so for an
  `entity @embeddable @dto` the 2.x-compatible mapper had eight methods 2.x does not write.
- After: in the 2.x-compatible output an `@embeddable`'s section ends with `toDTO` and `toEntity`, and the next
  section follows after the two separator lines 2.x writes. The mapper is the one 2.x writes.
- Who sees it: a project on `output = 'v2'` whose own code calls an `@embeddable`'s `to<X>DTOList` or `to<X>List`,
  or that has a field `List<X> @dtype(List<XDTO>)` of one, no longer compiles. A project coming from 2.x is not
  affected: 2.x never wrote these methods, and such a field never compiled under 2.x.
- Not changed: the 3.0 Java and Kotlin mappers keep the list methods of an `@embeddable`. Their field mapping calls
  one: a field `infos: List<BusinessInfo> @ElementCollection @dtype(List<BusinessInfoDTO>)` maps through
  `toBusinessInfoDTOList(e,c)` in layered, hexagonal, DDD and Kotlin alike, and the v3 layered output of such a
  model compiles. 2.x calls it too without writing it, so its mapper does not compile for such a field, and the
  2.x-compatible one now writes exactly that as well. `KotlinMapperAssembleRules` is not changed: Kotlin has no
  2.x-compatible output.
- Checked: `MapperFileTest.anEmbeddableHasNoListMethodsInThe2xCompatibleMapper` fails before the change: the
  sections of an `@embeddable` and an entity, joined as the runner joins them, have no list methods of the
  embeddable, the separator lines 2.x writes, and the entity's list methods; the 3.0 sections still have the
  embeddable's. So does `InheritedKeyTest.theIssuesModelWritesWhat2xWrites`: the 2.x-compatible `CrmMapper` of the
  issue's model is the 2.x generator's file, stamp aside. The template has no `@embeddable @dto`, so
  `elcoreRulesCheck -Pstrict` and `elcoreTreeCheck` report what they did.
- Files: `MapperAssembleRules.java`, `MapperFileTest`, `InheritedKeyTest`.
