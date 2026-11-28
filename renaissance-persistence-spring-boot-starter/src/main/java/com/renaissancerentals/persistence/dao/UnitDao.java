package com.renaissancerentals.persistence.dao;

import com.renaissancerentals.persistence.entity.UnitEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.query.Param;

public interface UnitDao extends CrudRepository<UnitEntity, String> {

    @Query(
            value = "SELECT * FROM unit u \n" + "    JOIN floorplan f ON f.id=u.floorplan_id\n"
                    + "    JOIN property p ON p.id=f.property_id \n"
                    + "WHERE u.active=true AND f.active=true AND p.active=true")
    List<UnitEntity> findAllActive();

    List<UnitEntity> findAllByFloorplanId(String floorplanId);

    /** The units of a floorplan that the public site may show: those nobody is already committed to. */
    @Query(value = "SELECT u.* FROM unit u WHERE u.floorplan_id = :floorplanId" + UnitHold.NOT_HELD)
    List<UnitEntity> findAllNotHeldByFloorplanId(@Param("floorplanId") String floorplanId);

    /** A unit, unless somebody is already committed to it. */
    @Query(value = "SELECT u.* FROM unit u WHERE u.id = :unitId" + UnitHold.NOT_HELD)
    Optional<UnitEntity> findNotHeldById(@Param("unitId") String unitId);
}
