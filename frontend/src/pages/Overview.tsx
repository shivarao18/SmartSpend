import { Bar, BarChart, CartesianGrid, Legend, ResponsiveContainer, Tooltip, XAxis, YAxis } from "recharts";
import { useLedger } from "../App";
import { longDate, money, monthLabel, signedMoney } from "../format";

export function OverviewPage() {
  const { overview, loading, generate, busy } = useLedger();

  if (loading) {
    return <section className="card">Loading the ledger…</section>;
  }
  if (!overview || overview.transactionCount === 0 || !overview.summary) {
    return (
      <section className="card empty">
        <p className="eyebrow">No transactions yet</p>
        <h2>Load a year of fictional household spending.</h2>
        <p>The generator builds a seeded 2025 Austin ledger: rent, paychecks, groceries, travel, and a few memos that contain fake card numbers so the redaction path has something to catch. Nothing here is a real person.</p>
        <div className="actions">
          <button className="btn" type="button" onClick={() => void generate()} disabled={busy}>
            {busy ? "Building chunks…" : "Generate 2025 ledger"}
          </button>
        </div>
      </section>
    );
  }

  const summary = overview.summary;
  const months = summary.byMonth.map((row) => ({
    month: monthLabel(row.month),
    spend: Number(row.spend),
    income: Number(row.income),
  }));
  const categories = summary.byCategory.filter((row) => row.category !== "Income").slice(0, 8);

  return (
    <section>
      <header className="page-head">
        <div>
          <p className="eyebrow">{overview.aiMode === "openai" ? "OpenAI-compatible model" : "Offline tool agent"} · cache {overview.cacheStatus}</p>
          <h1>2025 ledger</h1>
          <p className="sub">{longDate(summary.from)} – {longDate(summary.to)} · {overview.transactionCount.toLocaleString()} transactions · {overview.chunkCount.toLocaleString()} semantic chunks</p>
        </div>
      </header>
      <div className="kpis">
        <article className="card">
          <div className="kpi-label">Spent</div>
          <div className="kpi-value spend">{money(summary.spend)}</div>
          <div className="kpi-note">Outflows, shown as positive totals</div>
        </article>
        <article className="card">
          <div className="kpi-label">Income</div>
          <div className="kpi-value income">{money(summary.income)}</div>
          <div className="kpi-note">Paychecks and other credits</div>
        </article>
        <article className="card">
          <div className="kpi-label">Net</div>
          <div className="kpi-value">{money(summary.net)}</div>
          <div className="kpi-note">Income minus spend</div>
        </article>
      </div>
      <div className="grid-2">
        <article className="card">
          <h2>Monthly flow</h2>
          <div className="chart">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart data={months} barGap={2}>
                <CartesianGrid stroke="#e4dccb" vertical={false} />
                <XAxis dataKey="month" tick={{ fill: "#5e584e", fontSize: 12 }} axisLine={false} tickLine={false} />
                <YAxis tick={{ fill: "#5e584e", fontSize: 12 }} axisLine={false} tickLine={false} width={56} />
                <Tooltip formatter={(value) => money(Number(value))} />
                <Legend />
                <Bar dataKey="income" fill="#1f6b45" radius={[4, 4, 0, 0]} />
                <Bar dataKey="spend" fill="#a33b24" radius={[4, 4, 0, 0]} />
              </BarChart>
            </ResponsiveContainer>
          </div>
        </article>
        <article className="card">
          <h2>Where it went</h2>
          {categories.map((row) => (
            <div className="merchant-row" key={row.category}>
              <div>
                <strong>{row.category}</strong>
                <div><small>{row.count} transactions</small></div>
              </div>
              <span className="amount neg">{money(row.spend)}</span>
            </div>
          ))}
        </article>
      </div>
      <div className="grid-2 stack">
        <article className="card">
          <h2>Largest merchants</h2>
          {summary.topMerchants.map((row) => (
            <div className="merchant-row" key={row.merchant}>
              <div>
                <strong>{row.merchant}</strong>
                <div><small>{row.category} · {row.count}</small></div>
              </div>
              <span className="amount neg">{money(row.spend)}</span>
            </div>
          ))}
        </article>
        <article className="card">
          <h2>Recent posts</h2>
          {overview.recent.map((row) => (
            <div className="txn" key={row.id}>
              <div>
                <strong>{row.merchant}</strong>
                <div><small>{longDate(row.postedAt)} · {row.category}</small></div>
              </div>
              <span className={row.amount < 0 ? "amount neg" : "amount pos"}>{signedMoney(row.amount)}</span>
            </div>
          ))}
        </article>
      </div>
    </section>
  );
}
