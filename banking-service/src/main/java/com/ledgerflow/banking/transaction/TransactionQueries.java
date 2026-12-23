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
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Read side for transaction history. SQL is used because the query shape decides how well it is indexed. */
@Repository
@Transactional(readOnly = true)
public class TransactionQueries {

    private static final String VIEW_COLUMNS = """
            SELECT t.*, s.account_number AS source_number, s.nickname AS source_nickname, s.owner_id AS source_owner,
                   su.full_name AS source_name, d.account_number AS destination_number,
                   d.nickname AS destination_nickname, d.owner_id AS destination_owner,
                   du.full_name AS destination_name
            """;
    private static final String PARTY_JOINS = """
            JOIN accounts s ON s.id = t.source_account_id
            JOIN accounts d ON d.id = t.destination_account_id
            LEFT JOIN users su ON su.id = s.owner_id
            LEFT JOIN users du ON du.id = d.owner_id
            """;
    private static final String SELECT_VIEW = VIEW_COLUMNS + " FROM transactions t " + PARTY_JOINS;
    // The receiving side never sees a rejected attempt.
    private static final String VISIBLE_TO_CUSTOMER = """
            (t.source_account_id IN (SELECT id FROM accounts WHERE owner_id = :viewerId)
             OR (t.destination_account_id IN (SELECT id FROM accounts WHERE owner_id = :viewerId)
                 AND (t.status <> 'REJECTED' OR t.type = 'DEPOSIT')))
            """;
    private static final String NEWEST_FIRST = " ORDER BY t.created_at DESC, t.id DESC ";
    private static final String PAGE = " LIMIT :limit OFFSET :offset";

    /*
     * A single OR over both sides of a transaction cannot use an index in date order, so PostgreSQL reads the whole
     * table for a customer with few transactions. Each side is therefore queried on its own. A transaction between
     * two accounts of the same customer belongs to the sent side only, so none appears twice.
     */
    private static final String OWNED_ACCOUNTS = "WITH owned AS (SELECT id FROM accounts WHERE owner_id = :viewerId) ";
    private static final String SENT = "t.source_account_id = owned.id";
    private static final String RECEIVED = """
            t.destination_account_id = owned.id AND t.source_account_id NOT IN (SELECT id FROM owned)
            AND (t.status <> 'REJECTED' OR t.type = 'DEPOSIT')
            """;

    private final JdbcClient jdbc;

    TransactionQueries(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public PageResponse<TransactionView> searchForCustomer(UUID viewerId, TransactionFilter filter, int page,
            int size) {
        Map<String, Object> parameters = new HashMap<>();
        parameters.put("viewerId", viewerId);
        String filters = and(filterConditions(filter, parameters));
        long total = jdbc.sql(OWNED_ACCOUNTS + "SELECT (" + countSide(SENT, filters) + ") + ("
                + countSide(RECEIVED, filters) + ")").params(parameters).query(Long.class).single();

        long offset = (long) page * size;
        parameters.put("limit", size);
        parameters.put("offset", offset);
        // The page can come entirely from one side, so each side must supply every row up to its end.
        parameters.put("window", offset + size);
        List<TransactionView> items = jdbc.sql(OWNED_ACCOUNTS + VIEW_COLUMNS + " FROM (" + newestOfSide(SENT, filters)
                        + " UNION ALL " + newestOfSide(RECEIVED, filters) + ") t " + PARTY_JOINS + NEWEST_FIRST + PAGE)
                .params(parameters).query((row, index) -> toView(row, viewerId)).list();
        return PageResponse.of(items, page, size, total);
    }

    private static String countSide(String side, String filters) {
        return "SELECT count(*) FROM owned JOIN transactions t ON " + side + filters;
    }

    private static String newestOfSide(String side, String filters) {
        return "SELECT newest.* FROM owned CROSS JOIN LATERAL (SELECT t.* FROM transactions t WHERE " + side + filters
                + NEWEST_FIRST + "LIMIT :window) newest";
    }

    public PageResponse<TransactionView> searchAll(TransactionFilter filter, int page, int size) {
        Map<String, Object> parameters = new HashMap<>();
        List<String> conditions = filterConditions(filter, parameters);
        String where = " WHERE TRUE" + and(conditions);
        long total = jdbc.sql("SELECT count(*) FROM transactions t" + where).params(parameters)
                .query(Long.class).single();
        parameters.put("limit", size);
        parameters.put("offset", (long) page * size);
        List<TransactionView> items = jdbc.sql(SELECT_VIEW + where + NEWEST_FIRST + PAGE).params(parameters)
                .query((row, index) -> toView(row, null)).list();
        return PageResponse.of(items, page, size, total);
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

    private static String and(List<String> conditions) {
        return conditions.stream().map(condition -> " AND " + condition).collect(Collectors.joining());
    }

    private static List<String> filterConditions(TransactionFilter filter, Map<String, Object> parameters) {
        List<String> conditions = new ArrayList<>();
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
        return conditions;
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
