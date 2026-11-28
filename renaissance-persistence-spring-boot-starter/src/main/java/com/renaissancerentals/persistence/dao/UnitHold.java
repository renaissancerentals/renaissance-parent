package com.renaissancerentals.persistence.dao;

/**
 * SQL that keeps a unit off the public site while somebody is already committed to it. Meant to be appended to a
 * condition on {@code unit u}, and shared by every public read of units so that they all agree.
 *
 * <ul>
 *   <li>A pending note flagged as a pending lease holds the unit until its due date has passed.
 *   <li>A renew note of {@code YES} holds the unit for as long as it says so. The renew dialog only asks for a date on
 *       {@code MAYBE}, so a {@code YES} has none; staff change the note when the lease cycle turns over. {@code MAYBE}
 *       holds nothing.
 * </ul>
 *
 * The pending lease is judged against today at query time, so nothing has to clear its flag when the date goes by.
 */
public final class UnitHold {

    public static final String NOT_HELD = """
             AND NOT EXISTS (SELECT 1 FROM pending_note pn
                             WHERE pn.unit_id = u.id AND pn.pending_lease = TRUE AND pn.due_date >= CURRENT_DATE)
             AND NOT EXISTS (SELECT 1 FROM renew_note rn
                             WHERE rn.unit_id = u.id AND rn.renew_type = 'YES')
            """;

    private UnitHold() {}
}
