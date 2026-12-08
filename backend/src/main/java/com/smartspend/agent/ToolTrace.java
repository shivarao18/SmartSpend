package com.smartspend.agent;

import com.smartspend.ledger.LedgerModels.Transaction;
import java.util.ArrayList;
import java.util.List;

public final class ToolTrace {

    public record Hit(String tool, List<Transaction> citations) {
    }

    private static final ThreadLocal<List<Hit>> LOCAL = ThreadLocal.withInitial(ArrayList::new);

    private ToolTrace() {
    }

    public static void start() {
        LOCAL.get().clear();
    }

    public static void record(String tool, List<Transaction> citations) {
        LOCAL.get().add(new Hit(tool, List.copyOf(citations)));
    }

    public static List<Hit> snapshot() {
        return List.copyOf(LOCAL.get());
    }

    public static void clear() {
        LOCAL.remove();
    }
}
