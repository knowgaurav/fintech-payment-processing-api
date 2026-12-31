import { useState } from 'react';
import { GitBranch, ListChecks, SlidersHorizontal } from 'lucide-react';
import { GuidedScenarios, type RunState } from '../simulator/GuidedScenarios';
import { describeError, readRecord, type SimulatorProps } from '../simulator/model';
import { PaymentControls } from '../simulator/PaymentControls';
import { PaymentForm } from '../simulator/PaymentForm';
import { PaymentRecord } from '../simulator/PaymentRecord';
import { runScenario } from '../simulator/runScenario';
import type { Scenario } from '../simulator/scenarios';
import { usePayment } from '../simulator/usePayment';
import { inspect } from '../technical/inspect';
import { TechnicalView } from '../technical/TechnicalView';
import { useFlowLog } from '../technical/useFlowLog';
import { Notice } from './Status';

const initial: RunState = { id: 'settlement', steps: [], status: 'ready' };
const modes = [
  ['Guided', ListChecks, 'Choose a scenario and follow each step as it runs.'],
  ['Manual', SlidersHorizontal, 'Create a payment and control each step yourself.'],
  ['Technical', GitBranch, 'Trace requests, database changes and event delivery.'],
] as const;

export function SimulatorView(props: SimulatorProps) {
  const [mode, setMode] = useState<string>('Guided');
  const [run, setRun] = useState(initial);
  const log = useFlowLog();
  const payment = usePayment(props, log.api, log.markManual);
  const [reading, setReading] = useState(false);
  const busy = run.status === 'running' || payment.busy || reading;

  function choose(id: Scenario) {
    if (run.id === id && !log.manual) return;
    setRun({ ...initial, id });
    log.reset();
    payment.setFeedback(null);
  }

  async function start() {
    log.reset();
    setRun({ ...initial, id: run.id, status: 'running' });
    payment.setFeedback(null);
    payment.setRecord(null);
    try {
      const result = await runScenario(run.id, {
        ...props, api: log.api,
        completeStep: step => setRun(prev => ({ ...prev, steps: [...prev.steps, step] })),
      });
      payment.setRecord(result.record);
      setRun(prev => ({
        ...prev, status: result.pending ? 'pending' : 'complete',
        message: result.pending, ref: result.record?.details.payment.paymentReference,
      }));
    } catch (error) {
      setRun(prev => ({ ...prev, status: 'failed', message: describeError(error) }));
    }
  }

  async function refresh(ref: string) {
    setReading(true);
    try {
      const record = await readRecord(ref, log.api);
      payment.setRecord(record);
      payment.setFeedback(null);
      if (run.status === 'pending' && run.ref === ref && !log.manual) {
        const { expectedEvents } = inspect(log.calls);
        const count = expectedEvents.length;
        const received = new Set(record.events.filter(e => e.paymentReference === ref).map(e => String(e.eventType)));
        if (count && record.events.length === count && expectedEvents.every(type => received.has(type))) {
          setRun(prev => ({ ...prev, status: 'complete', message: undefined,
            steps: [...prev.steps, count + (count === 1 ? ' event' : ' events') + ' recorded in the Kafka audit.'] }));
        }
      }
    } catch (err) {
      payment.setFeedback({ kind: 'error', text: describeError(err) });
    } finally {
      setReading(false);
    }
  }

  return (
    <div className="workspace">
      <div className="stage-header">
        <div>
          <h1>Payment simulator</h1>
          <p>{modes.find(([name]) => name === mode)?.[2]}</p>
        </div>
        <div className="switcher simulator-modes" role="group" aria-label="Simulation mode">
          {modes.map(([name, Icon]) => (
            <button key={name} aria-pressed={mode === name} onClick={() => setMode(name)}>
              <Icon size={16} />{name}
            </button>
          ))}
        </div>
      </div>
      {(mode !== 'Guided' || run.ref === payment.record?.details.payment.paymentReference) && <Notice feedback={payment.feedback} dismiss={() => payment.setFeedback(null)} />}
      {mode === 'Guided' && (
        <GuidedScenarios run={run} locked={payment.busy || reading} onRun={start} onChoose={choose} />
      )}
      <div hidden={mode !== 'Manual'}>
        <div className="two-col">
          <PaymentForm accounts={props.accounts} create={payment.create} busy={busy} />
          <PaymentControls accounts={props.accounts} actions={{ ...payment, busy }} />
        </div>
      </div>
      {mode === 'Technical' && (
        <TechnicalView run={run} choose={choose} start={start} busy={busy} calls={log.calls}
          manual={log.manual} refresh={refresh} />
      )}
      {mode !== 'Technical' && (mode === 'Manual' || run.ref === payment.record?.details.payment.paymentReference) &&
        <PaymentRecord {...payment} busy={busy} />}
    </div>
  );
}
