import { mechanics } from './plan';
import { time, type Inspection } from './inspect';

export function EventTrail({ data }: { data: Inspection }) {
  return (
    <div className="event-trail">
      <h3>Outbox → Kafka → audit</h3>
      <p>{mechanics.relay[2]}</p>
      <small>Backend design · Lease state and publish time are not exposed by the API.</small>
      {!!data.missing.length && <p className="banner banner-info">Awaiting confirmation of {data.missing.join(', ')}</p>}
      {!data.events.length && <p>{data.payment ? 'No consumed events returned yet.' : 'Direct wallet transfers do not emit payment events.'}</p>}
      {data.events.map(event => {
        const delay = Date.parse(event.consumedAt) - Date.parse(event.eventOccurredAt);
        return (
          <section key={event.eventId}>
            <strong>{event.eventType}</strong>
            <p>Attempt {event.attemptNumber} · {event.paymentStatus} · {event.topic}</p>
            <p>Partition {event.kafkaPartition ?? '—'} · Offset {event.kafkaOffset ?? '—'}</p>
            {Number.isFinite(delay) && (
              <p>Occurred {time(event.eventOccurredAt)} → consumed {time(event.consumedAt)} UTC · {delay} ms</p>
            )}
            <code>{event.eventId}</code>
          </section>
        );
      })}
      <p>{mechanics.consume[2]}</p>
    </div>
  );
}
