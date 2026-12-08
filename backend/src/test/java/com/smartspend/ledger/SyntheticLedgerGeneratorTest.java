package com.smartspend.ledger;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SyntheticLedgerGeneratorTest {

    @Test
    void isDeterministicAndCoversMarchAndApril() {
        SyntheticLedgerGenerator generator = new SyntheticLedgerGenerator();
        var first = generator.generate(4);
        var second = generator.generate(4);
        assertThat(first).hasSizeGreaterThan(80);
        assertThat(first.stream().map(row -> row.postedAt() + row.merchant() + row.amount()).toList())
                .isEqualTo(second.stream().map(row -> row.postedAt() + row.merchant() + row.amount()).toList());
        assertThat(first).anyMatch(row -> row.category().equals("Dining") && row.postedAt().getMonthValue() == 3);
        assertThat(first).anyMatch(row -> row.category().equals("Dining") && row.postedAt().getMonthValue() == 4);
        assertThat(first.get(0).postedAt()).isEqualTo(java.time.LocalDate.of(2025, 1, 1));
        assertThat(first).anyMatch(row -> row.rawAccountNumber() != null || row.description().contains("4111") || row.description().contains("@"));
    }
}
