package com.ledgerflow.notification.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Stands in for an email provider. It writes a log line and never opens a network connection. */
@Component
class SimulatedEmailSender {

    private static final Logger log = LoggerFactory.getLogger(SimulatedEmailSender.class);

    void send(String address, String subject) {
        log.info("Simulated email to {}: {}", address, subject);
    }
}
