package com.ledgerflow.banking.transaction;

import com.ledgerflow.banking.account.Account;
import com.ledgerflow.banking.common.Names;
import com.ledgerflow.banking.common.PageResponse;
import com.ledgerflow.banking.transaction.TransactionView.Direction;
import com.ledgerflow.banking.transaction.TransactionView.Party;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Read side for transaction history. SQL is used because the query shape decides how well it is indexed. */
@Repository
@Transactional(readOnly = true)
public class TransactionQueries {

    private static final String SELECT_VIEW = """
            SELECT t.*, s.account_number AS source_number, s.nickname AS source_nickname, s.owner_id AS source_owner,
                   su.full_name AS source_name, d.account_number AS destination_number,
                   d.nickname AS destination_nickname, d.owner_id AS destination_owner,
                   du.full_name AS destination_name
            FROM transactions t
            JOIN accounts s ON s.id = t.source_account_id
            JOIN accounts d ON d.id = t.destination_account_id
            LEFT JOIN users su ON su.id = s.owner_id
            LEFT JOIN users du ON du.id = d.owner_id
            """;
    // The receiving side never sees a rejected attempt.
    private static final String VISIBLE_TO_CUSTOMER = """
            (t.source_account_id IN (SELECT id FROM accounts WHERE owner_id = :viewerId)
             OR (t.destination_account_id IN (SELECT id FROM accounts WHERE owner_id = :viewerId)
                 AND (t.status <> 'REJECTED' OR t.type = 'DEPOSIT')))
            """;
    private static final String NEWEST_FIRST = " ORDER BY t.created_at DESC, t.id DESC LIMIT :limit OFFSET :offset";

    private final JdbcClient jdbc;

    TransactionQueries(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public PageResponse<TransactionView> searchForCustomer(UUID viewerId, TransactionFilter filter, int page,
            int size) {
        List<String> conditions = new ArrayList<>(List.of(VISIBLE_TO_CUSTOMER));
        Map<String, Object> parameters = new HashMap<>(Map.of("viewerId", viewerId));
        return search(conditions, parameters, filter, page, size, viewerId);
    }

    public PageResponse<TransactionView> searchAll(TransactionFilter filter, int page, int size) {
        return search(new ArrayList<>(List.of("TRUE")), new HashMap<>(), filter, page, size, null);
    }

    public Optional<TransactionView> findForCustomer(UUID viewerId, UUID transactionId) {
        return jdbc.sql(SELECT_VIEW + " WHERE t.id = :id AND " + VISIBLE_TO_CUSTOMER)
                .param("id", transactionId).param("viewerId", viewerId)
                .query((row, index) -> toView(row, viewerId)).optional();
    }

    public Optional<TransactionView> findAny(UUID transactionId) {
        return jdbc.sql(SELECT_VIEW + " WHERE t.id = :id").param("id", transactionId)
                .query((row, index) -> toView(row, null)).optional();
    }

    private PageResponse<TransactionView> search(List<String> conditions, Map<String, Object> parameters,
            TransactionFilter filter, int page, int size, UUID viewerId) {
        addFilter(filter, conditions, parameters);
        String where = " WHERE " + String.join(" AND ", conditions);
        long total = jdbc.sql("SELECT count(*) FROM transactions t" + where).params(parameters)
                .query(Long.class).single();
        parameters.put("limit", size);
        parameters.put("offset", (long) page * size);
        List<TransactionView> items = jdbc.sql(SELECT_VIEW + where + NEWEST_FIRST).params(parameters)
                .query((row, index) -> toView(row, viewerId)).list();
        return PageResponse.of(items, page, size, total);
    }

    private static void addFilter(TransactionFilter filter, List<String> conditions, Map<String, Object> parameters) {
        if (filter.accountId() != null) {
            conditions.add("(t.source_account_id = :accountId OR t.destination_account_id = :accountId)");
            parameters.put("accountId", filter.accountId());
        }
        if (filter.type() != null) {
            conditions.add("t.type = :type");
            parameters.put("type", filter.type().name());
        }
        if (filter.status() != null) {
            conditions.add("t.status = :status");
            parameters.put("status", filter.status().name());
        }
        if (filter.from() != null) {
            conditions.add("t.created_at >= :from");
            parameters.put("from", filter.from().atOffset(ZoneOffset.UTC));
        }
        if (filter.to() != null) {
            conditions.add("t.created_at < :to");
            parameters.put("to", filter.to().atOffset(ZoneOffset.UTC));
        }
        if (filter.minAmount() != null) {
            conditions.add("t.amount >= :minAmount");
            parameters.put("minAmount", filter.minAmount());
        }
        if (filter.maxAmount() != null) {
            conditions.add("t.amount <= :maxAmount");
            parameters.put("maxAmount", filter.maxAmount());
        }
        if (filter.search() != null && !filter.search().isBlank()) {
            conditions.add("(t.description ILIKE :search ESCAPE '!' OR t.reference ILIKE :search ESCAPE '!')");
            parameters.put("search", "%" + escapeLike(filter.search().strip()) + "%");
        }
    }

    private static String escapeLike(String text) {
        return text.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }

    private static TransactionView toView(ResultSet row, UUID viewerId) throws SQLException {
        String rejection = row.getString("rejection_code");
        RejectionCode rejectionCode = rejection == null ? null : RejectionCode.valueOf(rejection);
        return new TransactionView(row.getObject("id", UUID.class), row.getString("reference"),
                TransactionType.valueOf(row.getString("type")), TransactionStatus.valueOf(row.getString("status")),
                row.getBigDecimal("amount"), row.getString("currency"), party(row, "source", viewerId),
                party(row, "destination", viewerId), TransactionCategory.valueOf(row.getString("category")),
                row.getString("description"), rejectionCode, rejectionCode == null ? null : rejectionCode.message(),
                row.getObject("reversal_of", UUID.class), row.getString("correlation_id"),
                row.getTimestamp("created_at").toInstant(), direction(row, viewerId));
    }

    private static Party party(ResultSet row, String side, UUID viewerId) throws SQLException {
        String accountNumber = row.getString(side + "_number");
        UUID ownerId = row.getObject(side + "_owner", UUID.class);
        UUID accountId = row.getObject(side + "_account_id", UUID.class);
        if (ownerId == null) {
            return new Party(null, accountNumber, row.getString(side + "_nickname"));
        }
        String ownerName = row.getString(side + "_name");
        if (viewerId == null) {
            return new Party(accountId, accountNumber, ownerName);
        }
        return viewerId.equals(ownerId)
                ? new Party(accountId, accountNumber, row.getString(side + "_nickname"))
                : new Party(null, Account.mask(accountNumber), Names.abbreviate(ownerName));
    }

    private static Direction direction(ResultSet row, UUID viewerId) throws SQLException {
        if (viewerId == null) {
            return null;
        }
        boolean ownsSource = viewerId.equals(row.getObject("source_owner", UUID.class));
        boolean ownsDestination = viewerId.equals(row.getObject("destination_owner", UUID.class));
        if (ownsSource && ownsDestination) {
            return Direction.INTERNAL;
        }
        return ownsSource ? Direction.OUTGOING : Direction.INCOMING;
    }
}
