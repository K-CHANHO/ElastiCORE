package io.elasticore.sample.petstore;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import io.elasticore.sample.petstore.domain.model.OrderStatus;
import io.elasticore.sample.petstore.domain.model.Q;
import io.elasticore.springboot3.domain.Money;
import io.elasticore.springboot3.domain.Quantity;
import io.elasticore.springboot3.entity.Op;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * A summary per customer from one grouped query (issue 529), on whichever database the test runs: each column an
 * aggregate over the group's orders with a condition of its own, written as CASE WHEN from the condition a where
 * takes. The orders are written by SQL with the status codes the column holds ('PLC', 'SHP', 'CAN'), so a count by
 * OrderStatus.SHIPPED is right only when the condition compares the stored code.
 */
class GroupBySummaryCheck {

    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;

    /**
     * One line of the summary, filled by alias as a DBMS port's result is. A SUM of a money field is Money: Hibernate
     * reads it through the field's converter.
     */
    public static class CustomerOrderSummary {
        public Long customerId;
        public Long placed;
        public Long notShipped;
        public Money revenue;
    }

    /** One line of the average quantity per order. */
    public static class OrderQuantity {
        public String orderId;
        public Double averageQuantity;
        public Double averageOfSeveral;
    }

    public void summarizesEachCustomersOrders() {
        List<Long> customers = new ArrayList<Long>();
        try {
            long a = customer("grp-a", customers);
            long b = customer("grp-b", customers);
            long c = customer("grp-c", customers);
            order("grp-1", a, "PLC", "10.00");
            order("grp-2", a, "SHP", "20.00");
            order("grp-3", a, "SHP", "30.00");
            order("grp-4", a, "CAN", "99.00");
            order("grp-5", b, "SHP", "100.00");
            order("grp-6", b, "PLC", "5.00");
            order("grp-7", c, "PLC", "7.00");

            List<CustomerOrderSummary> rows = Q.PurchaseOrder.joinSpec()
                    .where(Q.PurchaseOrder.customerId(Op.IN, customers),
                            Q.PurchaseOrder.status(Op.NEQ, OrderStatus.CANCELLED))
                    .groupBy(Q.PurchaseOrder.customer().getCustomerId(), "customerId")
                    .count("placed")
                    .count("notShipped", Q.PurchaseOrder.status(Op.NEQ, OrderStatus.SHIPPED))
                    .sum(Q.PurchaseOrder.getTotal(), "revenue", Q.PurchaseOrder.status(Op.EQ, OrderStatus.SHIPPED))
                    .having("placed", Op.GTE, 2)
                    .orderByDesc("revenue")
                    .list(em, CustomerOrderSummary.class);

            assertThat(rows).extracting(r -> r.customerId).containsExactly(b, a);
            assertThat(rows).extracting(r -> r.placed).containsExactly(2L, 3L);
            assertThat(rows).extracting(r -> r.notShipped).containsExactly(1L, 1L);
            assertThat(rows).extracting(r -> r.revenue).containsExactly(Money.of("100.00"), Money.of("50.00"));
            assertThat(jdbc.queryForObject(
                            "SELECT COUNT(*) FROM ps_purchase_order WHERE status = 'SHP' AND customer_id = ?",
                            Long.class,
                            a))
                    .isEqualTo(rows.get(1).placed - rows.get(1).notShipped);
        } finally {
            jdbc.update("DELETE FROM ps_purchase_order WHERE order_id LIKE 'grp-%'");
            for (Long id : customers) jdbc.update("DELETE FROM ps_customer WHERE customer_id = ?", id);
        }
    }

