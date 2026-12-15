package io.elasticore.springboot3.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.elasticore.springboot3.entity.grouped.GbCustomer;
import io.elasticore.springboot3.entity.grouped.GbOrder;
import io.elasticore.springboot3.entity.grouped.GbStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Root;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.hibernate.jpa.HibernatePersistenceProvider;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;

/**
 * JoinSpec's group by (issue 529): one row per group, each column an aggregate over the group's rows with a
 * condition of its own - the condition a where takes, written as CASE WHEN - and the rows filled into a DTO by
 * alias, as a DBMS port's are. On H2 here; the pet store runs the summary on Oracle, PostgreSQL and SQL Server.
 */
@DisplayName("JoinSpec: group by with (conditional) aggregates")
class JoinSpecGroupByTest {

    // What the generated Q class gives for GbOrder's fields.
    private static final FieldInfo<GbOrder> ID = field("id", Long.class);
    private static final FieldInfo<GbOrder> CUSTOMER_ID = field("customerId", Long.class);
    private static final FieldInfo<GbOrder> STATUS = field("status", GbStatus.class);
    private static final FieldInfo<GbOrder> TOTAL = field("total", BigDecimal.class);
    private static final FieldInfo<GbOrder> QUANTITY = field("quantity", Integer.class);
    private static final FieldInfo<GbOrder> PLACED_ON = field("placedOn", LocalDate.class);
    private static final FieldInfo<GbOrder> BUYER = field("buyer", GbCustomer.class);

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static final FieldInfo<GbOrder> BUYER_GRADE =
            new FieldInfo(GbCustomer.class, "grade", String.class, null, BUYER);

    private static final List<String> statements = Collections.synchronizedList(new ArrayList<>());

    private static SingleConnectionDataSource dataSource;
    private static LocalContainerEntityManagerFactoryBean factory;
    private static EntityManagerFactory emf;

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static FieldInfo<GbOrder> field(String name, Class<?> type) {
        return new FieldInfo(GbOrder.class, name, type, null, null);
    }

    private static Specification<GbOrder> status(Op op, GbStatus value) {
        return STATUS.where(op, value);
    }

    @BeforeAll
    static void startDatabase() {
        // One connection, kept open: H2 2.4 refuses inserts into a table with a CHECK - Hibernate 7 writes one for the
        // enum column - once the connection that made the table is closed ("The database has been closed").
        dataSource = new SingleConnectionDataSource("jdbc:h2:mem:joinspec-group-by;DB_CLOSE_DELAY=-1", "sa", "", true);
        factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(dataSource);
        factory.setPersistenceProvider(new HibernatePersistenceProvider());
        factory.setPackagesToScan("io.elasticore.springboot3.entity.grouped");
        StatementInspector inspector = sql -> {
            statements.add(sql);
            return sql;
        };
        factory.setJpaPropertyMap(Map.of(
                "hibernate.hbm2ddl.auto", "create-drop", "hibernate.session_factory.statement_inspector", inspector));
        factory.afterPropertiesSet();
        emf = factory.getObject();

        EntityManager em = emf.createEntityManager();
        em.getTransaction().begin();
        GbCustomer vip = customer(em, 1L, "VIP");
        GbCustomer standard = customer(em, 2L, "STD");
        order(em, 1L, 1L, GbStatus.PLACED, "10.00", 1, "2026-01-01").buyer = vip;
        order(em, 2L, 1L, GbStatus.SHIPPED, "20.00", 2, "2026-01-05").buyer = standard;
        order(em, 3L, 1L, GbStatus.SHIPPED, "30.00", 2, "2026-01-09");
        order(em, 4L, 1L, GbStatus.CANCELLED, "99.00", 9, "2026-01-10");
        order(em, 5L, 2L, GbStatus.SHIPPED, "100.00", 1, "2026-02-01");
        order(em, 6L, 2L, GbStatus.PLACED, "5.00", 2, "2026-02-03");
        order(em, 7L, 3L, GbStatus.PLACED, "7.00", 3, "2026-03-01");
        order(em, 8L, 4L, GbStatus.CANCELLED, "50.00", 1, "2026-04-01");
        em.getTransaction().commit();
        em.close();
    }

