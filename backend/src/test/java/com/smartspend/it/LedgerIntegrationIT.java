package com.smartspend.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.smartspend.agent.FinanceAgent;
import com.smartspend.agent.OfflineFinanceAgent;
import com.smartspend.ledger.ChunkRepository;
import com.smartspend.ledger.IngestService;
import com.smartspend.ledger.LedgerModels.ImportReport;
import com.smartspend.ledger.LedgerModels.Transaction;
import com.smartspend.ledger.SyntheticLedgerGenerator;
import com.smartspend.ledger.TransactionRepository;
import com.smartspend.pii.PiiRedactor;
import com.smartspend.rag.RetrievalService;
import com.smartspend.summary.SummaryService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;

class LedgerIntegrationIT extends AbstractIntegrationTest {

    @Autowired
    IngestService ingest;

    @Autowired
    SyntheticLedgerGenerator generator;

    @Autowired
    TransactionRepository transactions;

    @Autowired
    RetrievalService retrieval;

    @Autowired
    ChunkRepository chunks;

    @Autowired
    FinanceAgent agent;

    @Autowired
    SummaryService summaries;

    @Autowired
    StringRedisTemplate redis;

    @BeforeEach
    void seed() {
        ingest.importDrafts(generator.generate(4), true);
    }

    @Test
    void offlineAgentMatchesSqlForMarchVersusAprilDining() {
        assertThat(agent).isInstanceOf(OfflineFinanceAgent.class);
        var reply = agent.answer("how much did I spend on dining in March vs April?");
        var march = transactions.totals(LocalDate.of(2025, 3, 1), LocalDate.of(2025, 3, 31), "Dining", null);
        var april = transactions.totals(LocalDate.of(2025, 4, 1), LocalDate.of(2025, 4, 30), "Dining", null);
        assertThat(reply.figures().amountA()).isEqualByComparingTo(march.spend());
        assertThat(reply.figures().amountB()).isEqualByComparingTo(april.spend());
        assertThat(reply.answer()).contains("Dining");
        assertThat(reply.toolsUsed()).contains("compareSpending");
        assertThat(reply.citations()).isNotEmpty();
        assertThat(march.spend()).isGreaterThan(BigDecimal.ZERO);
    }

    @Test
    void fullTextSearchFindsAMerchantTerm() {
        var hits = chunks.fullText("chipotle", 5);
        assertThat(hits).isNotEmpty();
        assertThat(hits.get(0).text().toLowerCase()).contains("chipotle");
        assertThat(hits.get(0).merchants()).contains("Chipotle");
    }

    @Test
    void retrievalFindsDiningChunksForAMarchQuery() {
        var hits = retrieval.search("restaurants and coffee in March 2025", 5);
        assertThat(hits).isNotEmpty();
        assertThat(hits.get(0).category()).isEqualTo("Dining");
        assertThat(hits.get(0).periodStart().getMonthValue()).isEqualTo(3);
    }

    @Test
    void csvImportRedactsCardNumbersBeforeStorage() {
        String csv = """
                date,merchant,category,amount,description,account_number
                2025-06-01,Chipotle,Dining,-12.00,team card 4111111111111111,4111111111111111
                """;
        ImportReport report = ingest.importDrafts(new com.smartspend.ledger.CsvImporter().parse(csv), true);
        assertThat(report.redactions()).isGreaterThan(0);
        assertThat(transactions.findAll()).allSatisfy(tx -> {
            assertThat(tx.description()).doesNotContain("4111111111111111");
            assertThat(tx.description()).contains(PiiRedactor.CARD_TOKEN);
            assertThat(tx.accountLast4()).isEqualTo("1111");
        });
    }

    @Test
    void summaryCacheIsWriteThroughWithAFiveMinuteTtl() {
        LocalDate from = LocalDate.of(2025, 1, 1);
        LocalDate to = LocalDate.of(2025, 4, 30);
        String key = SummaryService.key(from, to);
        assertThat(redis.opsForValue().get(key)).isNotNull();
        var hit = summaries.get(from, to, false);
        assertThat(hit.cacheStatus()).isEqualTo("HIT");
        Long ttl = redis.getExpire(key, TimeUnit.SECONDS);
        assertThat(ttl).isNotNull().isBetween(240L, 300L);

        redis.delete(key);
        var miss = summaries.get(from, to, false);
        assertThat(miss.cacheStatus()).isEqualTo("MISS");
        var again = summaries.get(from, to, false);
        assertThat(again.cacheStatus()).isEqualTo("HIT");
        assertThat(again.summary().spend()).isEqualByComparingTo(miss.summary().spend());

        var bypass = summaries.get(from, to, true);
        assertThat(bypass.cacheStatus()).isEqualTo("BYPASS");
        assertThat(transactions.findAll()).extracting(Transaction::category).contains("Rent", "Income");
    }
}
