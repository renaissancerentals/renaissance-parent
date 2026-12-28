package com.renaissancerentals.persistence.dao;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.renaissancerentals.persistence.entity.UnitEntity;
import com.renaissancerentals.persistence.support.PostgresIntegrationTest;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class UnitDaoIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private UnitDao unitDao;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void seed() {
        jdbcTemplate.update("DELETE FROM unit");
        jdbcTemplate.update("DELETE FROM floorplan");
        jdbcTemplate.update("DELETE FROM property");

        jdbcTemplate.update("INSERT INTO property (id, name) VALUES ('p-active', 'Active Property')");
        jdbcTemplate.update(
                "INSERT INTO property (id, name, active) VALUES ('p-inactive', 'Inactive Property', false)");

        jdbcTemplate.update(
                "INSERT INTO floorplan (id, name, property_id) VALUES ('f-active', 'Active Floorplan', 'p-active')");
        jdbcTemplate.update(
                "INSERT INTO floorplan (id, name, property_id, active) VALUES ('f-inactive', 'Inactive Floorplan', 'p-inactive', false)");

        jdbcTemplate.update("INSERT INTO unit (id, floorplan_id) VALUES ('u-active', 'f-active')");
        jdbcTemplate.update(
                "INSERT INTO unit (id, floorplan_id, active) VALUES ('u-inactive-unit', 'f-active', false)");
        jdbcTemplate.update("INSERT INTO unit (id, floorplan_id) VALUES ('u-inactive-floorplan', 'f-inactive')");
    }

    @Test
    void activeAddressesRequireUnitFloorplanAndPropertyAllActive() {
        assertThat(unitDao.findAllActiveAddresses())
                .extracting(UnitAddressRow::id)
                .containsExactly("u-active");
    }

    @Test
    void activeAddressesFallBackToFloorplanThenProperty() {
        jdbcTemplate.update("UPDATE property SET address = 'property st', zipcode = '3'");
        assertThat(unitDao.findAllActiveAddresses())
                .containsExactly(new UnitAddressRow("u-active", "property st", "3"));

        jdbcTemplate.update("UPDATE floorplan SET address = 'floorplan st', zipcode = '2'");
        assertThat(unitDao.findAllActiveAddresses())
                .containsExactly(new UnitAddressRow("u-active", "floorplan st", "2"));

        jdbcTemplate.update("UPDATE unit SET address = 'unit st', zipcode = '1'");
        assertThat(unitDao.findAllActiveAddresses()).containsExactly(new UnitAddressRow("u-active", "unit st", "1"));
    }

    /** Joined columns with the same name make Spring Data warn once per column and row, which floods the log. */
    @Test
    void activeAddressesLogNoWarnings() {
        var log = (Logger) LoggerFactory.getLogger("org.springframework.data.jdbc.core.convert");
        var events = new ListAppender<ILoggingEvent>();
        events.start();
        log.addAppender(events);
        try {
            unitDao.findAllActiveAddresses();
        } finally {
            log.detachAppender(events);
        }

        assertThat(events.list).isEmpty();
    }

    @Test
    void findAllByFloorplanIdReturnsAllUnitsRegardlessOfActiveState() {
        List<UnitEntity> result = unitDao.findAllByFloorplanId("f-active");

        assertThat(result).hasSize(2);
    }

    @Test
    void notHeldReadsLeaveOutUnitsWithAPendingLeaseOrARenewingTenant() {
        jdbcTemplate.update("INSERT INTO unit (id, floorplan_id) VALUES ('u-pending', 'f-active')");
        jdbcTemplate.update("INSERT INTO unit (id, floorplan_id) VALUES ('u-renew', 'f-active')");
        jdbcTemplate.update("INSERT INTO pending_note (unit_id, note, due_date, pending_lease) "
                + "VALUES ('u-pending', 'lease', CURRENT_DATE, TRUE)");
        jdbcTemplate.update("INSERT INTO renew_note (unit_id, renew_type) VALUES ('u-renew', 'YES')");

        assertThat(unitDao.findAllNotHeldByFloorplanId("f-active"))
                .extracting(UnitEntity::getId)
                .containsExactlyInAnyOrder("u-active", "u-inactive-unit");
        assertThat(unitDao.findNotHeldById("u-pending")).isEmpty();
        assertThat(unitDao.findNotHeldById("u-renew")).isEmpty();
        assertThat(unitDao.findNotHeldById("u-active")).isPresent();
    }

    @Test
    void notHeldReadsShowAUnitAgainOnceItsPendingLeaseDueDateHasPassedOrForMaybe() {
        jdbcTemplate.update("INSERT INTO pending_note (unit_id, note, due_date, pending_lease) "
                + "VALUES ('u-active', 'lease', CURRENT_DATE - 1, TRUE)");
        assertThat(unitDao.findNotHeldById("u-active")).isPresent();

        jdbcTemplate.update("INSERT INTO renew_note (unit_id, renew_type, extension_date) "
                + "VALUES ('u-active', 'MAYBE', CURRENT_DATE + 10)");
        assertThat(unitDao.findNotHeldById("u-active")).isPresent();
    }
}
