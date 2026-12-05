import { Bot, CornerDownLeft, Send, Sparkles, User } from "lucide-react";
import { useState } from "react";

import { Card, EmptyState, Field, ModeBadge, Notice, PageHeader } from "../components/ui";
import { api } from "../lib/api";
import { formatDateTime, relativeTime } from "../lib/format";
import { useAsync } from "../lib/useAsync";
import type { CopilotResponse } from "../lib/types";

interface ChatEntry {
  id: string;
  role: "user" | "assistant";
  text: string;
  response?: CopilotResponse;
  at: string;
}

const SUGGESTIONS = [
  "What is the current incident status?",
  "Summarise telemetry in the last 60 minutes.",
  "Is the ML service ready?",
];

export function CopilotPage() {
  const [question, setQuestion] = useState("");
  const [incidentId, setIncidentId] = useState("");
  const [entries, setEntries] = useState<ChatEntry[]>([]);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const incidents = useAsync(() => api.incidents.list({ size: 50 }), []);

  async function ask(text: string) {
    const clean = text.trim();
    if (!clean) return;
    setBusy(true);
    setError(null);
    const at = new Date().toISOString();
    const userEntry: ChatEntry = { id: `u-${Date.now()}`, role: "user", text: clean, at };
    setEntries((previous) => [...previous, userEntry]);
    setQuestion("");
    try {
      const response = await api.copilot.ask(clean, incidentId || undefined);
      setEntries((previous) => [
        ...previous,
        {
          id: `a-${Date.now()}`,
          role: "assistant",
          text: response.answer,
          response,
          at: new Date().toISOString(),
        },
      ]);
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : String(cause));
    } finally {
      setBusy(false);
    }
  }

  return (
    <>
      <PageHeader
        title="Operations copilot"
        description="A deterministic, retrieval-grounded assistant. It restates values from Neo4j, ClickHouse and the ML service. It does not generate prose beyond stored facts and it never claims a live action was taken."
        actions={<ModeBadge mode="OFFLINE" label="Deterministic" />}
      />

      <Notice tone="info" title="Grounding contract">
        Answers cite their sources. When a store is unavailable the assistant says so rather than implying health. It is
        not a generative LLM in this build.
      </Notice>

      <div className="grid grid-2" style={{ gridTemplateColumns: "minmax(0, 1.6fr) minmax(0, 1fr)" }}>
        <Card title="Conversation" subtitle="Grounded in stored records" actions={busy ? <span className="spinner" /> : undefined}>
          <div className="chat">
            {entries.length === 0 ? (
              <EmptyState title="Ask about the current state">
                The assistant summarises incidents, telemetry and model readiness from stored data.
              </EmptyState>
            ) : (
              entries.map((entry) => (
                <div key={entry.id} className={`chat-msg ${entry.role}`}>
                  <div className="chat-avatar">{entry.role === "user" ? <User size={15} /> : <Bot size={15} />}</div>
                  <div className="chat-bubble">
                    {entry.role === "assistant" && entry.response ? (
                      <>
                        <div style={{ fontWeight: 600, marginBottom: 6 }}>{entry.response.question}</div>
                        <div className="small muted" style={{ lineHeight: 1.6 }}>
                          {entry.response.answer}
                        </div>
                        {entry.response.bullets.length > 0 && (
                          <ul>
                            {entry.response.bullets.map((bullet, index) => (
                              <li key={index}>{bullet}</li>
                            ))}
                          </ul>
                        )}
                        <div style={{ marginTop: 8 }}>
                          {entry.response.citations.map((citation) => (
                            <span className="citation" key={citation}>
                              {citation}
                            </span>
                          ))}
                        </div>
                        <div className="tiny dim" style={{ marginTop: 8 }}>
                          {entry.response.grounded ? "Grounded in stored records" : "No stored records matched"} ·{" "}
                          {relativeTime(entry.at)}
                        </div>
                      </>
                    ) : (
                      <span className="small">{entry.text}</span>
                    )}
                  </div>
                </div>
              ))
            )}
          </div>

          {error && (
            <div className="notice bad" style={{ marginTop: 14 }}>
              {error}
            </div>
          )}

          <form
            className="row"
            style={{ gap: 10, marginTop: 16, alignItems: "flex-end" }}
            onSubmit={(event) => {
              event.preventDefault();
              void ask(question);
            }}
          >
            <div className="field" style={{ flex: 1 }}>
              <label htmlFor="copilot-question">Question</label>
              <input
                id="copilot-question"
                className="input"
                value={question}
                onChange={(event) => setQuestion(event.target.value)}
                placeholder="Ask about incidents, telemetry or models…"
                maxLength={500}
              />
            </div>
            <button className="btn primary" type="submit" disabled={busy || !question.trim()}>
              {busy ? <span className="spinner" /> : <Send size={14} />} Ask
            </button>
          </form>

          <div className="row" style={{ gap: 6, marginTop: 10, flexWrap: "wrap" }}>
            {SUGGESTIONS.map((suggestion) => (
              <button
                key={suggestion}
                className="btn ghost small"
                type="button"
                onClick={() => void ask(suggestion)}
                disabled={busy}
              >
                <Sparkles size={12} /> {suggestion}
              </button>
            ))}
          </div>
        </Card>

        <div className="stack">
          <Card title="Scope" subtitle="Optional incident context">
            <Field label="Incident" hint="When selected, answers are grounded in this incident's evidence.">
              <select className="select" value={incidentId} onChange={(event) => setIncidentId(event.target.value)}>
                <option value="">General system question</option>
                {(incidents.data?.items ?? []).map((incident) => (
                  <option key={incident.id} value={incident.id}>
                    {incident.title}
                  </option>
                ))}
              </select>
            </Field>
          </Card>

          <Card title="How answers are produced" subtitle="No hidden generation">
            <ol className="small muted" style={{ margin: 0, paddingLeft: 18, lineHeight: 1.8 }}>
              <li>Incident counts and recent items are read from Neo4j.</li>
              <li>Telemetry totals are read from ClickHouse.</li>
              <li>Model readiness is read from the ML service.</li>
              <li>The response text is assembled from those values, with citations.</li>
            </ol>
            <div className="tiny dim" style={{ marginTop: 12 }}>
              <CornerDownLeft size={12} /> Answers are not cached across reloads.
            </div>
          </Card>

          {entries.length > 0 && (
            <Card title="Session" subtitle="This browser tab only">
              <dl className="kv">
                <dt>Turns</dt>
                <dd className="mono">{entries.length}</dd>
                <dt>Started</dt>
                <dd className="mono tiny">{formatDateTime(entries[0].at)}</dd>
              </dl>
              <button className="btn ghost small" style={{ marginTop: 10 }} type="button" onClick={() => setEntries([])}>
                Clear conversation
              </button>
            </Card>
          )}
        </div>
      </div>
    </>
  );
}
