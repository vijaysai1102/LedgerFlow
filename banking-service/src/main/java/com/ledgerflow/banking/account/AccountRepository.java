package com.ledgerflow.banking.account;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface AccountRepository extends JpaRepository<Account, UUID> {

    List<Account> findByOwnerIdOrderByCreatedAtAscIdAsc(UUID ownerId);

    Optional<Account> findByIdAndOwnerId(UUID id, UUID ownerId);

    /**
     * Locks every row in ascending id order. All money movement goes through this query, so two transactions
     * can never hold each other's next lock. Callers must not have loaded these accounts earlier in the same
     * transaction, because Hibernate would then return the stale instance.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Account a where a.id in :ids order by a.id")
    List<Account> lockInOrder(Collection<UUID> ids);

    @Query("""
            select a.id from Account a
            where a.accountNumber = :accountNumber
              and a.ownership = com.ledgerflow.banking.account.AccountOwnership.CUSTOMER
            """)
    Optional<UUID> findCustomerAccountId(String accountNumber);

    @Query(value = "select nextval('account_number_seq')", nativeQuery = true)
    long nextAccountNumber();

    long countByOwnerIdAndStatusNot(UUID ownerId, AccountStatus status);
}
