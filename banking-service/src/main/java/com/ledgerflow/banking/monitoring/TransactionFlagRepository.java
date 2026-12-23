package com.ledgerflow.banking.monitoring;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface TransactionFlagRepository extends JpaRepository<TransactionFlag, UUID> {
}
