package com.smartspend.ledger;

import com.smartspend.ledger.LedgerModels.CategoryTotal;
import com.smartspend.ledger.LedgerModels.MerchantTotal;
import com.smartspend.ledger.LedgerModels.MonthTotal;
import com.smartspend.ledger.LedgerModels.PeriodTotal;
import com.smartspend.ledger.LedgerModels.Transaction;
import java.math.BigDecimal;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class TransactionRepository {

    private static final RowMapper<Transaction> MAPPER = (rs, row) -> new Transaction(
            rs.getObject("id", UUID.class),
            rs.getDate("posted_at").toLocalDate(),
            rs.getString("merchant"),
            rs.getString("category"),
            rs.getBigDecimal("amount"),
            rs.getString("description"),
            rs.getString("account_name"),
            rs.getString("account_last4"));

    private final JdbcTemplate jdbc;

    public TransactionRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public int count() {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM transactions", Integer.class);
        return count == null ? 0 : count;
    }

    public void deleteAll() {
        jdbc.update("DELETE FROM transactions");
    }

    public void insertBatch(List<Transaction> transactions, UUID batchId) {
        jdbc.batchUpdate("""
                INSERT INTO transactions
                    (id, posted_at, merchant, category, amount, description, account_name, account_last4, import_batch)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, transactions, 500, (PreparedStatement ps, Transaction tx) -> bind(ps, tx, batchId));
    }

    private static void bind(PreparedStatement ps, Transaction tx, UUID batchId) throws SQLException {
        ps.setObject(1, tx.id());
        ps.setDate(2, Date.valueOf(tx.postedAt()));
        ps.setString(3, tx.merchant());
        ps.setString(4, tx.category());
        ps.setBigDecimal(5, tx.amount());
        ps.setString(6, tx.description());
        ps.setString(7, tx.accountName());
        ps.setString(8, tx.accountLast4());
        ps.setObject(9, batchId);
    }

    public List<Transaction> findAll() {
        return jdbc.query("SELECT * FROM transactions ORDER BY posted_at, id", MAPPER);
    }

    public Optional<LocalDate[]> bounds() {
        return jdbc.query("""
                SELECT MIN(posted_at) AS min_date, MAX(posted_at) AS max_date FROM transactions
                """, rs -> {
            if (!rs.next() || rs.getDate("min_date") == null) {
                return Optional.empty();
            }
            return Optional.of(new LocalDate[]{rs.getDate("min_date").toLocalDate(), rs.getDate("max_date").toLocalDate()});
        });
    }

    public List<Transaction> recent(int limit) {
        return jdbc.query("SELECT * FROM transactions ORDER BY posted_at DESC, id DESC LIMIT ?", MAPPER, limit);
    }

    public List<String> distinctMerchants() {
        return jdbc.queryForList("SELECT DISTINCT merchant FROM transactions ORDER BY merchant", String.class);
    }

    public Page search(String category, String query, LocalDate from, LocalDate to, int page, int size) {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if (category != null && !category.isBlank()) {
            where.append(" AND category = ?");
            args.add(category);
        }
        if (from != null) {
            where.append(" AND posted_at >= ?");
            args.add(Date.valueOf(from));
        }
        if (to != null) {
            where.append(" AND posted_at <= ?");
            args.add(Date.valueOf(to));
        }
        if (query != null && !query.isBlank()) {
            String like = "%" + query.replace("%", "").replace("_", "") + "%";
            where.append(" AND (merchant ILIKE ? OR description ILIKE ? OR category ILIKE ?)");
            args.add(like);
            args.add(like);
            args.add(like);
        }
        Integer total = jdbc.queryForObject("SELECT COUNT(*) FROM transactions" + where, Integer.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(size);
        pageArgs.add(page * size);
        List<Transaction> items = jdbc.query(
                "SELECT * FROM transactions" + where + " ORDER BY posted_at DESC, id DESC LIMIT ? OFFSET ?",
                MAPPER,
                pageArgs.toArray());
        return new Page(items, total == null ? 0 : total, page, size);
    }

    public PeriodTotal totals(LocalDate from, LocalDate to, String category, String merchant) {
        StringBuilder sql = new StringBuilder("""
                SELECT COALESCE(SUM(CASE WHEN amount < 0 THEN -amount ELSE 0 END), 0) AS spend,
                       COALESCE(SUM(CASE WHEN amount > 0 THEN amount ELSE 0 END), 0) AS income,
                       COUNT(*) AS n
                FROM transactions
                WHERE posted_at >= ? AND posted_at <= ?
                """);
        List<Object> args = new ArrayList<>();
        args.add(Date.valueOf(from));
        args.add(Date.valueOf(to));
        if (category != null && !category.isBlank()) {
            sql.append(" AND category = ?");
            args.add(category);
        }
        if (merchant != null && !merchant.isBlank()) {
            sql.append(" AND merchant ILIKE ?");
            args.add(merchant);
        }
        return jdbc.queryForObject(sql.toString(), (rs, row) -> new PeriodTotal(
                from,
                to,
                blankToNull(category),
                blankToNull(merchant),
                Money.scale(rs.getBigDecimal("spend")),
                Money.scale(rs.getBigDecimal("income")),
                rs.getInt("n")), args.toArray());
    }

    public List<CategoryTotal> byCategory(LocalDate from, LocalDate to) {
        return jdbc.query("""
                SELECT category,
                       COALESCE(SUM(CASE WHEN amount < 0 THEN -amount ELSE 0 END), 0) AS spend,
                       COALESCE(SUM(CASE WHEN amount > 0 THEN amount ELSE 0 END), 0) AS income,
                       COUNT(*) AS n
                FROM transactions
                WHERE posted_at >= ? AND posted_at <= ?
                GROUP BY category
                ORDER BY spend DESC, category
                """, (rs, row) -> new CategoryTotal(
                rs.getString("category"),
                Money.scale(rs.getBigDecimal("spend")),
                Money.scale(rs.getBigDecimal("income")),
                rs.getInt("n")), Date.valueOf(from), Date.valueOf(to));
    }

    public List<MonthTotal> byMonth(LocalDate from, LocalDate to) {
        List<MonthTotal> rows = jdbc.query("""
                SELECT to_char(posted_at, 'YYYY-MM') AS month,
                       COALESCE(SUM(CASE WHEN amount < 0 THEN -amount ELSE 0 END), 0) AS spend,
                       COALESCE(SUM(CASE WHEN amount > 0 THEN amount ELSE 0 END), 0) AS income
                FROM transactions
                WHERE posted_at >= ? AND posted_at <= ?
                GROUP BY 1
                ORDER BY 1
                """, (rs, row) -> new MonthTotal(
                rs.getString("month"),
                Money.scale(rs.getBigDecimal("spend")),
                Money.scale(rs.getBigDecimal("income"))), Date.valueOf(from), Date.valueOf(to));
        return fillMonths(from, to, rows);
    }

    public List<MerchantTotal> topMerchants(LocalDate from, LocalDate to, String category, int limit) {
        StringBuilder sql = new StringBuilder("""
                SELECT merchant, category,
                       COALESCE(SUM(CASE WHEN amount < 0 THEN -amount ELSE 0 END), 0) AS spend,
                       COUNT(*) AS n
                FROM transactions
                WHERE posted_at >= ? AND posted_at <= ? AND amount < 0
                """);
        List<Object> args = new ArrayList<>();
        args.add(Date.valueOf(from));
        args.add(Date.valueOf(to));
        if (category != null && !category.isBlank()) {
            sql.append(" AND category = ?");
            args.add(category);
        }
        sql.append(" GROUP BY merchant, category ORDER BY spend DESC, merchant LIMIT ?");
        args.add(limit);
        return jdbc.query(sql.toString(), (rs, row) -> new MerchantTotal(
                rs.getString("merchant"),
                rs.getString("category"),
                Money.scale(rs.getBigDecimal("spend")),
                rs.getInt("n")), args.toArray());
    }

    public List<Transaction> largestExpenses(LocalDate from, LocalDate to, String category, String merchant, int limit) {
        StringBuilder sql = new StringBuilder("""
                SELECT * FROM transactions
                WHERE posted_at >= ? AND posted_at <= ? AND amount < 0
                """);
        List<Object> args = new ArrayList<>();
        args.add(Date.valueOf(from));
        args.add(Date.valueOf(to));
        if (category != null && !category.isBlank()) {
            sql.append(" AND category = ?");
            args.add(category);
        }
        if (merchant != null && !merchant.isBlank()) {
            sql.append(" AND merchant ILIKE ?");
            args.add(merchant);
        }
        sql.append(" ORDER BY amount ASC, posted_at DESC LIMIT ?");
        args.add(limit);
        return jdbc.query(sql.toString(), MAPPER, args.toArray());
    }

    public List<Transaction> findByIds(List<UUID> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        String placeholders = String.join(",", ids.stream().map(id -> "?").toList());
        return jdbc.query(
                "SELECT * FROM transactions WHERE id IN (" + placeholders + ") ORDER BY posted_at, id",
                MAPPER,
                ids.toArray());
    }

    private static List<MonthTotal> fillMonths(LocalDate from, LocalDate to, List<MonthTotal> rows) {
        YearMonth start = YearMonth.from(from);
        YearMonth end = YearMonth.from(to);
        if (start.plusMonths(36).isBefore(end)) {
            return rows;
        }
        List<MonthTotal> filled = new ArrayList<>();
        for (YearMonth month = start; !month.isAfter(end); month = month.plusMonths(1)) {
            String key = month.toString();
            MonthTotal found = rows.stream().filter(row -> row.month().equals(key)).findFirst().orElse(null);
            filled.add(found == null
                    ? new MonthTotal(key, BigDecimal.ZERO.setScale(2), BigDecimal.ZERO.setScale(2))
                    : found);
        }
        return filled;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    public record Page(List<Transaction> items, int total, int page, int size) {
    }
}
