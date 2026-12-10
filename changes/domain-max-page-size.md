### New Features (v3 search - page size)

#### A domain sets the largest page of its searches: `config: maxPageSize` in env.yml
- Why (issue 469): the maximum was set per entity (`@expose(maxPageSize=N)`). A project that wanted one bound for every
  search wrote it on every entity, and had to remember it on each new one.
- After: `config: maxPageSize: 200` is the maximum of every search of the domain whose entity has no
  `@expose(maxPageSize=N)`. It is written in the domain's `env.yml`, or in `blueprint/env.yml` for every domain of the
  folder: the loader merges that file under each domain's settings, and a domain's own value wins.
  - The search DTO overrides `maxPageSize()` with it, and the entity's `POST /export` reads pages no larger
    (`Math.min(size, 200)`). A search DTO that names no entity (`@searchable(pageSize=30)`, no `entity=`) takes it
    too, never below its own page size.
  - An entity's own `@expose(maxPageSize=N)` wins, smaller or larger. A search's default page size above it is the
    search's maximum, as under `@expose`.
  - A value that is not a whole number 1 or more is a DSL warning, said once for the domain - a domain of no entity
    too, as its search DTOs read the setting - and the searches keep 1000: `[<domain>] env.yml
    config.maxPageSize=lots: maxPageSize is a whole number 1 or more; the searches answer pages of up to 1000.`
  - An `@expose(maxPageSize=...)` that is not a whole number 1 or more says none, so the domain's maximum applies; its
    warning names that number instead of 1000.
- Not changed: a domain without the setting generates what it did. The 2.x-compatible output (`output = 'v2'`) has
  no bound, and a project that names its own `interface.pageable` bounds its pages there.
- Checked: `PageSizeBoundTest`, four tests that fail before the change (`expected: <80> but was: <null>`, and no
  warning): 80 in Java and Kotlin (layered, JPA) beside entities of 50 and 100, a default page of 2000, an
  `@expose(maxPageSize=lots)` and a search DTO of no entity, with the export's page; 10, below the default page sizes
  of 20 and 30; `lots`, the warning once and 1000 kept; 300 in `blueprint/env.yml`, then 60 in the domain's `env.yml`,
  which wins. `theTwoXOutputHasNoDomainDefault`: in the 2.x-compatible output 80 writes no `maxPageSize()`, and `lots`
  is not said. Without the maximum on the entity's spec the export still asked for `setPageSize(size)`; with the old
  `entity != null` guard the search DTO of no entity kept no maximum. Each of the 18 outputs the test generates (Java
  and Kotlin; JPA, MyBatis and MongoDB, each in layered, ddd and hexagonal) also runs with 80: the search DTO of an
  entity and the one of no entity say 80, the entity's own 50 stays. `aDomainOfNoEntityIsWarnedToo`: `lots` in a
  domain whose only model is a search DTO is said once, in Java and Kotlin. Tests: elasticore-base, -springboot3 and
  -springboot4 (3307 passed, the guide tests among them), template-ddd (356), the pet store (206), template-kt (249).
  `elcoreRulesCheck -Pstrict` 158 MATCH / 0 DIFF / 2 ACCEPTED, `elcoreTreeCheck` 0 differ / 0 missing / 0 extra.
- Files: `SpecFactory`, `RulesGenRunner` (the domain's run, after its DTOs), `ControllerBaseRules`
  (`exposeProblems`), `EntitySpec`, `SearchDtoFileRules`, `v3/java_PageableObject.tmpl`, `kt/java_PageableObject.tmpl`
  and `elasticore-springboot3` `PageableObject` (comments), `elasticore-env-guide.md` (6-7),
  `elasticore-annotation-guide.md` (en, ko), `PageSizeBoundTest`.
