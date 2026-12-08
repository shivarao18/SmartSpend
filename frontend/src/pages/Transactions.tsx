import { FormEvent, useEffect, useState } from "react";
import { getTransactions } from "../api";
import { useLedger } from "../App";
import { longDate, signedMoney } from "../format";
import type { TransactionPage } from "../types";

const CATEGORIES = ["", "Dining", "Groceries", "Transport", "Rent", "Utilities", "Shopping", "Entertainment", "Healthcare", "Travel", "Subscriptions", "Income"];

export function TransactionsPage() {
  const { overview } = useLedger();
  const [category, setCategory] = useState("");
  const [q, setQ] = useState("");
  const [page, setPage] = useState(0);
  const [data, setData] = useState<TransactionPage | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    getTransactions({ category, q, page })
      .then((result) => {
        if (!cancelled) setData(result);
      })
      .catch((err: unknown) => {
        if (!cancelled) setError(err instanceof Error ? err.message : "Could not load transactions");
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [category, q, page, overview?.transactionCount]);

  function onSearch(event: FormEvent) {
    event.preventDefault();
    const form = new FormData(event.currentTarget as HTMLFormElement);
    setPage(0);
    setQ(String(form.get("q") || ""));
    setCategory(String(form.get("category") || ""));
  }

  const totalPages = data ? Math.max(1, Math.ceil(data.total / data.size)) : 1;

  return (
    <section>
      <header className="page-head">
        <div>
          <p className="eyebrow">Posted activity</p>
          <h1>Transactions</h1>
        </div>
      </header>
      <form className="filters" onSubmit={onSearch}>
        <input name="q" defaultValue={q} placeholder="Merchant or memo" aria-label="Search transactions" />
        <select name="category" defaultValue={category} aria-label="Category">
          {CATEGORIES.map((item) => (
            <option key={item || "all"} value={item}>{item || "All categories"}</option>
          ))}
        </select>
        <button className="btn" type="submit">Filter</button>
      </form>
      {error && <div className="banner">{error}</div>}
      <article className="card">
        {loading && <p>Loading transactions…</p>}
        {!loading && data && data.items.length === 0 && <p>No transactions match that filter.</p>}
        {!loading && data && data.items.length > 0 && (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Date</th>
                  <th>Merchant</th>
                  <th>Category</th>
                  <th>Memo</th>
                  <th>Amount</th>
                </tr>
              </thead>
              <tbody>
                {data.items.map((row) => (
                  <tr key={row.id}>
                    <td>{longDate(row.postedAt)}</td>
                    <td>{row.merchant}</td>
                    <td>{row.category}</td>
                    <td>{row.description}</td>
                    <td className={row.amount < 0 ? "amount neg" : "amount pos"}>{signedMoney(row.amount)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
        {data && data.total > data.size && (
          <div className="pager">
            <span>{data.total.toLocaleString()} rows · page {page + 1} of {totalPages}</span>
            <span>
              <button className="ghost" type="button" disabled={page === 0} onClick={() => setPage((current) => current - 1)}>Previous</button>{" "}
              <button className="ghost" type="button" disabled={page + 1 >= totalPages} onClick={() => setPage((current) => current + 1)}>Next</button>
            </span>
          </div>
        )}
      </article>
    </section>
  );
}
