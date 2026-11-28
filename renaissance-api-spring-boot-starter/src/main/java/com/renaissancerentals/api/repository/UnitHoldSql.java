package com.renaissancerentals.api.repository;

/**
 * SQL that keeps a unit off the public site while somebody is already committed to it. Meant to be appended to the join
 * on {@code unit u}.
 *
 * <ul>
 *   <li>A pending note flagged as a pending lease holds the unit until its due date has passed.
 *   <li>A renew note of {@code YES} holds the unit until its extension date has passed. A renewal without an extension
 *       date holds nothing, and neither does {@code MAYBE}.
 * </ul>
 *
 * Both are judged against today at query time, so nothing has to clear a flag when its date goes by.
 */
final class UnitHoldSql {

    static final String NOT_HELD = """
             AND NOT EXISTS (SELECT 1 FROM pending_note pn
                             WHERE pn.unit_id = u.id AND pn.pending_lease = TRUE AND pn.due_date >= CURRENT_DATE)
             AND NOT EXISTS (SELECT 1 FROM renew_note rn
                             WHERE rn.unit_id = u.id AND rn.renew_type = 'YES' AND rn.extension_date >= CURRENT_DATE)
            """;

    private UnitHoldSql() {}
}
