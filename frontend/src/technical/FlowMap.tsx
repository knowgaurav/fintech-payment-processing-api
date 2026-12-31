import { ArrowRight, Database, Globe, Layers, ListChecks, Radio, Server } from 'lucide-react';

const paymentPath = [
  [Globe, 'Client', 'HTTP request'],
  [Server, 'Spring Boot', 'Validation'],
  [Database, 'MySQL', 'Atomic writes'],
  [Layers, 'Outbox', 'Event relay'],
  [Radio, 'Kafka', 'Delivery'],
  [ListChecks, 'Audit', 'Deduplication'],
] as const;
const transferPath = [
  [Globe, 'Client', 'Parallel requests'],
  [Server, 'Spring Boot', 'Account order'],
  [Database, 'MySQL', 'Row locks'],
  [Layers, 'Ledger', 'Debit + credit'],
  [ListChecks, 'Balances', 'Reconciliation'],
] as const;

export function FlowMap({ direct }: { direct: boolean }) {
  const path = direct ? transferPath : paymentPath;
  return (
    <ol className="flow-map" aria-label="Backend architecture">
      {path.map(([Icon, name, action], index) => (
        <li key={name}>
          <Icon size={21} />
          <strong>{name}</strong>
          <span>{action}</span>
          {index < path.length - 1 && <ArrowRight size={16} />}
        </li>
      ))}
    </ol>
  );
}
