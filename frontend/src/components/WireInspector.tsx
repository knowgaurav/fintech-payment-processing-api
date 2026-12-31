import { useEffect, useRef, useState } from 'react';
import { ChevronRight, Terminal, Trash2, X } from 'lucide-react';
import { setWireTraceListener } from '../api/paymentApi';
import type { WireTraceEntry } from '../types/payment';

export function Request({ entry }: { entry: WireTraceEntry }) {
  const tone = entry.status >= 200 && entry.status < 300 ? 'success' : 'failed';
  return (
    <details className="request">
      <summary>
        <ChevronRight size={16} />
        <strong>{entry.method}</strong>
        <code>{entry.path}</code>
        <small>{entry.durationMs} ms</small>
        <span className={`pill pill-${tone}`}>{entry.status || 'ERR'}</span>
      </summary>
      {entry.idempotencyReplayed && <p>Idempotent replay</p>}
      {entry.errorCode && <p>{entry.errorCode}</p>}
      {entry.requestId && <p>X-Request-Id: {entry.requestId}</p>}
      {entry.idempotencyKey && <p>Idempotency-Key: {entry.idempotencyKey}</p>}
      {entry.requestBody !== undefined && <><h3>Request</h3><pre>{JSON.stringify(entry.requestBody, null, 2)}</pre></>}
      <h3>Response</h3>
      <pre>{JSON.stringify(entry.responseBody, null, 2)}</pre>
    </details>
  );
}

export function WireInspector() {
  const dialog = useRef<HTMLDialogElement>(null);
  const [traces, setTraces] = useState<WireTraceEntry[]>([]);
  useEffect(() => {
    setWireTraceListener(entry => setTraces(prev => [entry, ...prev].slice(0, 60)));
    return () => setWireTraceListener(null);
  }, []);

  return (
    <>
      <button className="btn btn-secondary trace-toggle" aria-haspopup="dialog"
        onClick={() => dialog.current?.showModal()}>
        <Terminal size={17} /> HTTP trace <span>{traces.length}</span>
      </button>
      <dialog ref={dialog} aria-labelledby="trace-title"
        onClick={e => { if (e.target === dialog.current) dialog.current?.close(); }}>
        <div className="drawer">
          <div className="panel-header">
            <h2 id="trace-title">HTTP trace</h2>
            <button className="btn btn-secondary btn-sm" disabled={!traces.length}
              onClick={() => setTraces([])}><Trash2 size={15} />Clear</button>
            <button aria-label="Close trace" onClick={() => dialog.current?.close()}><X size={20} /></button>
          </div>
          {!traces.length && <p>Run a scenario to see its requests and responses here.</p>}
          {traces.map(entry => <Request key={entry.id} entry={entry} />)}
        </div>
      </dialog>
    </>
  );
}
