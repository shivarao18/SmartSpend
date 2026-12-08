import { FormEvent, useState } from "react";
import { uploadCsv } from "../api";
import { useLedger } from "../App";
import type { ImportReport } from "../types";

export function ImportPage() {
  const { generate, busy, refresh } = useLedger();
  const [report, setReport] = useState<ImportReport | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [uploading, setUploading] = useState(false);

  async function onSubmit(event: FormEvent) {
    event.preventDefault();
    const form = event.currentTarget as HTMLFormElement;
    const file = (form.elements.namedItem("file") as HTMLInputElement).files?.[0];
    if (!file) {
      setError("Choose a CSV file first");
      return;
    }
    setUploading(true);
    setError(null);
    try {
      const result = await uploadCsv(file);
      setReport(result);
      await refresh();
      form.reset();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Import failed");
    } finally {
      setUploading(false);
    }
  }

  return (
    <section>
      <header className="page-head">
        <div>
          <p className="eyebrow">CSV or generator</p>
          <h1>Bring in a ledger</h1>
          <p className="sub">Columns: date, merchant, category, amount, description, account_number. Amounts are signed. Account numbers are stripped to the last four digits.</p>
        </div>
      </header>
      {error && <div className="banner">{error}</div>}
      <div className="grid-2">
        <form className="card drop" onSubmit={onSubmit}>
          <h2>Upload a CSV</h2>
          <p>A sample with a test card number lives at <a href="/sample-transactions.csv">sample-transactions.csv</a>.</p>
          <input name="file" type="file" accept=".csv,text/csv" aria-label="CSV file" />
          <div className="actions">
            <button className="btn" type="submit" disabled={uploading}>{uploading ? "Importing…" : "Replace ledger with CSV"}</button>
          </div>
        </form>
        <article className="card">
          <h2>Synthetic year</h2>
          <p>Rebuild the seeded Chen household for 2025. The same seed always produces the same merchants and amounts.</p>
          <button className="btn" type="button" onClick={() => void generate().then(() => setReport(null))} disabled={busy}>
            {busy ? "Chunking and embedding…" : "Generate 2025 ledger"}
          </button>
        </article>
      </div>
      {report && (
        <article className="card stack report">
          <div>{report.transactionsImported}<span>imported</span></div>
          <div>{report.chunksCreated}<span>chunks</span></div>
          <div>{report.redactions}<span>redactions</span></div>
        </article>
      )}
    </section>
  );
}
