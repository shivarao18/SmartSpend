package com.smartspend.agent;

import static org.assertj.core.api.Assertions.assertThat;

import com.smartspend.agent.QuestionParser.Kind;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class QuestionParserTest {

    private final QuestionParser parser = new QuestionParser();

    @Test
    void comparesDiningInMarchAndApril() {
        var parsed = parser.parse("how much did I spend on dining in March vs April?", 2025, List.of("Chipotle"));
        assertThat(parsed.kind()).isEqualTo(Kind.COMPARE);
        assertThat(parsed.category()).isEqualTo("Dining");
        assertThat(parsed.ranges()).containsExactly(
                new QuestionParser.DateRange(LocalDate.of(2025, 3, 1), LocalDate.of(2025, 3, 31)),
                new QuestionParser.DateRange(LocalDate.of(2025, 4, 1), LocalDate.of(2025, 4, 30)));
    }

    @Test
    void readsAnExplicitYear() {
        var parsed = parser.parse("dining in March vs April 2024", 2025, List.of());
        assertThat(parsed.ranges().get(0).start().getYear()).isEqualTo(2024);
        assertThat(parsed.ranges().get(1).start()).isEqualTo(LocalDate.of(2024, 4, 1));
    }

    @Test
    void ranksGroceryTrips() {
        var parsed = parser.parse("What were my largest grocery trips?", 2025, List.of("H-E-B"));
        assertThat(parsed.kind()).isEqualTo(Kind.TOP_TRANSACTIONS);
        assertThat(parsed.category()).isEqualTo("Groceries");
        assertThat(parsed.ranges().get(0).start()).isEqualTo(LocalDate.of(2025, 1, 1));
    }

    @Test
    void comparesTransportQuarters() {
        var parsed = parser.parse("Compare transport spending in Q1 and Q2", 2025, List.of("Uber"));
        assertThat(parsed.kind()).isEqualTo(Kind.COMPARE);
        assertThat(parsed.category()).isEqualTo("Transport");
        assertThat(parsed.ranges().get(0).end()).isEqualTo(LocalDate.of(2025, 3, 31));
        assertThat(parsed.ranges().get(1).start()).isEqualTo(LocalDate.of(2025, 4, 1));
    }

    @Test
    void incomeForTheYear() {
        var parsed = parser.parse("How much did I earn in 2025?", 2024, List.of());
        assertThat(parsed.kind()).isEqualTo(Kind.AGGREGATE);
        assertThat(parsed.category()).isEqualTo("Income");
        assertThat(parsed.ranges().get(0).end()).isEqualTo(LocalDate.of(2025, 12, 31));
    }

    @Test
    void listsSubscriptionsToReview() {
        var parsed = parser.parse("Show subscriptions I could cancel", 2025, List.of("Netflix"));
        assertThat(parsed.kind()).isEqualTo(Kind.TOP_MERCHANTS);
        assertThat(parsed.category()).isEqualTo("Subscriptions");
    }

    @Test
    void matchesAMerchantOnWordBoundaries() {
        var parsed = parser.parse("what did I spend at Chipotle", 2025, List.of("Chipotle", "REI"));
        assertThat(parsed.merchant()).isEqualTo("Chipotle");
        assertThat(parsed.kind()).isEqualTo(Kind.AGGREGATE);
    }
}