    @AfterAll
    static void stopDatabase() {
        factory.destroy();
        dataSource.destroy();
    }

    private static GbCustomer customer(EntityManager em, Long id, String grade) {
        GbCustomer c = new GbCustomer();
        c.id = id;
        c.grade = grade;
        em.persist(c);
        return c;
    }

    private static GbOrder order(
            EntityManager em, Long id, Long customerId, GbStatus status, String total, int quantity, String placedOn) {
        GbOrder o = new GbOrder();
        o.id = id;
        o.customerId = customerId;
        o.status = status;
        o.total = new BigDecimal(total);
        o.quantity = quantity;
        o.placedOn = LocalDate.parse(placedOn);
        em.persist(o);
        return o;
    }

    private static <R> R read(Function<EntityManager, R> work) {
        EntityManager em = emf.createEntityManager();
        try {
            return work.apply(em);
        } finally {
            em.close();
        }
    }

    /** The orders that are not cancelled, one group per customer. */
    private static JoinSpec<GbOrder> perCustomer() {
        return new JoinSpec<>(GbOrder.class)
                .where(status(Op.NEQ, GbStatus.CANCELLED))
                .groupBy(CUSTOMER_ID, "customerId")
                .count("placed");
    }

    /** The issue's summary line. A COUNT is a Long; the DTO takes it as an Integer, as a port's DTO does. */
    public static class CustomerOrderSummary {
        public Long customerId;
        public Integer placed;
        public Long notShipped;
        public BigDecimal revenue;
    }

    @Test
    @DisplayName("the per-customer summary: placed, not shipped and revenue, with a having and an order by alias")
    void thePerCustomerSummary() {
        List<CustomerOrderSummary> rows = read(em -> new JoinSpec<>(GbOrder.class)
                .where(status(Op.NEQ, GbStatus.CANCELLED))
                .groupBy(CUSTOMER_ID, "customerId")
                .count("placed")
                .count("notShipped", status(Op.NEQ, GbStatus.SHIPPED))
                .sum(TOTAL, "revenue", status(Op.EQ, GbStatus.SHIPPED))
                .having("placed", Op.GTE, 2)
                .orderByDesc("revenue")
                .list(em, CustomerOrderSummary.class));

        assertThat(rows).extracting(r -> r.customerId).containsExactly(2L, 1L);
        assertThat(rows).extracting(r -> r.placed).containsExactly(2, 3);
        assertThat(rows).extracting(r -> r.notShipped).containsExactly(1L, 1L);
        assertThat(rows.get(0).revenue).isEqualByComparingTo("100.00");
        assertThat(rows.get(1).revenue).isEqualByComparingTo("50.00");
    }

    @Test
    @DisplayName("the summary is one statement: GROUP BY, CASE WHEN and HAVING, no subquery per column")
    void theSummaryIsOneStatement() {
        statements.clear();
        read(em -> perCustomer()
                .count("notShipped", status(Op.NEQ, GbStatus.SHIPPED))
                .sum(TOTAL, "revenue", status(Op.EQ, GbStatus.SHIPPED))
                .having("placed", Op.GTE, 2)
                .findAllAsMap(em));

        assertThat(statements).hasSize(1);
        String sql = statements.get(0).toLowerCase();
        assertThat(sql).contains("group by", "having", "case when");
        assertThat(sql.split("select", -1)).hasSize(2);
    }

