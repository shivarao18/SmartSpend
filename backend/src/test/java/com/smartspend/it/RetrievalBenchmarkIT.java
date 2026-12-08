package com.smartspend.it;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.smartspend.ledger.ChunkRepository;
import com.smartspend.ledger.IngestService;
import com.smartspend.ledger.LedgerModels.Chunk;
import com.smartspend.ledger.LedgerModels.RetrievedChunk;
import com.smartspend.ledger.SyntheticLedgerGenerator;
import com.smartspend.ledger.TransactionRepository;
import com.smartspend.rag.RetrievalService;
import com.smartspend.rag.RetrievalStage;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.Month;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Labeled retrieval eval. Relevance is decided from chunk metadata, never from the ranking
 * the embedder happened to produce. The query list is fixed before the run.
 */
@Tag("benchmark")
class RetrievalBenchmarkIT extends AbstractIntegrationTest {

    private static final int K = 5;
    private static final List<String> SPEND_CATEGORIES = List.of(
            "Dining", "Groceries", "Transport", "Rent", "Utilities",
            "Shopping", "Entertainment", "Healthcare", "Travel", "Subscriptions");
    private static final List<Month> PRIMARY_MONTHS = List.of(Month.MARCH, Month.APRIL, Month.JULY, Month.NOVEMBER);
    private static final List<Month> BACKUP_MONTHS = List.of(
            Month.JANUARY, Month.FEBRUARY, Month.MAY, Month.JUNE, Month.AUGUST, Month.SEPTEMBER, Month.OCTOBER, Month.DECEMBER);

    @Autowired IngestService ingest;
    @Autowired SyntheticLedgerGenerator generator;
    @Autowired RetrievalService retrieval;
    @Autowired ChunkRepository chunks;
    @Autowired TransactionRepository transactions;
    @Autowired ObjectMapper objectMapper;

    private static final List<String> FROZEN_HARD_QUERIES = List.of(
            "brunch and dinner out in March 2025",
            "rides to work and back in January 2025",
            "apartment lease payment in February 2025",
            "the bill for keeping the lights on in July 2025",
            "copay after my annual physical in January 2025",
            "boarding passes and checked bags in March 2025",
            "produce and pantry restock in August 2025",
            "late-night online carts in November 2025",
            "weekend show tickets in June 2025",
            "apps I pay for every month in September 2025");

