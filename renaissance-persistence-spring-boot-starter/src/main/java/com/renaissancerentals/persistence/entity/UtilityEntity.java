package com.renaissancerentals.persistence.entity;

import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedBy;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.relational.core.mapping.Table;

@Data
@EqualsAndHashCode(of = "id")
@Table(name = UtilityEntity.TABLE_NAME)
public class UtilityEntity implements Serializable, FloorplanAware {
    public static final String TABLE_NAME = "utility";

    @Id
    private Long id;

    private String name;

    private String floorplanId;

    private String type;

    /** The single average bill, or the low end of a range when {@link #averageMonthlyBillMax} is set. */
    private Float averageMonthlyBill;

    /** High end of the average bill range; null when the bill is a single value. */
    private Float averageMonthlyBillMax;

    @LastModifiedBy
    private String lastModifiedBy;

    @LastModifiedDate
    private LocalDateTime lastModifiedDate;
}