    @Test
    @DisplayName("an enum condition compares the stored code, as a where does")
    void anEnumConditionComparesTheStoredCode() {
        Object stored = read(em ->
                em.createNativeQuery("select status from GbOrder where id = 2").getSingleResult());
        assertThat(String.valueOf(stored)).isEqualTo("S");

        Number byCode = read(em -> (Number) em.createNativeQuery("select count(*) from GbOrder where status = 'S'")
                .getSingleResult());
        List<Map<String, Object>> rows = read(em -> new JoinSpec<>(GbOrder.class)
                .count("shipped", status(Op.EQ, GbStatus.SHIPPED))
                .count("notShipped", status(Op.NEQ, GbStatus.SHIPPED))
                .findAllAsMap(em));

        assertThat(rows).hasSize(1);
        assertThat(rows.get(0)).containsEntry("shipped", 3L).containsEntry("notShipped", 5L);
        assertThat(byCode.longValue()).isEqualTo(3L);
    }

    @Test
    @DisplayName("sum, avg, min and max, with and without a condition, as the types the database answers")
    void eachAggregateWithAndWithoutACondition() {
        List<Map<String, Object>> rows = read(em -> perCustomer()
                .sum(TOTAL, "ordered")
                .sum(TOTAL, "revenue", status(Op.EQ, GbStatus.SHIPPED))
                .avg(QUANTITY, "averageQuantity")
                .avg(TOTAL, "averageShipped", status(Op.EQ, GbStatus.SHIPPED))
                .min(PLACED_ON, "firstShipped", status(Op.EQ, GbStatus.SHIPPED))
                .max(PLACED_ON, "lastOrdered")
                .max(QUANTITY, "mostShipped", status(Op.EQ, GbStatus.SHIPPED))
                .min(TOTAL, "smallest")
                .sum(QUANTITY, "pieces")
                .orderByAsc("customerId")
                .findAllAsMap(em));

        assertThat(rows).extracting(r -> r.get("customerId")).containsExactly(1L, 2L, 3L);
        Map<String, Object> first = rows.get(0);
        Map<String, Object> second = rows.get(1);
        Map<String, Object> third = rows.get(2);

        assertThat((BigDecimal) first.get("ordered")).isEqualByComparingTo("60.00");
        assertThat((BigDecimal) first.get("revenue")).isEqualByComparingTo("50.00");
        assertThat((BigDecimal) first.get("smallest")).isEqualByComparingTo("10.00");
        assertThat(first.get("firstShipped")).isEqualTo(LocalDate.parse("2026-01-05"));
        assertThat(first.get("lastOrdered")).isEqualTo(LocalDate.parse("2026-01-09"));
        assertThat(first.get("mostShipped")).isEqualTo(2);
        // An Integer field's SUM is a Long, as JPQL's; MIN and MAX keep the field's type.
        assertThat(first.get("pieces")).isEqualTo(5L);
        assertThat(((Number) first.get("averageShipped")).doubleValue()).isEqualTo(25.0);

        // An average of whole numbers keeps its fraction: 3 / 2, not 1.
        assertThat(second.get("averageQuantity")).isInstanceOf(Double.class).isEqualTo(1.5);
        assertThat((BigDecimal) second.get("ordered")).isEqualByComparingTo("105.00");

        // No shipped order: a SUM, AVG or MIN of no row is null, not 0.
        assertThat(third.get("revenue")).isNull();
        assertThat(third.get("averageShipped")).isNull();
        assertThat(third.get("firstShipped")).isNull();
        assertThat(third.get("mostShipped")).isNull();
        assertThat(third.get("averageQuantity")).isEqualTo(3.0);
    }

    /** The same columns into fields of other types, converted as a port's result is. */
    public static class Converted {
        public String customerId;
        public long placed;
        public Double revenue;
        public BigDecimal averageQuantity;
    }

    @Test
    @DisplayName("list(em, type) fills each field of the alias's name and converts the value to its type")
    void listFillsTheDtoByAliasAsAPortDoes() {
        List<Converted> rows = read(em -> perCustomer()
                .sum(TOTAL, "revenue", status(Op.EQ, GbStatus.SHIPPED))
                .avg(QUANTITY, "averageQuantity")
                .orderByAsc("customerId")
                .list(em, Converted.class));

        assertThat(rows).extracting(r -> r.customerId).containsExactly("1", "2", "3");
        assertThat(rows).extracting(r -> r.placed).containsExactly(3L, 2L, 1L);
        assertThat(rows).extracting(r -> r.revenue).containsExactly(50.0, 100.0, null);
        assertThat(rows.get(1).averageQuantity).isEqualByComparingTo("1.5");
    }

