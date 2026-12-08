package com.smartspend.ledger;

import com.smartspend.ai.LlmGateway;
import com.smartspend.ai.TextEmbedder;
import com.smartspend.ledger.LedgerModels.Chunk;
import com.smartspend.ledger.LedgerModels.DraftTransaction;
import com.smartspend.ledger.LedgerModels.ImportReport;
import com.smartspend.ledger.LedgerModels.Transaction;
import com.smartspend.pii.PiiRedactor;
import com.smartspend.pii.RedactionResult;
import com.smartspend.summary.SummaryService;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class IngestService {

    private final TransactionRepository transactions;
    private final ChunkRepository chunks;
    private final ChatRepository chats;
    private final SemanticChunker chunker;
    private final LlmGateway gateway;
    private final PiiRedactor redactor;
    private final SummaryService summaries;
    private final TransactionTemplate tx;
    private final Object lock = new Object();

    public IngestService(TransactionRepository transactions, ChunkRepository chunks, ChatRepository chats,
                         SemanticChunker chunker, LlmGateway gateway, PiiRedactor redactor,
                         SummaryService summaries, PlatformTransactionManager transactionManager) {
        this.transactions = transactions;
        this.chunks = chunks;
        this.chats = chats;
        this.chunker = chunker;
        this.gateway = gateway;
        this.redactor = redactor;
        this.summaries = summaries;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public ImportReport importDrafts(List<DraftTransaction> drafts, boolean replace) {
        synchronized (lock) {
            Prepared prepared = prepare(drafts);
            ImportReport report = tx.execute(status -> write(prepared, replace));
            summaries.writeThroughAll();
            return report;
        }
    }

    private Prepared prepare(List<DraftTransaction> drafts) {
        UUID batchId = UUID.randomUUID();
        List<Transaction> cleaned = new ArrayList<>(drafts.size());
        int redactions = 0;
        for (DraftTransaction draft : drafts) {
            RedactionResult description = redactor.redact(draft.description());
            RedactionResult merchant = redactor.redact(draft.merchant());
            redactions += description.total() + merchant.total();
            String last4 = draft.accountLast4();
            if (draft.rawAccountNumber() != null && !draft.rawAccountNumber().isBlank()) {
                RedactionResult account = redactor.redact(draft.rawAccountNumber());
                redactions += Math.max(1, account.total());
                String digits = draft.rawAccountNumber().replaceAll("\\D", "");
                if (digits.length() >= 4) {
                    last4 = digits.substring(digits.length() - 4);
                }
            }
            cleaned.add(new Transaction(
                    UUID.randomUUID(),
                    draft.postedAt(),
                    merchant.text(),
                    draft.category(),
                    draft.amount(),
                    description.text(),
                    draft.accountName(),
                    last4));
        }
        return new Prepared(batchId, cleaned, redactions);
    }

    private ImportReport write(Prepared prepared, boolean replace) {
        if (replace) {
            chats.deleteAll();
            chunks.deleteAll();
            transactions.deleteAll();
        }
        if (!prepared.transactions().isEmpty()) {
            transactions.insertBatch(prepared.transactions(), prepared.batchId());
        }
        List<Transaction> all = transactions.findAll();
        TextEmbedder embedder = new TextEmbedder() {
            @Override
            public int dimensions() {
                return com.smartspend.ai.HashingSemanticEmbedder.DIMENSIONS;
            }

            @Override
            public float[] embed(String text) {
                return gateway.embed(text);
            }

            @Override
            public List<float[]> embedAll(List<String> texts) {
                return gateway.embedAll(texts);
            }
        };
        List<Chunk> built = chunker.chunk(all, embedder);
        chunks.deleteAll();
        chunks.insertAll(built);
        return new ImportReport(prepared.transactions().size(), built.size(), prepared.redactions(), prepared.batchId());
    }

    public LocalDate[] requireBounds() {
        return transactions.bounds().orElseThrow(() -> new IllegalArgumentException("The ledger is empty"));
    }

    private record Prepared(UUID batchId, List<Transaction> transactions, int redactions) {
    }
}
