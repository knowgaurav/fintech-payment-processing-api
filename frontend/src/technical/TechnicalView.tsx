import { useState } from 'react';
import { Play, RefreshCw, Search } from 'lucide-react';
import { createPaymentApi } from '../api/paymentApi';
import type { WireTraceEntry } from '../types/payment';
import { Request } from '../components/WireInspector';
import { describeError, readRecord } from '../simulator/model';
import type { RunState } from '../simulator/GuidedScenarios';
import { scenarios, scenarioIds, type Scenario } from '../simulator/scenarios';
import { inspect, time } from './inspect';
import { FlowMap } from './FlowMap';
import { FlowSequence } from './FlowSequence';
import { DatabaseChanges } from './DatabaseChanges';
import { EventTrail } from './EventTrail';
import { Preview } from './Preview';
import './technical.css';

interface Props {
  calls: WireTraceEntry[];
  manual: boolean;
  busy: boolean;
  run: RunState;
  choose: (id: Scenario) => void;
  start: () => void;
  refresh: (ref: string) => void;
}

export function TechnicalView({ calls, run, manual, busy, choose, start, refresh }: Props) {
  const [tab, setTab] = useState('Database changes');
  const [lookup, setLookup] = useState(false);
  const [ref, setRef] = useState('');
  const [history, setHistory] = useState<WireTraceEntry[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const data = inspect(lookup ? history : calls);
  const preview = !data.calls.length;
  const scenario = scenarios[run.id];
  const title = lookup ? 'Saved payment' : manual ? 'Manual activity' : scenario.title;

  async function load(event: React.FormEvent) {
    event.preventDefault();
    setLoading(true);
    setError('');
    setHistory([]);
    const responses: WireTraceEntry[] = [];
    try {
      await readRecord(ref.trim(), createPaymentApi(c => responses.push(c)));
      setHistory(responses.sort((a, b) => a.index! - b.index!));
      setTab('Database changes');
    } catch (err) {
      setError(describeError(err));
    } finally {
      setLoading(false);
    }
  }

  return (
    <div className="technical">
      <div className="tech-tools">
        {lookup ? (
          <form className="input-row" onSubmit={load}>
            <input aria-label="Payment reference" placeholder="PAY-…" required value={ref}
              onChange={e => setRef(e.target.value)} disabled={loading} />
            <button className="btn btn-primary" disabled={loading || !ref.trim()}><Search size={16} />Inspect</button>
          </form>
        ) : (
          <>
            <select aria-label="Technical scenario" value={manual ? 'manual' : run.id} disabled={busy}
              onChange={e => { choose(e.target.value as Scenario); setTab('Database changes'); }}>
              {manual && <option disabled value="manual">Manual activity</option>}
              {scenarioIds.map(id => <option key={id} value={id}>{scenarios[id].title}</option>)}
            </select>
            {!manual && <button className="btn btn-primary" disabled={busy}
              onClick={() => { setTab('Database changes'); start(); }}>
              <Play size={15} fill="currentColor" />{busy ? 'Running…' : preview ? 'Run scenario' : 'Run again'}
            </button>}
            {data.payment && <button className="btn btn-secondary" disabled={busy} onClick={() => refresh(data.payment!.paymentReference)}>
              <RefreshCw size={15} />Refresh data
            </button>}
          </>
        )}
        <button className="link" disabled={busy || loading} onClick={() => {
          setLookup(!lookup);
          setTab('Database changes');
          setError('');
        }}>{lookup ? 'Back to current flow' : 'Inspect saved payment'}</button>
      </div>
      {error && <p className="banner banner-error" role="alert">{error}</p>}
      {lookup && preview ? (
        <div className="panel">
          <h2>Inspect a payment without running it again</h2>
          <p>{loading ? 'Reading payment history…' : 'Enter a payment reference from Event audit to load its attempts, ledger entries and Kafka events.'}</p>
        </div>
      ) : (
        <>
          <FlowMap direct={!lookup && !manual && run.id === 'burst'} />
          <div className="flow-heading">
            <h2>{title}</h2>
            {data.payment && <code>{data.payment.paymentReference}</code>}
            <span role="status">{lookup ? 'Read only' : busy ? 'In progress' : preview && run.status !== 'failed' ? 'Preview' :
              manual ? 'Captured calls' : run.status === 'failed' ? 'Run failed' :
              data.missing.length || run.status === 'pending' ? 'Audit pending' : 'Run complete'}</span>
          </div>
          {!lookup && !manual && run.status === 'failed' && <p role="alert" className="banner banner-error">{run.message}</p>}
          <div className="tech-columns">
            {lookup ? (
              <section className="panel">
                <h2>Recorded events</h2>
                <p>Ordered by occurrence. Original HTTP calls and database locks are unavailable.</p>
                {[...data.events].sort((a, b) => a.eventOccurredAt?.localeCompare(b.eventOccurredAt)).map(e =>
                  <div className="saved-event" key={e.eventId}>
                    <strong>{e.eventType}</strong><p>{time(e.eventOccurredAt)} UTC · Attempt {e.attemptNumber}</p>
                  </div>)}
                {!data.events.length && <p>No consumed events found.</p>}
              </section>
            ) : <FlowSequence data={data} scenario={run.id} />}
            {preview ? <Preview id={run.id} /> : (
              <section className="panel evidence">
                <div className="tech-tabs" role="group" aria-label="Transaction evidence">
                  {['Database changes', 'Kafka events', 'HTTP calls'].map((name, index) =>
                    <button key={name} aria-pressed={tab === name} onClick={() => setTab(name)}>
                      {name}{index === 1 ? ' (' + data.events.length + ')' : index === 2 ? ' (' + data.calls.length + ')' : ''}
                    </button>)}
                </div>
                {tab === 'Database changes' && <DatabaseChanges data={data} />}
                {tab === 'Kafka events' && <EventTrail data={data} />}
                {tab === 'HTTP calls' && <>
                  <p>{lookup ? 'Read-only lookup requests.' : 'Sent in this run, including audit polling. Times are UTC.'}</p>
                  {data.calls.map((entry, i) => (
                    <div key={entry.id} className="timed-call">
                      <small>#{i + 1} · {time(entry.sentAt)} → {time(entry.timestamp)}</small>
                      <Request entry={entry} />
                    </div>
                  ))}
                </>}
              </section>
            )}
          </div>
        </>
      )}
    </div>
  );
}