    private static List<Object> customersHaving(Op op, Object value) {
        return read(em -> perCustomer()
                        .having("placed", op, value)
                        .orderByAsc("customerId")
                        .findAllAsMap(em))
                .stream()
                .map(r -> r.get("customerId"))
                .collect(Collectors.toList());
    }

    @Test
    @DisplayName("having compares an aggregate's alias with EQ, NEQ, GT, GTE, LT or LTE")
    void havingComparesAnAlias() {
        // placed: customer 1 has 3, customer 2 has 2, customer 3 has 1
        assertThat(customersHaving(Op.EQ, 2)).containsExactly(2L);
        assertThat(customersHaving(Op.NEQ, 2)).containsExactly(1L, 3L);
        assertThat(customersHaving(Op.GT, 2)).containsExactly(1L);
        assertThat(customersHaving(Op.GTE, 2)).containsExactly(1L, 2L);
        assertThat(customersHaving(Op.LT, 2)).containsExactly(3L);
        assertThat(customersHaving(Op.LTE, 2)).containsExactly(2L, 3L);
    }

    @Test
    @DisplayName("several havings all hold; a grouped column is named by its alias too")
    void severalHavingsAllHold() {
        List<Map<String, Object>> rows = read(em -> perCustomer()
                .sum(TOTAL, "revenue", status(Op.EQ, GbStatus.SHIPPED))
                .having("placed", Op.GTE, 2)
                .having("revenue", Op.LT, new BigDecimal("80"))
                .having("customerId", Op.NEQ, 9L)
                .findAllAsMap(em));

        assertThat(rows).extracting(r -> r.get("customerId")).containsExactly(1L);
    }