    @Test
    void evaluateRetrieval() throws Exception {
        ingest.importDrafts(generator.generate(12), true);
        List<Chunk> all = chunks.findAll();
        List<QueryCase> queries = buildQueries(all, transactions.distinctMerchants());
        List<String> hard = queries.stream().filter(query -> "hard".equals(query.slice())).map(QueryCase::text).toList();
        if (!hard.equals(FROZEN_HARD_QUERIES)) {
            throw new AssertionError("Hard paraphrases changed: " + hard);
        }
        Map<String, Object> stages = new LinkedHashMap<>();
        List<Map<String, Object>> rerankRows = List.of();
        for (RetrievalStage stage : List.of(RetrievalStage.VECTOR, RetrievalStage.HYBRID, RetrievalStage.RERANK)) {
            for (int i = 0; i < 5; i++) {
                retrieval.search(queries.get(0).text(), K, stage);
            }
            StageScore score = score(queries, all, stage);
            stages.put(stage.name().toLowerCase(Locale.ROOT), score.toMap());
            if (stage == RetrievalStage.RERANK) {
                rerankRows = score.rows;
            }
            System.out.println("ABLATION " + stage + " " + score.toMap());
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("k", K);
        summary.put("embedder", "hashing-semantic-384");
        summary.put("reranker", retrieval.rerankerName());
        summary.put("candidateLimit", RetrievalService.CANDIDATE_LIMIT);
        summary.put("rrfK", com.smartspend.rag.ReciprocalRankFusion.K);
        summary.put("queriesAuthored", queries.size());
        summary.put("stages", stages);
        summary.put("accuracyDefinition", "Hit@5: share of queries whose top 5 chunks include at least one metadata-relevant chunk");
        Map<String, Object> document = new LinkedHashMap<>();
        document.put("summary", summary);
        document.put("queries", rerankRows);
        Path out = Path.of(System.getProperty("benchmark.out", "../benchmarks/retrieval/results.json")).toAbsolutePath();
        objectMapper.copy().enable(SerializationFeature.INDENT_OUTPUT).writeValue(out.toFile(), document);
        Path golden = out.resolveSibling("golden-set.json");
        objectMapper.copy().enable(SerializationFeature.INDENT_OUTPUT).writeValue(golden.toFile(),
                queries.stream().map(QueryCase::toMap).toList());
        Object scored = ((Map<?, ?>) stages.get("vector")).get("queries");
        if (!(scored instanceof Number number) || number.intValue() < 90) {
            throw new AssertionError("Expected at least 90 scored queries but got " + scored);
        }
    }

    private StageScore score(List<QueryCase> queries, List<Chunk> all, RetrievalStage stage) {
        StageScore score = new StageScore();
        for (QueryCase query : queries) {
            long started = System.nanoTime();
            List<RetrievedChunk> retrieved = retrieval.search(query.text(), K, stage);
            long elapsed = System.nanoTime() - started;
            List<String> relevant = relevantIds(all, query);
            if (relevant.isEmpty()) {
                continue;
            }
            int rank = firstRank(retrieved, relevant);
            boolean hitAt1 = !retrieved.isEmpty() && relevant.contains(retrieved.get(0).id().toString());
            boolean hitAtK = rank > 0;
            long intersection = retrieved.stream().filter(hit -> relevant.contains(hit.id().toString())).count();
            double recall = intersection / (double) relevant.size();
            double rr = rank == 0 ? 0 : 1.0 / rank;
            score.add(query, hitAt1, hitAtK, recall, rr, elapsed, retrieved);
        }
        return score;
    }

    private static List<QueryCase> buildQueries(List<Chunk> chunks, List<String> merchants) {
        List<QueryCase> queries = new ArrayList<>();
        int id = 1;
        for (String category : SPEND_CATEGORIES) {
            for (Month month : PRIMARY_MONTHS) {
                queries.add(categoryMonth(id++, "category", category, month));
            }
        }
        queries.addAll(List.of(
                synonym(id++, "restaurants", "Dining", Month.MARCH),
                synonym(id++, "coffee", "Dining", Month.APRIL),
                synonym(id++, "eating out", "Dining", Month.JUNE),
                synonym(id++, "groceries", "Groceries", Month.FEBRUARY),
                synonym(id++, "supermarket", "Groceries", Month.AUGUST),
                synonym(id++, "uber", "Transport", Month.MAY),
                synonym(id++, "commute", "Transport", Month.SEPTEMBER),
                synonym(id++, "fuel", "Transport", Month.OCTOBER),
                synonym(id++, "lease", "Rent", Month.JANUARY),
                synonym(id++, "electricity", "Utilities", Month.JULY),
                synonym(id++, "internet", "Utilities", Month.NOVEMBER),
                synonym(id++, "retail", "Shopping", Month.DECEMBER),
                synonym(id++, "movies", "Entertainment", Month.MARCH),
                synonym(id++, "pharmacy", "Healthcare", Month.APRIL),
                synonym(id++, "doctor", "Healthcare", Month.JANUARY),
                synonym(id++, "flight", "Travel", Month.MARCH),
                synonym(id++, "hotel", "Travel", Month.JULY),
                synonym(id++, "membership", "Subscriptions", Month.MAY),
                synonym(id++, "paycheck", "Income", Month.FEBRUARY),
                synonym(id++, "salary", "Income", Month.JUNE)));
        id = queries.size() + 1;
        List<String> picked = pickMerchants(merchants, 20);
        for (String merchant : picked) {
            queries.add(new QueryCase("q" + id++, "merchant", "charges from " + merchant + " in 2025",
                    null, null, null, merchant));
        }
        queries.addAll(List.of(
                hard(id++, "brunch and dinner out in March 2025", "Dining", Month.MARCH),
                hard(id++, "rides to work and back in January 2025", "Transport", Month.JANUARY),
                hard(id++, "apartment lease payment in February 2025", "Rent", Month.FEBRUARY),
                hard(id++, "the bill for keeping the lights on in July 2025", "Utilities", Month.JULY),
                hard(id++, "copay after my annual physical in January 2025", "Healthcare", Month.JANUARY),
                hard(id++, "boarding passes and checked bags in March 2025", "Travel", Month.MARCH),
                hard(id++, "produce and pantry restock in August 2025", "Groceries", Month.AUGUST),
                hard(id++, "late-night online carts in November 2025", "Shopping", Month.NOVEMBER),
                hard(id++, "weekend show tickets in June 2025", "Entertainment", Month.JUNE),
                hard(id++, "apps I pay for every month in September 2025", "Subscriptions", Month.SEPTEMBER)));
        id = queries.size() + 1;
        for (Month month : List.of(Month.JANUARY, Month.FEBRUARY, Month.MARCH, Month.APRIL, Month.MAY,
                Month.JUNE, Month.JULY, Month.AUGUST, Month.SEPTEMBER, Month.OCTOBER)) {
            String label = month.getDisplayName(TextStyle.FULL, Locale.US);
            queries.add(new QueryCase("q" + id++, "income", "paycheck deposits in " + label + " 2025",
                    "Income", monthStart(month), monthEnd(month), null));
        }
        List<QueryCase> scored = new ArrayList<>();
        for (QueryCase query : queries) {
            if (!relevantIds(chunks, query).isEmpty()) {
                scored.add(query);
            }
        }
        if (scored.size() < 100) {
            int next = queries.size() + 1;
            for (String category : SPEND_CATEGORIES) {
                for (Month month : BACKUP_MONTHS) {
                    QueryCase extra = categoryMonth(next, "category", category, month);
                    if (!relevantIds(chunks, extra).isEmpty()) {
                        scored.add(extra);
                        next++;
                    }
                    if (scored.size() >= 100) {
                        return List.copyOf(scored.subList(0, 100));
                    }
                }
            }
        }
        return List.copyOf(scored.size() > 100 ? scored.subList(0, 100) : scored);
    }

    private static QueryCase categoryMonth(int id, String slice, String category, Month month) {
        String label = month.getDisplayName(TextStyle.FULL, Locale.US);
        return new QueryCase("q" + id, slice,
                "how much did I spend on " + category.toLowerCase(Locale.ROOT) + " in " + label + " 2025",
                category, monthStart(month), monthEnd(month), null);
    }

    private static QueryCase synonym(int id, String phrase, String category, Month month) {
        String label = month.getDisplayName(TextStyle.FULL, Locale.US);
        return new QueryCase("q" + id, "synonym", phrase + " spending in " + label + " 2025",
                category, monthStart(month), monthEnd(month), null);
    }

    private static QueryCase hard(int id, String text, String category, Month month) {
        return new QueryCase("q" + id, "hard", text, category, monthStart(month), monthEnd(month), null);
    }

    private static List<String> pickMerchants(List<String> merchants, int count) {
        List<String> picked = new ArrayList<>();
        if (merchants.isEmpty()) {
            return picked;
        }
        int n = merchants.size();
        for (int i = 0; i < count; i++) {
            String merchant = merchants.get((i * n) / count);
            if (!picked.contains(merchant)) {
                picked.add(merchant);
            }
        }
        for (String merchant : merchants) {
            if (picked.size() >= count) {
                break;
            }
            if (!picked.contains(merchant)) {
                picked.add(merchant);
            }
        }
        return picked;
    }

    private static List<String> relevantIds(List<Chunk> chunks, QueryCase query) {
        return chunks.stream()
                .filter(chunk -> overlaps(chunk, query.start(), query.end()))
                .filter(chunk -> query.merchant() == null
                        ? query.category().equals(chunk.category())
                        : chunk.merchants().stream().anyMatch(name -> name.equalsIgnoreCase(query.merchant())))
                .map(chunk -> chunk.id().toString())
                .toList();
    }

    private static boolean overlaps(Chunk chunk, LocalDate start, LocalDate end) {
        if (start == null || end == null) {
            return true;
        }
        return !chunk.periodEnd().isBefore(start) && !chunk.periodStart().isAfter(end);
    }

    private static int firstRank(List<RetrievedChunk> retrieved, List<String> relevant) {
        for (int i = 0; i < retrieved.size(); i++) {
            if (relevant.contains(retrieved.get(i).id().toString())) {
                return i + 1;
            }
        }
        return 0;
    }

    private static LocalDate monthStart(Month month) {
        return YearMonth.of(2025, month).atDay(1);
    }

    private static LocalDate monthEnd(Month month) {
        return YearMonth.of(2025, month).atEndOfMonth();
    }

    private static double round(double value) {
        return Math.round(value * 10000.0) / 10000.0;
    }

    private record QueryCase(String id, String slice, String text, String category, LocalDate start, LocalDate end, String merchant) {
        Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("id", id);
            map.put("slice", slice);
            map.put("query", text);
            map.put("category", category);
            map.put("start", start == null ? null : start.toString());
            map.put("end", end == null ? null : end.toString());
            map.put("merchant", merchant);
            return map;
        }
    }

