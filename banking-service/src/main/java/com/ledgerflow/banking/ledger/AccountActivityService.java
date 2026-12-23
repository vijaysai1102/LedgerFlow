package com.ledgerflow.banking.ledger;

import com.ledgerflow.banking.common.PageResponse;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountActivityService {

    private final JdbcClient jdbc;

    AccountActivityService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public PageResponse<AccountActivityEntry> list(UUID accountId, int page, int size) {
        long total = jdbc.sql("SELECT count(*) FROM ledger_entries WHERE account_id = :accountId")
                .param("accountId", accountId).query(Long.class).single();
        List<AccountActivityEntry> entries = jdbc.sql("""
                        SELECT e.id, e.transaction_id, t.reference, t.type, t.description, e.direction, e.amount,
                               e.balance_after, e.created_at
                        FROM ledger_entries e JOIN transactions t ON t.id = e.transaction_id
                        WHERE e.account_id = :accountId
                        ORDER BY e.id DESC LIMIT :limit OFFSET :offset
                        """)
                .param("accountId", accountId)
                .param("limit", size)
                .param("offset", (long) page * size)
                .query((row, index) -> new AccountActivityEntry(row.getLong("id"),
                        row.getObject("transaction_id", UUID.class), row.getString("reference"),
                        row.getString("type"), row.getString("description"),
                        EntryDirection.valueOf(row.getString("direction")), row.getBigDecimal("amount"),
                        row.getBigDecimal("balance_after"), row.getTimestamp("created_at").toInstant()))
                .list();
        return PageResponse.of(entries, page, size, total);
    }
}
