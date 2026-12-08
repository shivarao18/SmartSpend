package com.smartspend.pii;

import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Sanitizes free text before it is embedded or sent to a model.
 * Rules run as a stream so each pattern sees the output of the previous one.
 * Card and routing candidates are confirmed with the Luhn and ABA checksums
 * unless the value is explicitly labeled.
 */
@Component
public class PiiRedactor {

    public static final String CARD_TOKEN = "[REDACTED_CARD]";
    public static final String SSN_TOKEN = "[REDACTED_SSN]";
    public static final String EMAIL_TOKEN = "[REDACTED_EMAIL]";
    public static final String PHONE_TOKEN = "[REDACTED_PHONE]";
    public static final String ROUTING_TOKEN = "[REDACTED_ROUTING]";
    public static final String ACCOUNT_TOKEN = "[REDACTED_ACCOUNT]";

    private static final Pattern EMAIL = Pattern.compile(
            "(?i)(?<![A-Z0-9._%+-])[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}(?![A-Z0-9.-])");
    private static final Pattern SSN_LABELED = Pattern.compile(
            "(?i)\\b(?:ssn|social security(?:\\s+number)?)\\b[:\\s#-]{0,12}(\\d{3}[- ]?\\d{2}[- ]?\\d{4})(?!\\d)");
    private static final Pattern SSN = Pattern.compile(
            "(?<!\\d)(?!000|666|9\\d{2})\\d{3}[- ](?!00)\\d{2}[- ](?!0000)\\d{4}(?!\\d)");
    private static final Pattern CARD_LABELED = Pattern.compile(
            "(?i)\\b(?:credit\\s+card|debit\\s+card|card)(?:\\s*(?:number|no\\.?|#))?[:\\s#-]{0,8}((?:\\d[ -]*){12,18}\\d)");
    private static final Pattern CARD = Pattern.compile(
            "(?<![\\d$])((?:\\d[ -]*){12,18}\\d)(?![\\d.])");
    private static final Pattern PHONE = Pattern.compile(
            "(?<!\\d)(?:\\+1[\\s.-]?)?(?:\\(([2-9]\\d{2})\\)[\\s.-]?|([2-9]\\d{2})[\\s.-])([2-9]\\d{2})[\\s.-](\\d{4})(?!\\d)");
    private static final Pattern ROUTING_LABELED = Pattern.compile(
            "(?i)\\b(?:routing|aba|rtn)(?:\\s*(?:number|no\\.?|#))?[:\\s#-]{0,8}(\\d{9})(?!\\d)");
    private static final Pattern NINE_DIGITS = Pattern.compile("(?<!\\d)(\\d{9})(?!\\d)");
    private static final Pattern ACCOUNT = Pattern.compile(
            "(?i)\\b(?:bank\\s+)?(?:account|acct|a/c|accnt)(?:\\s*(?:number|no|num|#))?[:\\s#-]{0,8}(\\d{8,17})(?!\\d)");

    private final List<Rule> rules = List.of(
            new Rule(PiiType.EMAIL, EMAIL, match -> EMAIL_TOKEN),
            new Rule(PiiType.SSN, SSN_LABELED, match -> SSN_TOKEN),
            new Rule(PiiType.SSN, SSN, match -> SSN_TOKEN),
            new Rule(PiiType.CARD, CARD_LABELED, match -> CARD_TOKEN),
            new Rule(PiiType.CARD, CARD, this::cardReplacement),
            new Rule(PiiType.PHONE, PHONE, match -> PHONE_TOKEN),
            new Rule(PiiType.ROUTING, ROUTING_LABELED, match -> ROUTING_TOKEN),
            new Rule(PiiType.ROUTING, NINE_DIGITS, this::routingReplacement),
            new Rule(PiiType.ACCOUNT, ACCOUNT, match -> ACCOUNT_TOKEN));

    public RedactionResult redact(String input) {
        if (input == null) {
            return RedactionResult.unchanged(null);
        }
        Acc acc = rules.stream().reduce(
                new Acc(input, new EnumMap<>(PiiType.class)),
                (state, rule) -> {
                    Hit hit = rule.apply(state.text());
                    EnumMap<PiiType, Integer> counts = new EnumMap<>(state.counts());
                    if (hit.count() > 0) {
                        counts.merge(rule.type(), hit.count(), Integer::sum);
                    }
                    return new Acc(hit.text(), counts);
                },
                (left, right) -> left);
        return new RedactionResult(acc.text(), Map.copyOf(acc.counts()));
    }

    public List<RedactionResult> redactAll(Collection<String> inputs) {
        return inputs.stream().map(this::redact).toList();
    }

    static boolean luhn(String digits) {
        int sum = 0;
        boolean doubleDigit = false;
        for (int i = digits.length() - 1; i >= 0; i--) {
            int n = digits.charAt(i) - '0';
            if (doubleDigit) {
                n *= 2;
                if (n > 9) {
                    n -= 9;
                }
            }
            sum += n;
            doubleDigit = !doubleDigit;
        }
        return sum % 10 == 0;
    }

    static boolean aba(String digits) {
        if (digits.length() != 9) {
            return false;
        }
        int[] weights = {3, 7, 1, 3, 7, 1, 3, 7, 1};
        int sum = 0;
        for (int i = 0; i < 9; i++) {
            sum += (digits.charAt(i) - '0') * weights[i];
        }
        return sum % 10 == 0;
    }

    private String cardReplacement(String raw) {
        String digits = digitsOnly(raw);
        if (digits.length() < 13 || digits.length() > 19 || !luhn(digits)) {
            return raw;
        }
        return CARD_TOKEN;
    }

    private String routingReplacement(String raw) {
        String digits = digitsOnly(raw);
        return aba(digits) ? ROUTING_TOKEN : raw;
    }

    private static String digitsOnly(String raw) {
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c >= '0' && c <= '9') {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private record Acc(String text, EnumMap<PiiType, Integer> counts) {
    }

    private record Hit(String text, int count) {
    }

    private record Rule(PiiType type, Pattern pattern, Function<String, String> replacer) {

        Hit apply(String input) {
            Matcher matcher = pattern.matcher(input);
            StringBuilder sb = new StringBuilder();
            int count = 0;
            while (matcher.find()) {
                String original = matcher.group();
                String replacement = replacer.apply(original);
                if (!replacement.equals(original)) {
                    count++;
                }
                matcher.appendReplacement(sb, Matcher.quoteReplacement(replacement));
            }
            matcher.appendTail(sb);
            return new Hit(sb.toString(), count);
        }
    }

}
