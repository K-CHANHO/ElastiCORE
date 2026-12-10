### Bug Fixes (2.x-compatible output - what 2.x writes, issue 475)

#### An exposed `@extend` child of an entity with a key gets its repository and is served by the key it inherits
- Why: `Supplier: entity @expose @extend(Company)`, where `Company` has the key `companyId`, has no key of its own.
  2.x finds the inherited one (`Entity.getPkField`): it writes `SupplierRepository` and a controller whose by-id
  endpoints take `companyId`. The 2.x-compatible output looked at the entity's own fields only: it wrote no
  `SupplierRepository`, while the repository helper injected one, and its controller mapped `@GetMapping("")` to
  `findById()` and called `findById()` and `deleteById()` without an argument, which the service (the same in both
  outputs) does not have. It did not compile.
- After: `EntitySpec.pkFieldsOrInherited()` is the entity's own key fields or, without any, the ones it inherits.
  The 2.x-compatible run writes a repository for every entity it finds a key for this way, as 2.x does;
  `ControllerBaseRules` (`pkPathInfo`, `pkParamInfo`, `pkFieldInfo`) and `RepositoryBaseRules` (the repository's
  identity) read the key through it, and the repository helper, which already found the inherited key, uses it in
  place of its own lookup. The 2.x-compatible `SupplierRepository`, `SupplierController`, `SupplierCoreService`
  and `CrmRepositoryHelper` are the 2.x generator's, and the issue's model compiles.
- Not changed: the 3.0 code still writes no repository, service or controller for such a child (serving it by the
  inherited key is a change of its own). Its runs decide by the entity's own key, as before, and reach the two rules
  only for an entity with one, for which the lookup returns that key.
- Checked: `ControllerVariableTest.extendChild_isAddressedByTheKeyItInherits`,
  `RepositoryHelperTest.anExtendChildsRepository_isIdentifiedByTheKeyItInherits` (`Rule 'repo-vars' failed: null`
  before) and `InheritedKeyTest.theCompatibleOutputWritesWhat2xWrites` (the four files against the 2.x generator's;
  no `SupplierRepository.java` before) fail before the change.
  `RepositoryHelperTest.anExtendChildThatInheritsAKey_isInjectedInThe2xCompatibleHelperOnly` and
  `InheritedKeyTest.the30CodeStillWritesNothingForIt` pass before and after. The template's `@extend` parents have
  no key, so `elcoreRulesCheck -Pstrict` and `elcoreTreeCheck` report what they did.
- Files: `EntitySpec.java`, `ControllerBaseRules.java`, `RepositoryBaseRules.java`, `RepositoryHelperBaseRules.java`,
  `RulesGenRunner.java` (`generateEntityArtifacts`), `ControllerVariableTest`, `RepositoryHelperTest`,
  `InheritedKeyTest` (new).
