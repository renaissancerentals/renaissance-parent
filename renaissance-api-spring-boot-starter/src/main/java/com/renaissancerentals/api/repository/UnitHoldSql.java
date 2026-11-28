package com.renaissancerentals.api.repository;

import com.renaissancerentals.persistence.dao.UnitHold;

/** The hold rule (see {@link UnitHold}) as it is appended to the join on {@code unit u} in the listing queries. */
final class UnitHoldSql {

    static final String NOT_HELD = UnitHold.NOT_HELD;

    private UnitHoldSql() {}
}
