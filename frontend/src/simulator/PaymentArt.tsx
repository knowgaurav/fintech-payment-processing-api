import { ArrowLeftRight, Check, Copy, RotateCcw, ShieldAlert } from 'lucide-react';
import type { Scenario } from './scenarios';

const symbols = { settlement: Check, retry: RotateCcw, replay: Copy, rollback: ShieldAlert, burst: ArrowLeftRight };

export function PaymentArt({ scenario }: { scenario: Scenario }) {
  const Symbol = symbols[scenario];
  return (
    <svg className="payment-art" viewBox="0 0 252 182" aria-hidden="true" fill="none">
      <defs>
        <linearGradient id="card" x1="0" y1="0" x2="1" y2="1">
          <stop stopColor="#ADA8FF" /><stop offset="1" stopColor="#6254EC" />
        </linearGradient>
        <pattern id="dots" width="13" height="13" patternUnits="userSpaceOnUse">
          <circle cx="2" cy="2" r="1" fill="#ada8ff" opacity=".25" />
        </pattern>
      </defs>
      <rect width="252" height="182" fill="url(#dots)" />
      <path d="M39 89C-27 165 123 203 218 102C281 33 204 5 132 38"
        stroke="#bcbaff" strokeWidth="1.6" strokeDasharray="4 6" />
      <g transform="rotate(10 138 85)">
        <rect x="72" y="39" width="142" height="92" rx="12" fill="#36337B" stroke="#9e99ff" />
        <path d="M73 60H213V76H73Z" fill="#161744" />
      </g>
      <g transform="rotate(-12 114 88)">
        <rect x="32" y="40" width="155" height="100" rx="13" fill="url(#card)" stroke="#d1d2ff" strokeWidth="1.5" />
        <path d="M85 140Q163 108 151 40H175Q187 40 187 52V128Q187 140 175 140Z" fill="#5347db" opacity=".32" />
        <rect x="49" y="59" width="26" height="19" rx="4" fill="#ffe3a2" />
        <path d="M49 68H56M68 68H75M56 59V78M68 59V78" stroke="#c1925c" />
        <path d="M51 99H68M80 99H97M109 99H126M138 99H155M51 119H92" stroke="#efedff" strokeWidth="5" strokeLinecap="round" />
      </g>
      <circle cx="181" cy="120" r="30" fill="#191b45" />
      <circle cx="181" cy="120" r="24" fill="#74ebcc" stroke="#beffec" strokeWidth="2" />
      <Symbol x="168" y="107" size={26} stroke="#133a43" strokeWidth={3} />
      <path d="M39 20V36M31 28H47M224 133V145M218 139H230" stroke="#fff" strokeWidth="2.5" strokeLinecap="round" />
    </svg>
  );
}