    private static final class StageScore {
        final Accumulator overall = new Accumulator();
        final Accumulator hard = new Accumulator();
        final List<Long> nanos = new ArrayList<>();
        final List<Map<String, Object>> rows = new ArrayList<>();

        void add(QueryCase query, boolean hitAt1, boolean hitAtK, double recall, double rr, long elapsed,
                 List<RetrievedChunk> retrieved) {
            overall.add(hitAt1, hitAtK, recall, rr);
            if ("hard".equals(query.slice())) {
                hard.add(hitAt1, hitAtK, recall, rr);
            }
            nanos.add(elapsed);
            rows.add(Map.of(
                    "id", query.id(),
                    "slice", query.slice(),
                    "query", query.text(),
                    "hitAt1", hitAt1,
                    "hitAt5", hitAtK,
                    "recallAt5", round(recall),
                    "reciprocalRank", round(rr),
                    "topCategory", retrieved.isEmpty() || retrieved.get(0).category() == null ? "" : retrieved.get(0).category()));
        }

        Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("queries", overall.n);
            map.put("hitAt1", round(overall.hit1Rate()));
            map.put("hitAt5", round(overall.hit5Rate()));
            map.put("recallAt5", round(overall.recall()));
            map.put("mrr", round(overall.mrr()));
            map.put("hardQueries", hard.n);
            map.put("hardHitAt1", round(hard.hit1Rate()));
            map.put("hardHitAt5", round(hard.hit5Rate()));
            map.put("hardRecallAt5", round(hard.recall()));
            map.put("hardMrr", round(hard.mrr()));
            map.put("p95Ms", round(percentile(nanos, 0.95) / 1_000_000.0));
            map.put("medianMs", round(percentile(nanos, 0.50) / 1_000_000.0));
            return map;
        }