    /** An average of whole numbers keeps its fraction on every database (SQL Server's own AVG of an INT does not). */
    public void averagesWholeNumbersWithTheirFraction() {
        List<Long> customers = new ArrayList<Long>();
        try {
            long a = customer("grp-a", customers);
            order("grp-1", a, "PLC", "10.00");
            order("grp-2", a, "PLC", "20.00");
            line("grp-1-1", "grp-1", 1);
            line("grp-1-2", "grp-1", 2);
            line("grp-1-3", "grp-1", 5);
            line("grp-2-1", "grp-2", 4);

            List<OrderQuantity> rows = Q.OrderLine.joinSpec()
                    .where(Q.OrderLine.order().orderId(Op.STARTS_WITH, "grp-"))
                    .groupBy(Q.OrderLine.order().getOrderId(), "orderId")
                    .avg(Q.OrderLine.getQuantity(), "averageQuantity")
                    .avg(Q.OrderLine.getQuantity(), "averageOfSeveral", Q.OrderLine.quantity(Op.GT, Quantity.of(1)))
                    .orderByAsc("orderId")
                    .list(em, OrderQuantity.class);

            assertThat(rows).extracting(r -> r.orderId).containsExactly("grp-1", "grp-2");
            assertThat(rows.get(0).averageQuantity).isCloseTo(8.0 / 3, within(1e-9));
            assertThat(rows.get(0).averageOfSeveral).isEqualTo(3.5);
            assertThat(rows.get(1).averageQuantity).isEqualTo(4.0);
        } finally {
            jdbc.update("DELETE FROM ps_order_line WHERE line_id LIKE 'grp-%'");
            jdbc.update("DELETE FROM ps_purchase_order WHERE order_id LIKE 'grp-%'");
            for (Long id : customers) jdbc.update("DELETE FROM ps_customer WHERE customer_id = ?", id);
        }
    }

    /**
     * The SUM of an INT column past Integer.MAX_VALUE: summed as a BIGINT on every database - SQL Server's own SUM of an
     * INT overflows, and Hibernate would answer an Integer.
     */
    public void sumsWholeNumbersPastIntegerMaxValue() {
        List<Long> parties = new ArrayList<Long>();
        try {
            person("grp-sum-1", 2_000_000_000, parties);
            person("grp-sum-2", 2_000_000_000, parties);

            List<Map<String, Object>> rows = io.elasticore.sample.petstore.refdata.domain.model.Q.Person.joinSpec()
                    .where(io.elasticore.sample.petstore.refdata.domain.model.Q.Person.name(Op.STARTS_WITH, "grp-sum-"))
                    .sum(io.elasticore.sample.petstore.refdata.domain.model.Q.Person.getBirthYear(), "years")
                    .findAllAsMap(em);

            assertThat(rows).hasSize(1);
            assertThat(rows.get(0)).containsEntry("years", 4_000_000_000L);
        } finally {
            for (Long id : parties) {
                jdbc.update("DELETE FROM ref_person WHERE party_id = ?", id);
                jdbc.update("DELETE FROM ref_party WHERE party_id = ?", id);
            }
        }
    }

    private void person(String name, int birthYear, List<Long> made) {
        jdbc.update("INSERT INTO ref_party (name, version) VALUES (?, 0)", name);
        Long id = jdbc.queryForObject("SELECT party_id FROM ref_party WHERE name = ?", Long.class, name);
        made.add(id);
        jdbc.update("INSERT INTO ref_person (birth_year, party_id) VALUES (?, ?)", birthYear, id);
    }

    private long customer(String login, List<Long> made) {
        jdbc.update("INSERT INTO ps_customer (login, password, first_name, last_name) VALUES (?, 'x', 'Group', 'By')",
                login);
        Long id = jdbc.queryForObject("SELECT customer_id FROM ps_customer WHERE login = ?", Long.class, login);
        made.add(id);
        return id;
    }

    private void order(String id, long customer, String status, String total) {
        jdbc.update("INSERT INTO ps_purchase_order (order_id, customer_id, status, credit_card_number,"
                        + " credit_card_type, credit_card_exp_date, total, version)"
                        + " VALUES (?, ?, ?, '4111', 'VISA', '12/30', ?, 0)",
                id, customer, status, new BigDecimal(total));
    }

    private void line(String id, String order, int quantity) {
        jdbc.update("INSERT INTO ps_order_line (line_id, order_order_id, quantity) VALUES (?, ?, ?)",
                id, order, quantity);
    }
}
