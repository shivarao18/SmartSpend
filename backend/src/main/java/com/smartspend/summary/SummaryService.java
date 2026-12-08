package com.smartspend.summary;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartspend.config.SmartSpendProperties;
import com.smartspend.ledger.LedgerModels.Summary;
import com.smartspend.ledger.Money;
import com.smartspend.ledger.TransactionRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

@Service
public class SummaryService {

    public static final String PREFIX = "smartspend:summary:v1:";

    private static final Logger log = LoggerFactory.getLogger(SummaryService.class);

    private final TransactionRepository transactions;
    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final SmartSpendProperties properties;

    public SummaryService(TransactionRepository transactions, StringRedisTemplate redis, ObjectMapper objectMapper,
                          SmartSpendProperties properties) {
        this.transactions = transactions;
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    public SummaryResponse get(LocalDate from, LocalDate to, boolean bypass) {
        String key = key(from, to);
        if (!bypass) {
            try {
                String cached = redis.opsForValue().get(key);
                if (cached != null) {
                    return new SummaryResponse(objectMapper.readValue(cached, Summary.class), "HIT");
                }
            } catch (Exception ex) {
                log.warn("Redis summary read failed: {}", ex.getMessage());
            }
        }
        Summary summary = compute(from, to);
        if (!bypass) {
            store(key, summary);
        }
        return new SummaryResponse(summary, bypass ? "BYPASS" : "MISS");
    }

    /**
     * Write-through: after the ledger changes, recompute the summary keys a dashboard will read
     * and store them with the configured TTL (5 minutes by default).
     */
    public void writeThroughAll() {
        transactions.bounds().ifPresent(bounds -> {
            store(key(bounds[0], bounds[1]), compute(bounds[0], bounds[1]));
            YearMonth start = YearMonth.from(bounds[0]);
            YearMonth end = YearMonth.from(bounds[1]);
            for (YearMonth month = start; !month.isAfter(end); month = month.plusMonths(1)) {
                LocalDate from = month.atDay(1);
                LocalDate to = month.atEndOfMonth();
                store(key(from, to), compute(from, to));
            }
        });
    }

    public Summary compute(LocalDate from, LocalDate to) {
        var totals = transactions.totals(from, to, null, null);
        BigDecimal net = Money.scale(totals.income().subtract(totals.spend()));
        return new Summary(
                from,
                to,
                totals.spend(),
                totals.income(),
                net,
                totals.count(),
                transactions.byCategory(from, to),
                transactions.byMonth(from, to),
                transactions.topMerchants(from, to, null, 8),
                transactions.largestExpenses(from, to, null, null, 5));
    }

    public static String key(LocalDate from, LocalDate to) {
        return PREFIX + from + ":" + to;
    }

    private void store(String key, Summary summary) {
        try {
            redis.opsForValue().set(key, objectMapper.writeValueAsString(summary), properties.getCache().getSummaryTtl());
        } catch (Exception ex) {
            log.warn("Redis summary write failed: {}", ex.getMessage());
        }
    }

    public record SummaryResponse(Summary summary, String cacheStatus) {
    }
}
