import { Modal } from '../components/Modal';
import { NoteIcon, ThumbIcon, VolumeIcon } from '../components/icons';
import { Link } from '../lib/router';
import { MAX_GUESSES, type Stats } from './game';

export type ModalName = 'howto' | 'stats' | 'about' | 'thanks';

const INSTAGRAM = 'https://www.instagram.com/il_laurice.exe/';

function Instagram() {
  return (
    <a href={INSTAGRAM} target="_blank" rel="noopener noreferrer" className="inline-flex items-center gap-2">
      <img src="/iglogo.svg" alt="" width="24" height="24" /> @il_laurice.exe
    </a>
  );
}

export function HowToPlay({ onClose }: { onClose: () => void }) {
  const rows = [
    { icon: <NoteIcon />, text: 'Indovina la canzone ascoltando solo una piccola parte.' },
    { icon: <VolumeIcon />, text: 'I tentativi sbagliati o saltati sbloccano la parte successiva del brano.' },
    { icon: <ThumbIcon />, text: 'Indovina nel minor numero di tentativi possibile e condividi il tuo punteggio.' },
  ];
  return (
    <Modal title="Come giocare" onClose={onClose}>
      <ul className="space-y-5">
        {rows.map((row) => (
          <li key={row.text} className="flex items-center gap-4">
            <span className="text-line">{row.icon}</span>
            <p>{row.text}</p>
          </li>
        ))}
      </ul>
      <div className="mt-6 flex justify-center">
        <button type="button" className="btn btn-brand" onClick={onClose}>
          Inizia
        </button>
      </div>
      <p className="mt-4 text-center text-xs text-line">
        Le anteprime audio e le copertine sono fornite da{' '}
        <a href="https://www.apple.com/it/legal/privacy/" target="_blank" rel="noopener noreferrer" className="underline">
          Apple Music
        </a>
        .
      </p>
    </Modal>
  );
}

export function StatsModal({ stats, onClose }: { stats: Stats; onClose: () => void }) {
  const wins = stats.wins.reduce((a, b) => a + b, 0);
  const played = wins + stats.fails;
  const columns = [...stats.wins.map((n, i) => ({ label: `${i + 1}°`, value: n, win: true })), { label: '✕', value: stats.fails, win: false }];
  const max = Math.max(1, ...columns.map((c) => c.value));
  return (
    <Modal title="Statistiche" onClose={onClose}>
      <div className="flex justify-between" role="img" aria-label={`Vittorie per tentativo su ${MAX_GUESSES} tentativi`}>
        {columns.map((c) => (
          <div key={c.label} className="flex w-9 flex-col items-center">
            <span className="text-xs">{c.value}</span>
            <div className="flex h-32 w-full items-end">
              <div
                className={`w-full rounded-t ${c.win ? 'bg-positive' : 'bg-negative'}`}
                style={{ height: `${(c.value / max) * 100}%`, minHeight: c.value ? 4 : 0 }}
              />
            </div>
            <span className="pt-1 text-xs text-line">{c.label}</span>
          </div>
        ))}
      </div>
      <dl className="mt-4 flex justify-between text-center">
        {[
          ['Partite', played],
          ['Vittorie', wins],
          ['Percentuale di vittoria', `${played ? Math.round((wins / played) * 100) : 0}%`],
        ].map(([label, value]) => (
          <div key={label} className="flex-1">
            <dd className="text-xl font-semibold">{value}</dd>
            <dt className="text-sm text-line">{label}</dt>
          </div>
        ))}
      </dl>
    </Modal>
  );
}

export function About({ onClose }: { onClose: () => void }) {
  const links: [string, string][] = [
    ['Apple Music', 'https://performance-partners.apple.com/search-api'],
    ['Firebase', 'https://firebase.google.com/'],
    ['React', 'https://react.dev/'],
    ['Vite', 'https://vite.dev/'],
    ['Tailwind', 'https://tailwindcss.com'],
  ];
  return (
    <Modal title="L'Indovino con Una! - Music Game" onClose={onClose}>
      <div className="space-y-3 text-center">
        <p>L'Indovino con Una!, indovina i più grandi successi italiani.</p>
        <p>Indovina la canzone con il minor numero di tentativi: gioca, ascolta e divertiti!</p>
        <p className="py-2">
          <Instagram />
        </p>
      </div>
      <p className="mt-2 text-sm text-line">
        Piattaforme utilizzate:{' '}
        {links.map(([name, href], i) => (
          <span key={name}>
            {i > 0 && ', '}
            <a href={href} target="_blank" rel="noopener noreferrer" className="underline">
              {name}
            </a>
          </span>
        ))}
      </p>
      <p className="mt-3 text-xs text-line">
        Sviluppatori:{' '}
        <a href="https://github.com/castorboom" target="_blank" rel="noopener noreferrer" className="underline">
          Loris Castorani @ GitHub.com
        </a>
      </p>
      <p className="mt-3 text-xs text-line">
        <Link href="/privacy" className="underline">
          Informativa sulla privacy
        </Link>
      </p>
    </Modal>
  );
}

export function Thanks({ onClose }: { onClose: () => void }) {
  return (
    <Modal title="Grazie!" onClose={onClose}>
      <div className="space-y-3 text-center">
        <p>Grazie per giocare a "L'Indovino con Una!"</p>
        <p>
          Hai qualche domanda o riscontri qualche bug? <br />
          Scrivimi su Instagram!
        </p>
        <p>
          <Instagram />
        </p>
      </div>
    </Modal>
  );
}