    @Test
    @DisplayName("having takes a comparison only, and an alias the spec names")
    void havingRefusesWhatItCannotCompare() {
        assertThatThrownBy(() -> customersHaving(Op.LIKE, "2"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("LIKE")
                .hasMessageContaining("EQ, NEQ, GT, GTE, LT or LTE");
        assertThatThrownBy(() ->
                        read(em -> perCustomer().having("revenue", Op.GT, 1).findAllAsMap(em)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("revenue");
    }

    @Test
    @DisplayName("an order by alias, ascending and descending")
    void orderByAnAlias() {
        assertThat(placedOrder(perCustomer().orderBy("placed", true))).containsExactly(3L, 2L, 1L);
        assertThat(placedOrder(perCustomer().orderBy("placed", false))).containsExactly(1L, 2L, 3L);
        assertThat(placedOrder(perCustomer().orderByDesc("placed"))).containsExactly(1L, 2L, 3L);
        assertThatThrownBy(() -> placedOrder(perCustomer().orderByAsc("nothing")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("nothing");
    }

    private static List<Object> placedOrder(JoinSpec<GbOrder> spec) {
        return read(em -> spec.findAllAsMap(em)).stream()
                .map(r -> r.get("customerId"))
                .collect(Collectors.toList());
    }

    @Test
    @DisplayName("an aggregate with no group by is one row over every row the where keeps")
    void anAggregateWithoutGroupByIsOneRow() {
        List<Map<String, Object>> rows = read(em -> new JoinSpec<>(GbOrder.class)
                .where(status(Op.NEQ, GbStatus.CANCELLED))
                .count("orders")
                .count("all", null)
                .count("always", (root, query, cb) -> null)
                .sum(TOTAL, "ordered")
                .findAllAsMap(em));

        assertThat(rows).hasSize(1);
        assertThat(rows.get(0))
                .containsEntry("orders", 6L)
                .containsEntry("all", 6L)
                .containsEntry("always", 6L);
        assertThat((BigDecimal) rows.get(0).get("ordered")).isEqualByComparingTo("172.00");
    }

    @Test
    @DisplayName("count(em), paging and a repository read rows before grouping, so a grouped spec refuses them")
    void aGroupedSpecRefusesWhatCountsRows() {
        assertThatThrownBy(() -> read(em -> perCustomer().count(em)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("count(em)")
                .hasMessageContaining("list(em, type)");
        assertThatThrownBy(() ->
                        read(em -> new JoinSpec<>(GbOrder.class).count("orders").count(em)))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> read(em -> perCustomer().findAll(em, IdOnly.class, PageRequest.of(0, 10))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("pageable");
        assertThatThrownBy(() -> read(em -> {
                    CriteriaBuilder cb = em.getCriteriaBuilder();
                    CriteriaQuery<GbOrder> query = cb.createQuery(GbOrder.class);
                    Root<GbOrder> root = query.from(GbOrder.class);
                    return perCustomer().toPredicate(root, query, cb);
                }))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("repository");
        assertThatThrownBy(() -> read(em -> {
                    CriteriaBuilder cb = em.getCriteriaBuilder();
                    CriteriaQuery<GbOrder> query = cb.createQuery(GbOrder.class);
                    Root<GbOrder> root = query.from(GbOrder.class);
                    return new JoinSpec<>(GbOrder.class).orderByAsc("total").toPredicate(root, query, cb);
                }))
                .isInstanceOf(IllegalStateException.class);
    }

    /** A row of the ungrouped spec, as findAll's Mapper fills it. */
    public static class IdOnly {
        public Long id;
    }

    @Test
    @DisplayName("a spec without group by still counts and pages its rows")
    void anUngroupedSpecStillCountsItsRows() {
        JoinSpec<GbOrder> shipped = new JoinSpec<>(GbOrder.class)
                .where(status(Op.EQ, GbStatus.SHIPPED))
                .select(ID, "id")
                .orderByDesc("id");

        long counted = read(em -> shipped.count(em));
        List<Long> firstPage = read(em -> shipped.findAll(em, IdOnly.class, PageRequest.of(0, 2)).stream()
                .map(r -> r.id)
                .collect(Collectors.toList()));
        long paged = read(
                em -> shipped.findAll(em, IdOnly.class, PageRequest.of(0, 2)).getTotalElements());
        List<Long> ids = read(em -> shipped.list(em, Long.class));
        assertThat(counted).isEqualTo(3L);
        assertThat(firstPage).containsExactly(5L, 3L);
        assertThat(paged).isEqualTo(3L);
        assertThat(ids).containsExactly(5L, 3L, 2L);
        List<Long> entities = read(em -> {
            CriteriaBuilder cb = em.getCriteriaBuilder();
            CriteriaQuery<GbOrder> query = cb.createQuery(GbOrder.class);
            Root<GbOrder> root = query.from(GbOrder.class);
            query.where(new JoinSpec<>(GbOrder.class)
                    .where(status(Op.EQ, GbStatus.SHIPPED))
                    .orderByDesc(ID)
                    .toPredicate(root, query, cb));
            return em.createQuery(query).getResultList().stream().map(o -> o.id).collect(Collectors.toList());
        });
        assertThat(entities).containsExactly(5L, 3L, 2L);
    }

    @Test
    @DisplayName("an order by alias names a scalar subquery too, and an order by field follows it")
    void orderByASubqueryAliasThenAField() {
        List<Object> ids = read(em -> new JoinSpec<>(GbOrder.class)
                        .where(status(Op.EQ, GbStatus.SHIPPED))
                        .select(ID, "id")
                        .selectSubquery(
                                "ordersOfCustomer",
                                SubQuery.count(GbOrder.class).correlate(CUSTOMER_ID, CUSTOMER_ID))
                        .orderByAsc("ordersOfCustomer")
                        .orderByAsc(ID)
                        .findAllAsMap(em))
                .stream()
                .map(r -> r.get("id"))
                .collect(Collectors.toList());

        // customer 2 has 2 orders (5 shipped), customer 1 has 4 (2 and 3 shipped)
        assertThat(ids).containsExactly(5L, 2L, 3L);
    }

    @Test
    @DisplayName("a spec that selects nothing is refused")
    void aSpecThatSelectsNothingIsRefused() {
        assertThatThrownBy(() -> read(em -> new JoinSpec<>(GbOrder.class).list(em, Long.class)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("No fields selected");
    }

    @Test
    @DisplayName("the SUM of an Integer field is a Long, and holds a total past Integer.MAX_VALUE")
    void anIntegerSumPastIntegerMaxValue() {
        EntityManager em = emf.createEntityManager();
        em.getTransaction().begin();
        for (long id = 101; id <= 104; id++) {
            order(em, id, 9L, GbStatus.PLACED, "1.00", 2_000_000_000, "2026-05-01");
        }
        em.getTransaction().commit();
        em.close();
        try {
            List<Map<String, Object>> rows = read(e -> new JoinSpec<>(GbOrder.class)
                    .where(CUSTOMER_ID.where(Op.EQ, 9L))
                    .sum(QUANTITY, "pieces")
                    .sum(QUANTITY, "placedPieces", status(Op.EQ, GbStatus.PLACED))
                    .findAllAsMap(e));

            assertThat(rows.get(0))
                    .containsEntry("pieces", 8_000_000_000L)
                    .containsEntry("placedPieces", 8_000_000_000L);
        } finally {
            EntityManager cleanup = emf.createEntityManager();
            cleanup.getTransaction().begin();
            cleanup.createQuery("delete from GbOrder o where o.customerId = 9").executeUpdate();
            cleanup.getTransaction().commit();
            cleanup.close();
        }
    }

    @Test
    @DisplayName("list(em, Map.class) answers the rows of findAllAsMap, the aliases as given")
    void listAsMapsKeepsTheAliases() {
        @SuppressWarnings("rawtypes")
        List<Map> rows = read(em -> new JoinSpec<>(GbOrder.class)
                .count("allOrders")
                .sum(TOTAL, "totalRevenue")
                .list(em, Map.class));

        assertThat(rows).hasSize(1);
        assertThat(rows.get(0)).containsOnlyKeys("allOrders", "totalRevenue").containsEntry("allOrders", 8L);
    }

    @Test
    @DisplayName("a condition through an association joins it for the whole query, unless it joins it left itself")
    void aConditionThroughAnAssociationJoinsItForTheWholeQuery() {
        // Only orders 1 (VIP) and 2 (STD) name a buyer; the path buyer.grade joins buyer as a where would.
        List<Map<String, Object>> joined = read(em -> new JoinSpec<>(GbOrder.class)
                .count("all")
                .count("vip", BUYER_GRADE.where(Op.EQ, "VIP"))
                .findAllAsMap(em));
        assertThat(joined.get(0)).containsEntry("all", 2L).containsEntry("vip", 1L);

        // A leftJoin on the spec does not change it: the condition's path makes a join of its own.
        List<Map<String, Object>> withLeftJoin = read(em -> new JoinSpec<>(GbOrder.class)
                .leftJoin(BUYER)
                .count("all")
                .count("vip", BUYER_GRADE.where(Op.EQ, "VIP"))
                .findAllAsMap(em));
        assertThat(withLeftJoin.get(0)).containsEntry("all", 2L).containsEntry("vip", 1L);

        // A Specification that joins it left keeps the orders without one.
        List<Map<String, Object>> leftJoined = read(em -> new JoinSpec<>(GbOrder.class)
                .count("all")
                .count(
                        "vip",
                        (root, query, cb) ->
                                cb.equal(root.join("buyer", JoinType.LEFT).get("grade"), "VIP"))
                .findAllAsMap(em));
        assertThat(leftJoined.get(0)).containsEntry("all", 8L).containsEntry("vip", 1L);
    }
}
