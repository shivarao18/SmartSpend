package com.smartspend.pii;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class PiiRedactorTest {

    private final PiiRedactor redactor = new PiiRedactor();

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void redactsSensitiveValues(String name, String input, List<PiiType> types, List<String> absent, List<String> present) {
        RedactionResult result = redactor.redact(input);
        assertThat(result.counts().keySet()).containsExactlyInAnyOrderElementsOf(types);
        for (String value : absent) {
            assertThat(result.text()).doesNotContain(value);
        }
        for (String value : present) {
            assertThat(result.text()).contains(value);
        }
    }

    @Test
    void providesAtLeastFiftyCases() {
        assertThat(cases().count()).isGreaterThanOrEqualTo(50);
    }

    @Test
    void redactAllPreservesOrder() {
        List<RedactionResult> results = redactor.redactAll(List.of(
                "pay alex@example.com",
                "lunch 14.20",
                "card 4111111111111111"));
        assertThat(results).hasSize(3);
        assertThat(results.get(0).text()).contains(PiiRedactor.EMAIL_TOKEN);
        assertThat(results.get(1).text()).isEqualTo("lunch 14.20");
        assertThat(results.get(2).text()).contains(PiiRedactor.CARD_TOKEN);
    }

    @Test
    void secondPassIsIdempotent() {
        String once = redactor.redact("ssn 219-09-1847 and alex@example.com").text();
        assertThat(redactor.redact(once).text()).isEqualTo(once);
    }

    @Test
    void nullStaysNull() {
        assertThat(redactor.redact(null).text()).isNull();
        assertThat(redactor.redact(null).total()).isZero();
    }

    @Test
    void luhnAndAbaChecksums() {
        assertThat(PiiRedactor.luhn("4111111111111111")).isTrue();
        assertThat(PiiRedactor.luhn("4111111111111112")).isFalse();
        assertThat(PiiRedactor.aba("021000021")).isTrue();
        assertThat(PiiRedactor.aba("123456789")).isFalse();
    }

    static Stream<Arguments> cases() {
        return Stream.of(
                hit("visa contiguous", "4111111111111111", PiiType.CARD, "4111111111111111", PiiRedactor.CARD_TOKEN),
                hit("visa spaces", "4111 1111 1111 1111", PiiType.CARD, "4111 1111", PiiRedactor.CARD_TOKEN),
                hit("visa dashes", "4111-1111-1111-1111", PiiType.CARD, "4111-1111", PiiRedactor.CARD_TOKEN),
                hit("visa double spaces", "4111  1111  1111  1111", PiiType.CARD, "4111", PiiRedactor.CARD_TOKEN),
                hit("mastercard", "5555555555554444", PiiType.CARD, "5555555555554444", PiiRedactor.CARD_TOKEN),
                hit("amex", "378282246310005", PiiType.CARD, "378282246310005", PiiRedactor.CARD_TOKEN),
                hit("amex dashes", "3782-822463-10005", PiiType.CARD, "3782-822463", PiiRedactor.CARD_TOKEN),
                hit("discover", "6011111111111117", PiiType.CARD, "6011111111111117", PiiRedactor.CARD_TOKEN),
                hit("diners 14", "30569309025904", PiiType.CARD, "30569309025904", PiiRedactor.CARD_TOKEN),
                hit("visa 13", "4222222222222", PiiType.CARD, "4222222222222", PiiRedactor.CARD_TOKEN),
                hit("stripe test card", "charge 4000000000000002 today", PiiType.CARD, "4000000000000002", PiiRedactor.CARD_TOKEN),
                hit("card in a sentence", "Paid with 4111111111111111 at the store", PiiType.CARD, "4111111111111111", "store"),
                hit("two cards", "4111111111111111 and 5555555555554444", PiiType.CARD, "5555555555554444", PiiRedactor.CARD_TOKEN),
                hit("labeled credit card", "credit card number 4111 1111 1111 1111", PiiType.CARD, "4111", PiiRedactor.CARD_TOKEN),
                hit("labeled invalid card", "card 4111111111111112", PiiType.CARD, "4111111111111112", PiiRedactor.CARD_TOKEN),
                keep("luhn invalid unlabeled", "reference 4111111111111112 stays", "4111111111111112"),
                keep("currency amount", "Rent was $1,850.00 on the first", "$1,850.00"),
                keep("plain amount", "Chipotle 14.20", "14.20"),
                keep("iso date", "posted 2025-03-14", "2025-03-14"),
                keep("short digits", "last4 4821", "4821"),
                keep("decimal long number", "control 12345678901234.56", "12345678901234.56"),
                keep("zip code", "Austin 78701", "78701"),
                hit("ssn dashed", "219-09-1847", PiiType.SSN, "219-09-1847", PiiRedactor.SSN_TOKEN),
                hit("ssn spaced", "219 09 1847", PiiType.SSN, "219 09 1847", PiiRedactor.SSN_TOKEN),
                hit("ssn in a sentence", "taxpayer 219-09-1847 filed", PiiType.SSN, "219-09-1847", "taxpayer"),
                hit("ssn keyword compact", "ssn 219091847", PiiType.SSN, "219091847", PiiRedactor.SSN_TOKEN),
                hit("social security phrase", "social security number 219-09-1847", PiiType.SSN, "219-09-1847", PiiRedactor.SSN_TOKEN),
                keep("invalid ssn area", "000-12-3456 is not an ssn", "000-12-3456"),
                keep("invalid ssn 666", "666-12-3456 stays", "666-12-3456"),
                keep("invalid ssn 900", "900-12-3456 stays", "900-12-3456"),
                hit("labeled invalid ssn", "ssn 000-12-3456", PiiType.SSN, "000-12-3456", PiiRedactor.SSN_TOKEN),
                hit("simple email", "alex@example.com", PiiType.EMAIL, "alex@example.com", PiiRedactor.EMAIL_TOKEN),
                hit("plus email", "jane.doe+tag@example.com", PiiType.EMAIL, "jane.doe+tag@example.com", PiiRedactor.EMAIL_TOKEN),
                hit("uppercase email", "ALEX.CHEN@Example.COM", PiiType.EMAIL, "ALEX.CHEN@Example.COM", PiiRedactor.EMAIL_TOKEN),
                hit("two emails", "a@b.co and c@d.org", PiiType.EMAIL, "c@d.org", PiiRedactor.EMAIL_TOKEN),
                hit("email in sentence", "mail alex.chen@example.com please", PiiType.EMAIL, "alex.chen@example.com", "please"),
                hit("subdomain email", "first.last@mail.example.org", PiiType.EMAIL, "mail.example.org", PiiRedactor.EMAIL_TOKEN),
                keep("at handle", "ping @household", "@household"),
                hit("paren phone", "(415) 555-0134", PiiType.PHONE, "415", PiiRedactor.PHONE_TOKEN),
                hit("dashed phone", "415-555-0134", PiiType.PHONE, "415-555-0134", PiiRedactor.PHONE_TOKEN),
                hit("dotted phone", "415.555.0134", PiiType.PHONE, "415.555.0134", PiiRedactor.PHONE_TOKEN),
                hit("plus one phone", "+1 415 555 0134", PiiType.PHONE, "415", PiiRedactor.PHONE_TOKEN),
                hit("plus one dashes", "+1-415-555-0199", PiiType.PHONE, "415-555-0199", PiiRedactor.PHONE_TOKEN),
                hit("spaced phone", "415 555 0134", PiiType.PHONE, "415 555 0134", PiiRedactor.PHONE_TOKEN),
                hit("austin phone", "(512) 555-0198", PiiType.PHONE, "512", PiiRedactor.PHONE_TOKEN),
                keep("bare ten digits", "4155550134", "4155550134"),
                keep("exchange starts with zero", "415-055-0134", "415-055-0134"),
                hit("bare routing", "021000021", PiiType.ROUTING, "021000021", PiiRedactor.ROUTING_TOKEN),
                hit("labeled routing", "routing number 021000021", PiiType.ROUTING, "021000021", PiiRedactor.ROUTING_TOKEN),
                hit("aba label", "ABA 011000015", PiiType.ROUTING, "011000015", PiiRedactor.ROUTING_TOKEN),
                hit("rtn label", "rtn 121000248", PiiType.ROUTING, "121000248", PiiRedactor.ROUTING_TOKEN),
                keep("invalid bare routing", "123456789", "123456789"),
                hit("labeled invalid routing", "routing 123456789", PiiType.ROUTING, "123456789", PiiRedactor.ROUTING_TOKEN),
                hit("account word", "account 123456789012", PiiType.ACCOUNT, "123456789012", PiiRedactor.ACCOUNT_TOKEN),
                hit("acct hash", "acct #9876543210", PiiType.ACCOUNT, "9876543210", PiiRedactor.ACCOUNT_TOKEN),
                hit("account number colon", "account number: 001234567890", PiiType.ACCOUNT, "001234567890", PiiRedactor.ACCOUNT_TOKEN),
                hit("a/c form", "a/c 4455667788", PiiType.ACCOUNT, "4455667788", PiiRedactor.ACCOUNT_TOKEN),
                keep("account without digits", "the account is closed", "account is closed"),
                keep("short account", "acct 1234", "1234"),
                multi("email and phone and ssn", "alex@example.com (415) 555-0134 219-09-1847",
                        List.of(PiiType.EMAIL, PiiType.PHONE, PiiType.SSN),
                        List.of("alex@example.com", "219-09-1847"), List.of(PiiRedactor.EMAIL_TOKEN, PiiRedactor.PHONE_TOKEN)),
                multi("card and email", "4111111111111111 alex@example.com",
                        List.of(PiiType.CARD, PiiType.EMAIL),
                        List.of("4111111111111111", "alex@example.com"), List.of(PiiRedactor.CARD_TOKEN, PiiRedactor.EMAIL_TOKEN)),
                hit("multiline memo", "lunch\ncard 4111111111111111\n", PiiType.CARD, "4111111111111111", "lunch"),
                keep("ordinary memo", "Lunch with the team at Torchy's on 2025-03-02 for $18.40", "Torchy's"),
                multi("account and phone", "acct 123456789012 or (512) 555-0148",
                        List.of(PiiType.ACCOUNT, PiiType.PHONE),
                        List.of("123456789012", "555-0148"), List.of(PiiRedactor.ACCOUNT_TOKEN, PiiRedactor.PHONE_TOKEN)),
                hit("pan wins over account label", "account 4111111111111111 on file", PiiType.CARD, "4111111111111111", PiiRedactor.CARD_TOKEN),
                keep("empty", "", ""),
                keep("whitespace", "   ", "   "),
                hit("csv style row", "2025-03-02,Chipotle,4111111111111111", PiiType.CARD, "4111111111111111", "Chipotle"));
    }

    private static Arguments hit(String name, String input, PiiType type, String absent, String present) {
        return Arguments.of(name, input, List.of(type), List.of(absent), List.of(present));
    }

    private static Arguments keep(String name, String input, String present) {
        return Arguments.of(name, input, List.of(), List.of(), List.of(present));
    }

    private static Arguments multi(String name, String input, List<PiiType> types, List<String> absent, List<String> present) {
        return Arguments.of(name, input, types, absent, present);
    }
}
