import { Check, ChevronRight, LoaderCircle, Play, RotateCcw, X } from 'lucide-react';
import { scenarios, scenarioIds, type Scenario } from './scenarios';
import { PaymentArt } from './PaymentArt';

export interface RunState {
  id: Scenario;
  steps: string[];
  status: 'ready' | 'running' | 'complete' | 'pending' | 'failed';
  message?: string;
  ref?: string;
}

interface Props {
  run: RunState;
  locked: boolean;
  onChoose: (id: Scenario) => void;
  onRun: () => void;
}

const statusLabels = {
  ready: 'Ready to run', running: 'Running', complete: 'Passed', pending: 'Audit pending', failed: 'Failed',
};

export function GuidedScenarios({ run, locked, onChoose, onRun }: Props) {
  const selected = scenarios[run.id];
  const busy = run.status === 'running';
  return (
    <div className="guided">
      <section className="picker" aria-label="Choose a scenario">
        <h2>Scenarios</h2>
        <select className="select" aria-label="Scenario" value={run.id} disabled={busy || locked}
          onChange={event => onChoose(event.target.value as Scenario)}>
          {scenarioIds.map(id => <option key={id} value={id}>{scenarios[id].title}</option>)}
        </select>
        {scenarioIds.map(id => {
          const { title, hint, icon: Icon } = scenarios[id];
          return (
            <button key={id} disabled={busy || locked} aria-pressed={id === run.id} onClick={() => onChoose(id)}>
              <span className={`scenario-icon ${id}`}><Icon size={21} /></span>
              <span>{title}<small>{hint}</small></span>
              {id === run.id && <ChevronRight size={18} />}
            </button>
          );
        })}
      </section>
      <section className="scenario" aria-label="Selected scenario">
        <div className="cover">
          <div>
            <h2>{selected.title}</h2>
            <p>{selected.description}</p>
            <button className={`btn run ${run.status}`} disabled={busy || locked} onClick={onRun}>
              {busy ? <LoaderCircle className="spin" size={17} /> :
                run.status === 'ready' ? <Play fill="currentColor" size={15} /> : <RotateCcw size={16} />}
              {busy ? 'Running…' : run.status === 'ready' ? 'Run scenario' : 'Run again'}
            </button>
          </div>
          <PaymentArt scenario={run.id} />
        </div>
        <div className="steps">
          <div className="panel-header">
            <h2>Scenario steps</h2>
            <span role="status" className={`state ${run.status}`}>{statusLabels[run.status]}</span>
          </div>
          <ol aria-live="polite">
            {selected.steps.map(([label, hint], index) => {
              const done = index < run.steps.length;
              const state = done ? 'complete' : index === run.steps.length ? run.status : 'ready';
              return (
                <li key={label} className={state}>
                  <span aria-hidden="true">
                    {done ? <Check size={16} /> : state === 'running' ? <LoaderCircle className="spin" size={16} />
                      : state === 'failed' ? <X size={16} /> : index + 1}
                  </span>
                  <div><strong>{label}</strong>
                    <p>{run.steps[index] ?? (index === run.steps.length && run.message ? run.message : hint)}</p>
                  </div>
                </li>
              );
            })}
          </ol>
          <details className="explanation" key={run.id}>
            <summary>How it works</summary>
            <p>{selected.explanation}</p>
          </details>
        </div>
      </section>
    </div>
  );
}
