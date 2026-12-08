package com.smartspend.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class CsvImporterTest {

    private final CsvImporter importer = new CsvImporter();

    @Test
    void parsesQuotedRowsAndSignedAmounts() {
        String csv = """
                date,merchant,category,amount,description,account_number
                2025-03-02,Chipotle,Dining,-12.45,"lunch, extra salsa",4111111111111111
                03/15/2025,"Oak & Elm Property",rent,"$1,850.00",lease,
                """;
        var rows = importer.parse(csv);
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).postedAt()).isEqualTo(LocalDate.of(2025, 3, 2));
        assertThat(rows.get(0).description()).isEqualTo("lunch, extra salsa");
        assertThat(rows.get(0).rawAccountNumber()).isEqualTo("4111111111111111");
        assertThat(rows.get(1).category()).isEqualTo("Rent");
        assertThat(rows.get(1).amount()).isEqualByComparingTo(new BigDecimal("1850.00"));
    }

    @Test
    void rejectsAMissingHeader() {
        assertThatThrownBy(() -> importer.parse("merchant,amount\nChipotle,1\n"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("date");
    }
}
