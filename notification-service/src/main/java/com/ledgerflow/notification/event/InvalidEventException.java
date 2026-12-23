package com.ledgerflow.notification.event;

/** The message can never be processed, so retrying is pointless and it goes straight to the dead-letter topic. */
class InvalidEventException extends RuntimeException {

    InvalidEventException(String message, Throwable cause) {
        super(message, cause);
    }
}
