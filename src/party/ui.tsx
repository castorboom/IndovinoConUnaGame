import type { ReactNode } from 'react';
import { BackIcon } from '../components/icons';
import { Link } from '../lib/router';

export const LETTERS = ['A', 'B', 'C', 'D'] as const;
export const OPTION_COLORS = [
  'bg-risposta-a text-on-risposta',
  'bg-risposta-b text-on-risposta',
  'bg-risposta-c text-on-risposta-c',
  'bg-risposta-d text-on-risposta',
] as const;

export function Equalizer({ className = '' }: { className?: string }) {
  return (
    <div className={`flex items-end justify-center gap-1.5 ${className}`} aria-hidden="true">
      {[0.0, 0.35, 0.15, 0.6, 0.25, 0.5, 0.1].map((delay, i) => (
        <span key={i} className="eq-bar h-full" style={{ animationDelay: `-${delay}s` }} />
      ))}
    </div>
  );
}

export function Screen({ children, back = '/party' }: { children: ReactNode; back?: string }) {
  return (
    <main className="mx-auto flex min-h-full max-w-xl flex-col p-5 pt-[max(1.25rem,env(safe-area-inset-top))]">
      <Link href={back} className="icon-btn mb-2 self-start" aria-label="Indietro">
        <BackIcon />
      </Link>
      {children}
    </main>
  );
}

export function Notice({ children }: { children: ReactNode }) {
  return (
    <p role="alert" className="rounded-md border-2 border-errore bg-corallo-soft px-4 py-3 text-ink text-center">
      {children}
    </p>
  );
}
