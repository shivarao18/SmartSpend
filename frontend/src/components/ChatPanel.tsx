import { FormEvent, useState } from "react";
import { ask } from "../api";
import { money, signedMoney } from "../format";
import type { ChatMessage } from "../types";

const PROMPTS = [
  "How much did I spend on dining in March vs April?",
  "What were my largest grocery trips?",
  "Show subscriptions I could cancel",
  "How much did I earn in 2025?",
  "Compare transport spending in Q1 and Q2",
];

export function ChatPanel() {
  const [messages, setMessages] = useState<ChatMessage[]>([]);
  const [draft, setDraft] = useState("");
  const [conversationId, setConversationId] = useState<string | undefined>();
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function send(text: string) {
    const message = text.trim();
    if (!message || pending) return;
    setDraft("");
    setError(null);
    setPending(true);
    setMessages((current) => [...current, { role: "user", content: message }]);
    try {
      const response = await ask(message, conversationId);
      setConversationId(response.conversationId);
      setMessages((current) => [...current, { role: "assistant", content: response.reply.answer, reply: response.reply }]);
    } catch (err) {
      setError(err instanceof Error ? err.message : "The question failed");
    } finally {
      setPending(false);
    }
  }

  function onSubmit(event: FormEvent) {
    event.preventDefault();
    void send(draft);
  }

  return (
    <aside className="chat">
      <div className="chat-head">
        <h2>Ask the ledger</h2>
        <p>Numeric answers are SQL. Citations are the transactions behind them.</p>
      </div>
      <div className="thread">
        {messages.length === 0 && (
          <div className="prompts">
            {PROMPTS.map((prompt) => (
              <button key={prompt} type="button" onClick={() => void send(prompt)}>
                {prompt}
              </button>
            ))}
          </div>
        )}
        {messages.map((message, index) => (
          <article key={index} className={`bubble ${message.role}`}>
            {message.content}
            {message.reply?.figures?.kind === "compare" && message.reply.figures.amountA != null && message.reply.figures.amountB != null && (
              <div className="figures">
                <div className="figure">
                  <span>{message.reply.figures.labelA}</span>
                  <strong>{money(message.reply.figures.amountA)}</strong>
                </div>
                <div className="figure">
                  <span>{message.reply.figures.labelB}</span>
                  <strong>{money(message.reply.figures.amountB)}</strong>
                </div>
              </div>
            )}
            {message.reply && (
              <>
                {message.reply.citations.length > 0 && (
                  <div className="citations">
                    {message.reply.citations.map((citation) => (
                      <div className="cite" key={citation.id}>
                        <div>
                          <strong>{citation.merchant}</strong>
                          <div>{citation.postedAt} · {citation.category}</div>
                        </div>
                        <span className={citation.amount < 0 ? "amount neg" : "amount pos"}>{signedMoney(citation.amount)}</span>
                      </div>
                    ))}
                  </div>
                )}
                <div className="meta">
                  {message.reply.toolsUsed.join(" · ")}
                  {message.reply.redactions > 0 ? ` · ${message.reply.redactions} sensitive value${message.reply.redactions === 1 ? "" : "s"} removed before analysis` : ""}
                </div>
              </>
            )}
          </article>
        ))}
        {pending && <article className="bubble assistant">Checking the ledger…</article>}
        {error && <div className="banner">{error}</div>}
      </div>
      <form className="composer" onSubmit={onSubmit}>
        <input
          aria-label="Question"
          value={draft}
          placeholder="Ask about a category, merchant, or month"
          onChange={(event) => setDraft(event.target.value)}
        />
        <button type="submit" disabled={pending}>Ask</button>
      </form>
    </aside>
  );
}
