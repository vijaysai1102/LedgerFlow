package com.ledgerflow.banking.demo;

import com.ledgerflow.banking.account.Account;
import com.ledgerflow.banking.account.AccountRepository;
import com.ledgerflow.banking.account.AccountType;
import com.ledgerflow.banking.common.CorrelationId;
import com.ledgerflow.banking.identity.RoleName;
import com.ledgerflow.banking.identity.User;
import com.ledgerflow.banking.identity.UserRepository;
import com.ledgerflow.banking.ledger.LedgerService;
import com.ledgerflow.banking.ledger.PostingDraft;
import com.ledgerflow.banking.transaction.TransactionCategory;
import com.ledgerflow.banking.transaction.TransactionService;
import com.ledgerflow.banking.transaction.TransactionType;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Creates demo users and months of history. Every amount goes through the ledger, so reconciliation still holds. */
@Component
@ConditionalOnProperty("ledgerflow.demo.enabled")
class DemoDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);
    private static final String FIRST_CUSTOMER_EMAIL = "alice@ledgerflow.test";
    private static final int MONTHS_OF_HISTORY = 6;
    private static final long RANDOM_SEED = 42;
    private static final int RAPID_TRANSFERS = 5;

    private final DemoProperties properties;
    private final UserRepository users;
    private final AccountRepository accounts;
    private final LedgerService ledger;
    private final TransactionService transactionService;
    private final PasswordEncoder passwordEncoder;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final Random random = new Random(RANDOM_SEED);

    DemoDataSeeder(DemoProperties properties, UserRepository users, AccountRepository accounts, LedgerService ledger,
            TransactionService transactionService, PasswordEncoder passwordEncoder, TransactionTemplate transactions,
            Clock clock) {
        this.properties = properties;
        this.users = users;
        this.accounts = accounts;
        this.ledger = ledger;
        this.transactionService = transactionService;
        this.passwordEncoder = passwordEncoder;
        this.transactions = transactions;
        this.clock = clock;
    }

    private record Household(User user, Account checking, Account savings, int monthlySalary, int monthlyRent) {
    }

    private record Merchants(Account landlord, Account grocer, Account utilities, Account restaurant,
            Account transit, Account cinema, Account pharmacy) {
    }

    private record PlannedPosting(Instant at, TransactionType type, Account source, Account destination,
            BigDecimal amount, UUID initiatedBy, TransactionCategory category, String description) {
    }

    @Override
    public void run(ApplicationArguments arguments) {
        if (properties.password() == null || properties.password().isBlank()) {
            throw new IllegalStateException("DEMO_PASSWORD must be set when demo data is enabled");
        }
        if (users.existsByEmail(FIRST_CUSTOMER_EMAIL)) {
            log.info("Demo data already exists");
            return;
        }
        Household[] households = transactions.execute(status -> seedHistory());
        seedRecentActivity(households[0], households[1]);
        log.info("Demo data created");
    }

    private Household[] seedHistory() {
        Instant now = clock.instant();
        LocalDate today = LocalDate.ofInstant(now, ZoneOffset.UTC);
        LocalDate firstMonth = today.withDayOfMonth(1).minusMonths(MONTHS_OF_HISTORY);
        Instant openedAt = firstMonth.atStartOfDay().toInstant(ZoneOffset.UTC);
        String passwordHash = passwordEncoder.encode(properties.password());

        createUser("admin@ledgerflow.test", "Avery Admin", RoleName.ADMIN, passwordHash, openedAt);
        createUser("auditor@ledgerflow.test", "Quinn Auditor", RoleName.AUDITOR, passwordHash, openedAt);
        Household alice = createHousehold(FIRST_CUSTOMER_EMAIL, "Alice Johnson", 5200, 1450, passwordHash, openedAt);
        Household bob = createHousehold("bob@ledgerflow.test", "Bob Martinez", 4300, 1200, passwordHash, openedAt);
        User shopkeeper = createUser("merchants@ledgerflow.test", "Demo Merchants", RoleName.CUSTOMER, passwordHash,
                openedAt);
        Merchants merchants = new Merchants(
                openAccount(shopkeeper, AccountType.CHECKING, "Oakwood Rentals", openedAt),
                openAccount(shopkeeper, AccountType.CHECKING, "Greenfield Grocers", openedAt),
                openAccount(shopkeeper, AccountType.CHECKING, "City Utilities", openedAt),
                openAccount(shopkeeper, AccountType.CHECKING, "Corner Bistro", openedAt),
                openAccount(shopkeeper, AccountType.CHECKING, "Metro Transit", openedAt),
                openAccount(shopkeeper, AccountType.CHECKING, "Lumen Cinema", openedAt),
                openAccount(shopkeeper, AccountType.CHECKING, "Harbor Pharmacy", openedAt));

        Account clearing = accounts.findById(Account.CLEARING_ACCOUNT_ID).orElseThrow();
        List<PlannedPosting> plan = new ArrayList<>();
        for (int monthIndex = 0; monthIndex <= MONTHS_OF_HISTORY; monthIndex++) {
            LocalDate month = firstMonth.plusMonths(monthIndex);
            planMonth(plan, month, alice, merchants, clearing);
            planMonth(plan, month, bob, merchants, clearing);
        }
        Instant historyEnd = now.minus(Duration.ofHours(1));
        plan.stream().filter(posting -> posting.at().isBefore(historyEnd))
                .sorted(Comparator.comparing(PlannedPosting::at))
                .forEach(this::post);
        return new Household[] {alice, bob};
    }

    private void planMonth(List<PlannedPosting> plan, LocalDate month, Household home, Merchants merchants,
            Account clearing) {
        plan.add(new PlannedPosting(at(month, 1, 8), TransactionType.DEPOSIT, clearing, home.checking(),
                money(home.monthlySalary(), 0), home.user().getId(), TransactionCategory.INCOME, "Monthly salary"));
        plan.add(payment(month, 2, home, merchants.landlord(), money(home.monthlyRent(), 0),
                TransactionCategory.RENT, "Rent"));
        plan.add(payment(month, 3, home, home.savings(), money(400, 200), TransactionCategory.SAVINGS,
                "Monthly savings"));
        plan.add(payment(month, 6, home, merchants.utilities(), money(110, 60), TransactionCategory.UTILITIES,
                "Electricity and water"));
        for (int day = 4; day <= 28; day += 6) {
            plan.add(payment(month, day, home, merchants.grocer(), money(60, 80), TransactionCategory.GROCERIES,
                    "Groceries"));
        }
        for (int day = 7; day <= 28; day += 7) {
            plan.add(payment(month, day, home, merchants.restaurant(), money(22, 55), TransactionCategory.DINING,
                    "Dinner"));
            plan.add(payment(month, day - 2, home, merchants.transit(), money(15, 20), TransactionCategory.TRANSPORT,
                    "Transit pass top-up"));
        }
        plan.add(payment(month, 16, home, merchants.cinema(), money(18, 30), TransactionCategory.ENTERTAINMENT,
                "Cinema tickets"));
        plan.add(payment(month, 20, home, merchants.pharmacy(), money(12, 45), TransactionCategory.HEALTH,
                "Pharmacy"));
        plan.add(new PlannedPosting(at(month, 12, 15), TransactionType.WITHDRAWAL, home.checking(), clearing,
                money(80, 0), home.user().getId(), TransactionCategory.CASH, "Cash withdrawal"));
    }

    private PlannedPosting payment(LocalDate month, int day, Household home, Account payee, BigDecimal amount,
            TransactionCategory category, String description) {
        return new PlannedPosting(at(month, day, 10 + random.nextInt(10)), TransactionType.TRANSFER, home.checking(),
                payee, amount, home.user().getId(), category, description);
    }

    private void post(PlannedPosting posting) {
        ledger.post(new PostingDraft(posting.type(), posting.amount(), posting.initiatedBy(), posting.category(),
                posting.description(), null, CorrelationId.current(), posting.at()), posting.source(),
                posting.destination());
    }

    /** Uses the public service, so the demo also contains real events, notifications, rejections and flags. */
    private void seedRecentActivity(Household alice, Household bob) {
        UUID aliceId = alice.user().getId();
        transactionService.deposit(aliceId, key(), alice.checking().getId(), new BigDecimal("6000.00"),
                "Bonus payment");
        transactionService.transfer(aliceId, key(), alice.checking().getId(), bob.checking().getAccountNumber(),
                new BigDecimal("125.00"), TransactionCategory.OTHER, "Concert tickets");
        for (int index = 0; index < RAPID_TRANSFERS; index++) {
            transactionService.transfer(bob.user().getId(), key(), bob.checking().getId(),
                    alice.checking().getAccountNumber(), new BigDecimal("5.00"), TransactionCategory.DINING,
                    "Coffee share");
        }
        transactionService.transfer(bob.user().getId(), key(), bob.checking().getId(),
                alice.checking().getAccountNumber(), new BigDecimal("12000.00"), TransactionCategory.OTHER,
                "Above the single-transfer limit");
    }

    private Household createHousehold(String email, String name, int salary, int rent, String passwordHash,
            Instant now) {
        User user = createUser(email, name, RoleName.CUSTOMER, passwordHash, now);
        return new Household(user, openAccount(user, AccountType.CHECKING, "Everyday checking", now),
                openAccount(user, AccountType.SAVINGS, "Rainy day savings", now), salary, rent);
    }

    private User createUser(String email, String name, RoleName role, String passwordHash, Instant now) {
        return users.saveAndFlush(new User(email, passwordHash, name, null, Set.of(role), now));
    }

    private Account openAccount(User owner, AccountType type, String nickname, Instant now) {
        return accounts.saveAndFlush(new Account(owner.getId(), Long.toString(accounts.nextAccountNumber()), type,
                nickname, now));
    }

    private Instant at(LocalDate month, int day, int hour) {
        return month.withDayOfMonth(day).atTime(hour, random.nextInt(60)).toInstant(ZoneOffset.UTC);
    }

    private BigDecimal money(int baseDollars, int variationDollars) {
        int cents = variationDollars == 0 ? 0 : random.nextInt(variationDollars * 100);
        return BigDecimal.valueOf(baseDollars * 100L + cents, 2);
    }

    private static String key() {
        return UUID.randomUUID().toString();
    }
}
