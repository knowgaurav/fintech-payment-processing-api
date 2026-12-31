import { Check, ChevronDown, Clock3, GitBranch } from 'lucide-react';
import { Request } from '../components/WireInspector';
import { mechanics, plan } from './plan';
import { sequence, type Step } from './sequence';
import type { Inspection } from './inspect';
import type { Scenario } from '../simulator/scenarios';

export function FlowSequence({ data, scenario }: { data: Inspection; scenario: Scenario }) {
  const preview = !data.calls.length;
  const steps: Step[] = preview ? plan(scenario).map(phase => ({ phase })) : sequence(data);
  return (
    <section className="panel sequence">
      <h2>{preview ? 'Planned sequence' : 'Execution sequence'}</h2>
      <p>{preview ? 'Expand a step to see the backend logic.' : 'Requests in send order. Event delivery runs asynchronously.'}</p>
      <ol>
        {steps.map(({ phase, call, result, note }, i) => {
          const [label, service, description] = mechanics[phase];
          const design = phase === 'relay' || result === 'Unverified';
          const rejected = (call && (call.status >= 400 || !call.status)) || phase === 'error';
          const pending = result === 'Pending';
          const tone = preview || design ? '' : rejected ? 'rejected' : pending ? 'waiting' : 'observed';
          return (
            <li className={tone} key={call?.id ?? phase + i}>
              <details>
                <summary>
                  <span className="marker">{preview ? i + 1 : design ? <GitBranch size={15} /> :
                    pending ? <Clock3 size={16} /> : rejected ? '!' : <Check size={15} />}</span>
                  <span className="step-name">{label}<small>{note || service}</small></span>
                  {result && <span className="step-result">{result}</span>}
                  <ChevronDown size={15} />
                </summary>
                <div className="step-body">
                  <code>{service}</code>
                  <p>{description}</p>
                  {call && <Request entry={call} />}
                </div>
              </details>
            </li>
          );
        })}
      </ol>
    </section>
  );
}
