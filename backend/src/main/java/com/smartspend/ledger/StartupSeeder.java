package com.smartspend.ledger;

import com.smartspend.config.SmartSpendProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
public class StartupSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(StartupSeeder.class);

    private final SmartSpendProperties properties;
    private final TransactionRepository transactions;
    private final SyntheticLedgerGenerator generator;
    private final IngestService ingest;

    public StartupSeeder(SmartSpendProperties properties, TransactionRepository transactions,
                         SyntheticLedgerGenerator generator, IngestService ingest) {
        this.properties = properties;
        this.transactions = transactions;
        this.generator = generator;
        this.ingest = ingest;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!properties.isSeedOnStartup() || transactions.count() > 0) {
            return;
        }
        var report = ingest.importDrafts(generator.generate(12), true);
        log.info("Seeded {} synthetic transactions into {} chunks ({} redactions)",
                report.transactionsImported(), report.chunksCreated(), report.redactions());
    }
}
