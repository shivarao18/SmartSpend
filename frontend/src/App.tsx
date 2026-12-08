import { createContext, useCallback, useContext, useEffect, useMemo, useState } from "react";
import { NavLink, Route, Routes } from "react-router-dom";
import { getOverview, loadSynthetic, resetLedger } from "./api";
import { ChatPanel } from "./components/ChatPanel";
import { ImportPage } from "./pages/ImportPage";
import { OverviewPage } from "./pages/Overview";
import { TransactionsPage } from "./pages/Transactions";
import type { Overview } from "./types";

type LedgerContextValue = {
  overview: Overview | null;
  loading: boolean;
  error: string | null;
  refresh: () => Promise<void>;
  generate: () => Promise<void>;
  clear: () => Promise<void>;
  busy: boolean;
};

const LedgerContext = createContext<LedgerContextValue | null>(null);

export function useLedger() {
  const value = useContext(LedgerContext);
  if (!value) throw new Error("Ledger context missing");
  return value;
}

export default function App() {
  const [overview, setOverview] = useState<Overview | null>(null);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const refresh = useCallback(async () => {
    setError(null);
    try {
      setOverview(await getOverview());
    } catch (err) {
      setError(err instanceof Error ? err.message : "The ledger API is not reachable");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void refresh();
  }, [refresh]);

  const generate = useCallback(async () => {
    setBusy(true);
    setError(null);
    try {
      await loadSynthetic();
      await refresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not generate the demo ledger");
    } finally {
      setBusy(false);
    }
  }, [refresh]);

  const clear = useCallback(async () => {
    setBusy(true);
    setError(null);
    try {
      await resetLedger();
      await refresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not clear the ledger");
    } finally {
      setBusy(false);
    }
  }, [refresh]);

  const value = useMemo(
    () => ({ overview, loading, error, refresh, generate, clear, busy }),
    [overview, loading, error, refresh, generate, clear, busy],
  );

  return (
    <LedgerContext.Provider value={value}>
      <div className="app">
        <aside className="nav">
          <div className="brand">
            <div className="mark" aria-hidden>
              <svg width="20" height="20" viewBox="0 0 20 20" fill="none">
                <path d="M2 14.5 6.4 6l2.6 4.8L12 4.5 18 14.5" stroke="#e7d7b8" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" />
              </svg>
            </div>
            <div>
              <strong>SmartSpend</strong>
              <span>Household ledger</span>
            </div>
          </div>
          <nav>
            <NavLink to="/" end>Overview</NavLink>
            <NavLink to="/transactions">Transactions</NavLink>
            <NavLink to="/import">Import</NavLink>
          </nav>
          <div className="nav-foot">
            Fictional 2025 Austin household. Numbers come from SQL. Excerpts come from pgvector.
            <div style={{ marginTop: 10 }}>
              <button className="ghost" type="button" onClick={() => void clear()} disabled={busy}>
                Clear ledger
              </button>
            </div>
          </div>
        </aside>
        <main className="main">
          {error && <div className="banner">{error}</div>}
          <Routes>
            <Route path="/" element={<OverviewPage />} />
            <Route path="/transactions" element={<TransactionsPage />} />
            <Route path="/import" element={<ImportPage />} />
          </Routes>
        </main>
        <ChatPanel />
      </div>
    </LedgerContext.Provider>
  );
}
