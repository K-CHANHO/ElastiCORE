### Changes (v3 search - page size)

#### The three page refusals of `PageableObject.getPageable()` have message codes, so a translation says them
- Why (issue 469): a search's page refusals had no code. They answered `code: "bad-request"` with the English
  sentence in every language: a `_ko` bundle had nothing to translate, and a client could not tell them from another
  400.
- After: each refusal has a code, and its default sentence is in the domain's `<domain>-messages.properties` with the
  codes every domain shares (`ErrorCatalog.shared()`), so a translation beside it says it:
  ```properties
  page.number-min=pageNumber must be 0 or more, not {0}
  page.size-min=pageSize must be 1 or more, not {0}
  page.size-max=pageSize must be at most {0}, not {1}
  ```
  The answer's `code` is `page.number-min`, `page.size-min` or `page.size-max` instead of `bad-request`: the
  generated handler passes a refusal's code on since 3.0.261022-rc1 (a handler edited by hand before that keeps
  `bad-request`), and a GraphQL error carries it in its extensions, where it had no code. The status (400), the title
  (`error.bad-request.title`, "Invalid request") and the English detail stay word for word what they were:
  `pageSize must be at most 1000, not 100000000`. The numbers are passed as text, so `{0}` and `{1}` say them as
  written in every language - `1000`, never `1,000`; a translation writes `{0}`, as a `{0,number}` cannot format them
  and the English sentence is said instead.
  - The generated `PageableObject` (Java and Kotlin) and the runtime library's
    `io.elasticore.springboot3.dto.PageableObject` throw `BadRequestException(code, sentence, values...)`.
  - A client that branched on `code: "bad-request"` for these three answers now reads the `page.*` codes: the migration
    guide says so ("3.0 → 3.1", "Smaller changes").
- Not changed: the 2.x-compatible output (`output = 'v2'`), whose `PageableObject` has no bounds. The domain default
  `maxPageSize` (the issue's second part) is a change of its own, `domain-max-page-size.md`.
- Checked: `PageSizeBoundTest` (fails before the change: the generated `PageableObject` threw the sentence without a
  code) - in the 18 combinations the test generates (Java and Kotlin; JPA, MyBatis and MongoDB, each in layered, ddd
  and hexagonal), each refusal is thrown by its code with the values as text, and the domain's bundle has the three
  sentences; `PageableObjectTest` (runtime: each code, its values `"1000"`,
  `"100000000"`, `"-1000"` as text, the message as before); template-ddd `EnglishRefusalAsBeforeTest` (the bundle's
  sentence with the refusal's values is the English answer as before, for 100000000 and -1000); the pet store's
  `ShopFlowTest.aBadSearchIsABadRequest` (the body's `code` for each of the three; the title and detail of
  `page.size-max`). Tests: elasticore-base, -springboot3 and -springboot4 (3307 passed, the guide tests among them),
  template-ddd (356), the pet store (206), template-kt (249). `elcoreRulesCheck -Pstrict` 158 MATCH / 0 DIFF /
  2 ACCEPTED, `elcoreTreeCheck` 0 differ / 0 missing / 0 extra.
- Files: `v3/java_PageableObject.tmpl`, `kt/java_PageableObject.tmpl`, `ErrorCatalog`, `elasticore-springboot3`
  `PageableObject`, `elasticore-annotation-guide.md`, `elasticore-rule-guide.md`, `elasticore-migration-guide.md`
  (en, ko), `PageSizeBoundTest`, `PageableObjectTest`, `EnglishRefusalAsBeforeTest`, `ShopFlowTest`.
