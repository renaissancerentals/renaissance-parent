package com.renaissancerentals.persistence.dao;

/** The address of a unit, as read by {@link UnitDao#findAllActiveAddresses()}. */
public record UnitAddressRow(String id, String address, String zipcode) {}
