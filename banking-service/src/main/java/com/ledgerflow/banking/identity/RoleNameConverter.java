package com.ledgerflow.banking.identity;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter
class RoleNameConverter implements AttributeConverter<RoleName, Short> {

    @Override
    public Short convertToDatabaseColumn(RoleName role) {
        return role.databaseId();
    }

    @Override
    public RoleName convertToEntityAttribute(Short databaseId) {
        return RoleName.fromDatabaseId(databaseId);
    }
}