        private static double percentile(List<Long> samples, double quantile) {
            if (samples.isEmpty()) {
                return 0;
            }
            List<Long> sorted = new ArrayList<>(samples);
            Collections.sort(sorted);
            int index = (int) Math.ceil(quantile * sorted.size()) - 1;
            return sorted.get(Math.max(0, Math.min(index, sorted.size() - 1)));
        }
    }

    private static final class Accumulator {
        int n;
        int hit1;
        int hit5;
        double recallSum;
        double rrSum;

        void add(boolean hitAt1, boolean hitAtK, double recall, double rr) {
            n++;
            if (hitAt1) {
                hit1++;
            }
            if (hitAtK) {
                hit5++;
            }
            recallSum += recall;
            rrSum += rr;
        }

        double hit1Rate() {
            return n == 0 ? 0 : hit1 / (double) n;
        }

        double hit5Rate() {
            return n == 0 ? 0 : hit5 / (double) n;
        }

        double recall() {
            return n == 0 ? 0 : recallSum / n;
        }

        double mrr() {
            return n == 0 ? 0 : rrSum / n;
        }

        Map<String, Object> toMap() {
            return Map.of(
                    "queries", n,
                    "hitAt1", round(hit1Rate()),
                    "hitAt5", round(hit5Rate()),
                    "recallAt5", round(recall()),
                    "mrr", round(mrr()));
        }
    }
}
