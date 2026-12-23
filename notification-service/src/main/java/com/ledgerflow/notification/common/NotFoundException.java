package com.ledgerflow.notification.common;

public class NotFoundException extends RuntimeException {

    public NotFoundException(String entityName) {
        super(entityName + " was not found");
    }
}
