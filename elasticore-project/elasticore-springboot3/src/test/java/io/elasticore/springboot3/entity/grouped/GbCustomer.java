package io.elasticore.springboot3.entity.grouped;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

/** The customer an order may name, and its grade. */
@Entity
public class GbCustomer {
    @Id
    public Long id;

    public String grade;
}
