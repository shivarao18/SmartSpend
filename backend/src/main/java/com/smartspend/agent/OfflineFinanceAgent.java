package com.smartspend.agent;

import com.smartspend.agent.AnswerComposer.Composed;
import com.smartspend.agent.QuestionParser.DateRange;
import com.smartspend.agent.QuestionParser.ParsedQuestion;
import com.smartspend.config.SmartSpendProperties;
import com.smartspend.ledger.LedgerModels.RetrievedChunk;
import com.smartspend.ledger.LedgerModels.Transaction;
import com.smartspend.ledger.TransactionRepository;
import com.smartspend.pii.PiiRedactor;
import com.smartspend.pii.RedactionResult;
import com.smartspend.rag.RetrievalService;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class OfflineFinanceAgent implements FinanceAgent {

    private final QuestionParser parser;
    private final SpendTools tools;
    private final RetrievalService retrieval;
    private final TransactionRepository transactions;
    private final PiiRedactor redactor;
    private final SmartSpendProperties properties;

    public OfflineFinanceAgent(QuestionParser parser, SpendTools tools, RetrievalService retrieval,
                               TransactionRepository transactions, PiiRedactor redactor,
                               SmartSpendProperties properties) {
        this.parser = parser;
        this.tools = tools;
        this.retrieval = retrieval;
        this.transactions = transactions;
        this.redactor = redactor;
        this.properties = properties;
    }

    @Override
    public AgentReply answer(String question) {
        RedactionResult redacted = redactor.redact(question);
        ParsedQuestion parsed = parser.parse(redacted.text(), properties.getDataYear(), transactions.distinctMerchants());
        ToolTrace.start();
        try {
            List<RetrievedChunk> chunks = retrieval.search(redacted.text(), 5);
            Composed composed = compose(parsed, chunks);
            List<Transaction> citations = citations(ToolTrace.snapshot(), chunks);
            if (composed.figures() != null && "search".equals(composed.figures().kind()) && citations.isEmpty()) {
                composed = AnswerComposer.search(citations);
            }
            return new AgentReply(composed.answer(), citations, composed.tools(), chunks, composed.figures(), redacted.total());
        } finally {
            ToolTrace.clear();
        }
    }

    private Composed compose(ParsedQuestion parsed, List<RetrievedChunk> chunks) {
        DateRange range = parsed.ranges().isEmpty()
                ? transactions.bounds().map(bounds -> new DateRange(bounds[0], bounds[1])).orElse(null)
                : parsed.ranges().get(0);
        return switch (parsed.kind()) {
            case COMPARE -> {
                DateRange left = parsed.ranges().get(0);
                DateRange right = parsed.ranges().get(1);
                var outcome = tools.compare(left.start(), left.end(), right.start(), right.end(), parsed.category(), parsed.merchant());
                yield AnswerComposer.compare(parsed.category(), parsed.merchant(), outcome.first(), outcome.second());
            }
            case AGGREGATE -> {
                var total = tools.aggregate(range.start(), range.end(), parsed.category(), parsed.merchant());
                yield AnswerComposer.aggregate(parsed.category(), parsed.merchant(), total);
            }
            case TOP_MERCHANTS -> AnswerComposer.merchants(
                    parsed.category(),
                    range,
                    tools.topMerchants(range.start(), range.end(), parsed.category(), 5));
            case TOP_TRANSACTIONS -> AnswerComposer.transactions(
                    parsed.category(),
                    range,
                    tools.topTransactions(range.start(), range.end(), parsed.category(), 5));
            case SEARCH -> {
                if (parsed.category() != null || parsed.merchant() != null) {
                    var total = tools.aggregate(range.start(), range.end(), parsed.category(), parsed.merchant());
                    yield AnswerComposer.aggregate(parsed.category(), parsed.merchant(), total);
                }
                yield AnswerComposer.search(List.of());
            }
        };
    }

    private List<Transaction> citations(List<ToolTrace.Hit> hits, List<RetrievedChunk> chunks) {
        LinkedHashMap<UUID, Transaction> ordered = new LinkedHashMap<>();
        for (ToolTrace.Hit hit : hits) {
            for (Transaction transaction : hit.citations()) {
                ordered.putIfAbsent(transaction.id(), transaction);
            }
        }
        if (ordered.size() < 8) {
            List<UUID> ids = chunks.stream().flatMap(chunk -> chunk.transactionIds().stream()).distinct().limit(40).toList();
            for (Transaction transaction : transactions.findByIds(ids)) {
                ordered.putIfAbsent(transaction.id(), transaction);
                if (ordered.size() >= 8) {
                    break;
                }
            }
        }
        return new ArrayList<>(ordered.values()).stream().limit(8).toList();
    }
}
