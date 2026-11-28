package com.renaissancerentals.persistence.dao;

import static org.assertj.core.api.Assertions.assertThat;

import com.renaissancerentals.persistence.entity.UnitEntity;
import com.renaissancerentals.persistence.support.PostgresIntegrationTest;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
    void findAllActiveRequiresUnitFloorplanAndPropertyAllActive() {
        List<UnitEntity> result = unitDao.findAllActive();

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().getId()).isEqualTo("u-active");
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
