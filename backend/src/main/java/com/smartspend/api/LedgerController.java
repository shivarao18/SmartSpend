package com.smartspend.api;

import com.smartspend.agent.AgentReply;
import com.smartspend.agent.FinanceAgent;
import com.smartspend.config.SmartSpendProperties;
import com.smartspend.ledger.ChatRepository;
import com.smartspend.ledger.ChunkRepository;
import com.smartspend.ledger.CsvImporter;
import com.smartspend.ledger.IngestService;
import com.smartspend.ledger.LedgerModels.ImportReport;
import com.smartspend.ledger.LedgerModels.Summary;
import com.smartspend.ledger.LedgerModels.Transaction;
import com.smartspend.ledger.SyntheticLedgerGenerator;
import com.smartspend.ledger.TransactionRepository;
import com.smartspend.pii.PiiRedactor;
import com.smartspend.summary.SummaryService;
import com.smartspend.summary.SummaryService.SummaryResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@Validated
public class LedgerController {

    private final TransactionRepository transactions;
    private final ChunkRepository chunks;
    private final ChatRepository chats;
    private final SummaryService summaries;
    private final IngestService ingest;
    private final CsvImporter csv;
    private final SyntheticLedgerGenerator generator;
    private final FinanceAgent agent;
    private final PiiRedactor redactor;
    private final SmartSpendProperties properties;

    public LedgerController(TransactionRepository transactions, ChunkRepository chunks, ChatRepository chats,
                            SummaryService summaries, IngestService ingest, CsvImporter csv,
                            SyntheticLedgerGenerator generator, FinanceAgent agent, PiiRedactor redactor,
                            SmartSpendProperties properties) {
        this.transactions = transactions;
        this.chunks = chunks;
        this.chats = chats;
        this.summaries = summaries;
        this.ingest = ingest;
        this.csv = csv;
        this.generator = generator;
        this.agent = agent;
        this.redactor = redactor;
        this.properties = properties;
    }

    @GetMapping("/api/health")
    public Map<String, Object> health() {
        return Map.of(
                "status", "ok",
                "aiMode", properties.openaiReady() ? "openai" : "offline",
                "transactions", transactions.count(),
                "chunks", chunks.count());
    }

    @GetMapping("/api/overview")
    public Overview overview() {
        int count = transactions.count();
        if (count == 0) {
            return new Overview(null, "EMPTY", List.of(), 0, chunks.count(), mode());
        }
        LocalDate[] bounds = transactions.bounds().orElseThrow();
        SummaryResponse summary = summaries.get(bounds[0], bounds[1], false);
        return new Overview(summary.summary(), summary.cacheStatus(), transactions.recent(8), count, chunks.count(), mode());
    }

    @GetMapping("/api/summary")
    public ResponseEntity<SummaryResponse> summary(@RequestParam LocalDate from, @RequestParam LocalDate to,
                                                   @RequestParam(defaultValue = "false") boolean bypassCache) {
        if (to.isBefore(from)) {
            throw new IllegalArgumentException("to is before from");
        }
        SummaryResponse response = summaries.get(from, to, bypassCache);
        return ResponseEntity.ok().header("X-Cache", response.cacheStatus()).body(response);
    }

    @GetMapping("/api/transactions")
    public TransactionRepository.Page transactions(@RequestParam(required = false) String category,
                                                   @RequestParam(required = false) String q,
                                                   @RequestParam(required = false) LocalDate from,
                                                   @RequestParam(required = false) LocalDate to,
                                                   @RequestParam(defaultValue = "0") int page,
                                                   @RequestParam(defaultValue = "25") int size) {
        int bounded = Math.min(Math.max(size, 1), 100);
        return transactions.search(category, q, from, to, Math.max(page, 0), bounded);
    }

    @PostMapping("/api/chat")
    public ChatResponse chat(@Valid @RequestBody ChatRequest request) {
        AgentReply reply = agent.answer(request.message());
        UUID conversationId = request.conversationId() == null ? UUID.randomUUID() : request.conversationId();
        String storedQuestion = redactor.redact(request.message()).text();
        chats.insert(UUID.randomUUID(), conversationId, "user", storedQuestion, Map.of());
        chats.insert(UUID.randomUUID(), conversationId, "assistant", reply.answer(), reply);
        return new ChatResponse(conversationId, reply);
    }

    @GetMapping("/api/chat/{conversationId}")
    public List<ChatRepository.StoredMessage> history(@PathVariable UUID conversationId) {
        return chats.find(conversationId);
    }

    @PostMapping(value = "/api/imports/csv", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ImportReport importCsv(@RequestParam("file") MultipartFile file,
                                  @RequestParam(defaultValue = "false") boolean replace) throws java.io.IOException {
        if (file.isEmpty()) {
            throw new IllegalArgumentException("CSV file is empty");
        }
        String text = new String(file.getBytes(), StandardCharsets.UTF_8);
        return ingest.importDrafts(csv.parse(text), replace);
    }

    @PostMapping("/api/imports/synthetic")
    public ImportReport synthetic(@RequestBody(required = false) SyntheticRequest request) {
        int months = request == null || request.months() == null ? 12 : request.months();
        boolean replace = request == null || request.replace() == null || request.replace();
        return ingest.importDrafts(generator.generate(months), replace);
    }

    @DeleteMapping("/api/imports")
    public ResponseEntity<Void> reset() {
        ingest.importDrafts(List.of(), true);
        return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
    }

    private String mode() {
        return properties.openaiReady() ? "openai" : "offline";
    }

    public record ChatRequest(
            @NotBlank @Size(max = 2000) String message,
            UUID conversationId) {
    }

    public record ChatResponse(UUID conversationId, AgentReply reply) {
    }

    public record SyntheticRequest(Boolean replace, Integer months) {
    }

    public record Overview(
            Summary summary,
            String cacheStatus,
            List<Transaction> recent,
            int transactionCount,
            int chunkCount,
            String aiMode) {
    }
}
