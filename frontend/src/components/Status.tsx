import { X } from 'lucide-react';

export function pillClass(status: string) {
  return `pill pill-${status.toLowerCase()}`;
}

interface NoticeProps {
  feedback: { kind: 'info' | 'error' | 'success'; text: string } | null;
  dismiss: () => void;
}

export function Notice({ feedback, dismiss }: NoticeProps) {
  if (!feedback) return null;
  return (
    <div className={`banner banner-${feedback.kind}`} role="status">
      <span>{feedback.text}</span>
      <button aria-label="Dismiss" onClick={dismiss}><X size={18} /></button>
    </div>
  );
}
