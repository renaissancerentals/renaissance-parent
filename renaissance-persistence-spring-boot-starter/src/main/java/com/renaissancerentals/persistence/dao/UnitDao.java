package com.renaissancerentals.persistence.dao;

import com.renaissancerentals.persistence.entity.UnitEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.query.Param;

public interface UnitDao extends CrudRepository<UnitEntity, String> {

    /** The address of every unit on the public site. A unit without its own address has that of its floorplan or property. */
    @Query("SELECT u.id, COALESCE(u.address, f.address, p.address) AS address, "
            + "COALESCE(u.zipcode, f.zipcode, p.zipcode) AS zipcode FROM unit u "
            + "JOIN floorplan f ON f.id = u.floorplan_id JOIN property p ON p.id = f.property_id "
            + "WHERE u.active = true AND f.active = true AND p.active = true")
    List<UnitAddressRow> findAllActiveAddresses();

    List<UnitEntity> findAllByFloorplanId(String floorplanId);

    /** The units of a floorplan that the public site may show: those nobody is already committed to. */
    @Query(value = "SELECT u.* FROM unit u WHERE u.floorplan_id = :floorplanId" + UnitHold.NOT_HELD)
    List<UnitEntity> findAllNotHeldByFloorplanId(@Param("floorplanId") String floorplanId);

    /** A unit, unless somebody is already committed to it. */
    @Query(value = "SELECT u.* FROM unit u WHERE u.id = :unitId" + UnitHold.NOT_HELD)
    Optional<UnitEntity> findNotHeldById(@Param("unitId") String unitId);
}
