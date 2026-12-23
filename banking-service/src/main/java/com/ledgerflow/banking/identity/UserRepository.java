package com.ledgerflow.banking.identity;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface UserRepository extends JpaRepository<User, UUID> {

    boolean existsByEmail(String email);

    Optional<User> findByEmail(String email);

    /** Serializes password attempts for one user, so parallel guesses cannot bypass the lockout counter. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.email = :email")
    Optional<User> findByEmailForLogin(String email);

    @Query("select u from User u join u.roles r where r = :role and u.enabled = true")
    List<User> findEnabledByRole(RoleName role);

    @Query("""
            select u from User u
            where lower(u.email) like lower(concat('%', :search, '%'))
               or lower(u.fullName) like lower(concat('%', :search, '%'))
            """)
    Page<User> search(String search, Pageable pageable);
}
