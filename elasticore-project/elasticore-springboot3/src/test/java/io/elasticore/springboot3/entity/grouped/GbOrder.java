package io.elasticore.springboot3.entity.grouped;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import java.math.BigDecimal;
import java.time.LocalDate;

/** An order of a customer, as a summary groups them: its status is stored as its code, as a generated enum's. */
@Entity
public class GbOrder {
    @Id
    public Long id;

    public Long customerId;

    @Column(length = 1)
    @Convert(converter = GbStatus.EntityConverter.class)
    public GbStatus status;

    public BigDecimal total;

    public Integer quantity;

    public LocalDate placedOn;

    /** Optional: most orders here name none. */
    @ManyToOne
    public GbCustomer buyer;
}
