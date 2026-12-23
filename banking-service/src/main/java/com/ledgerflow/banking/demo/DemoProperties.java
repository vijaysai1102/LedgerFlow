package com.ledgerflow.banking.demo;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("ledgerflow.demo")
record DemoProperties(boolean enabled, String password) {
}
