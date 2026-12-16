### New Features (runtime - `JoinSpec`)

#### `JoinSpec` groups rows: `groupBy`, a count, sum, average, minimum or maximum with a condition of its own, `having`, an order by alias, and the rows filled into a DTO by alias
- Why (issue 529): a summary screen shows one line per group, each column an aggregate over the group's rows with its
  own condition - per customer, the orders placed, those not shipped yet, the revenue of the shipped ones. `JoinSpec`
  had `select`, `selectSubquery` and `count(em)`, and no `groupBy` or `having`: a `SubQuery` aggregate is a correlated
  subquery per row, so a DBMS port with native SQL was the way, its column names and stored enum codes (`'SHP'`) plain
  text that only a run against the database checks.
- After: one query, built from the Q class.
  - `groupBy(field, alias)` groups by the field and selects it under the alias.
  - `count(alias)`, `sum(field, alias)`, `avg(field, alias)`, `min(field, alias)` and `max(field, alias)` select an
    aggregate under its alias; without `groupBy`, one row over every row the `where` keeps. Each takes a condition as
    its last argument, the `Specification` that `where` takes, written as `CASE WHEN condition THEN field END`
    (`THEN 1` for a count) with no `ELSE`: a count counts only the rows the condition holds for, and a `SUM`, `AVG`,
    `MIN` or `MAX` of no such row is `null`, not 0. An enum value in the condition is bound as the code the column
    stores, as in a `where`.
  - A condition through an association (`customer().grade(Op.EQ, "VIP")`) joins it for the whole query, as a `where`
    does: Hibernate resolves the path with an inner join, so a row without it - an order with no customer - leaves
    every column, not only that one; a `leftJoin(customer)` on the spec does not change that. A `Specification` that
    joins it left keeps such rows: `(root, query, cb) -> cb.equal(root.join("customer", JoinType.LEFT).get("grade"),
    "VIP")`. The guide and the Javadoc say so.
  - `having(alias, op, value)` keeps the groups whose aggregate or `groupBy` column compares with the value: `EQ`,
    `NEQ`, `GT`, `GTE`, `LT` or `LTE` (another `Op` is refused with `IllegalArgumentException`). Several hold together.
  - `orderBy(alias, ascending)`, `orderByAsc(alias)` and `orderByDesc(alias)` order by a selected column named by its
    alias. An alias that names no column is refused with `IllegalArgumentException`.
  - `list(em, type)` fills each row by alias as a DBMS port fills its result - `PortRows.list`, the same name matching
    and conversion (a `COUNT`'s `Long` into an `Integer` field, a `SUM`'s `BigDecimal` into a `Double` one). It reads
    any spec with a projection, grouped or not. `list(em, Map.class)` answers the rows of `findAllAsMap(em)`, the
    aliases as given (the port's map is camel-cased from column labels: `allOrders` would be `allorders`).
  - `findAllAsMap(em)` (and so `findAll(em, type)`) reads a grouped spec too.
  - Result types, from Hibernate 6.6 and 7.2 alike: a `COUNT` is a `Long`, an `AVG` a `Double` that keeps its
    fraction - on SQL Server Hibernate casts an integer column to `float` first (`avg(cast(quantity as float(53)))`).
    A `SUM` of an `Integer`, `Short` or `Byte` field is a `Long`, as JPQL's `SUM`: the argument is cast first
    (`sum(cast(birth_year as bigint))`, `number(19,0)` on Oracle). Left as it is, Hibernate answers that `SUM` as an
    `Integer` and fails past `Integer.MAX_VALUE` (`Numeric value out of range: "8000000000"`), and SQL Server's own
    `SUM` of an `INT` overflows. `MIN` and `MAX` are of the field's type, and a field with a converter keeps its type
    in `SUM`, `MIN` and `MAX`: a `money` field's sum is a `Money`, so its DTO field is a `Money` too (the port
    conversion has no `Money` to `BigDecimal` step), and a `quantity` field's sum is a `Quantity`, an `int` that is not
    widened: past `Integer.MAX_VALUE` it fails (`Numeric value out of range`).
  - A grouped spec's rows are its groups. `count(em)` and `findAll(em, type, pageable)` count the rows before grouping,
    so on a spec with `groupBy` or an aggregate they throw `IllegalStateException`; so does `toPredicate`, which a
    repository calls, on a spec with `groupBy`, an aggregate or an order by alias. A spec without them counts, pages
    and serves a repository as before.
- Not changed: every existing method of a spec without the new calls. Generated code is the same.
- Not now (as decided on the issue): an average of the days between two dates, which the Criteria API cannot write
  portably. JPA only, as `JoinSpec` is.
- Checked:
  - `JoinSpecGroupByTest` (springboot3 on Hibernate 6.6, springboot4 on Hibernate 7.2, H2), 17 tests: the summary of
    the issue with a `having` and an order by alias into a DTO; one statement with `GROUP BY`, `CASE WHEN` and
    `HAVING` and no subquery; an enum condition against the stored code read back by SQL (`'S'` for `SHIPPED`); every
    aggregate with and without a condition and the type it answers (`null` for a sum of no row, 1.5 for the average
    of 1 and 2, a `Long` for the sum of an `Integer` field, 8000000000 for four rows of 2000000000 with and without a
    condition); the DTO conversions and `list(em, Map.class)`'s aliases; each `having` operator, several together, and
    the refusals; an order by a scalar subquery's alias, then by a field; a condition through an optional association,
    which drops the orders without one from every column, and the same condition joined left, which keeps them;
    `count(em)`, paging and `toPredicate` refused on a grouped spec and unchanged on one without grouping, its page in
    the order by alias. They do not compile before the change (`cannot find symbol: method
    groupBy(FieldInfo<GbOrder>,String)`).
  - The pet store, through its generated Q class: `GroupBySummaryCheck` runs the summary (with `Money` revenue), an
    average of whole numbers with and without a condition, and the sum of an `INT` column past `Integer.MAX_VALUE`
    (`Person.birthYear`, 4000000000), in `SchemaValidateTest` on H2 and in
    `SchemaValidateOnDatabase` on PostgreSQL 16, Oracle Free 23 and SQL Server 2022 (the CI's "Oracle, PostgreSQL and
    SQL Server" job). The orders are written by SQL with the codes `PLC`, `SHP` and `CAN`.
- Files: `JoinSpec.java`, `JoinSpecGroupByTest.java` and its entities (`entity/grouped`), `GroupBySummaryCheck.java`,
  `SchemaValidateTest.java`, `SchemaValidateOnDatabase.java`, `elasticore-dev-guide.md` (7, en and ko).
