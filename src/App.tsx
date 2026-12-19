import { lazy, Suspense } from 'react';
import ClassicGame from './classic/ClassicGame';
import { usePath } from './lib/router';

// La modalità Party (e con lei l'SDK Firebase) viene scaricata solo se serve.
const Party = lazy(() => import('./party/Party'));
// Il backoffice non pesa mai sul gioco: si scarica solo aprendo /admin.
const Admin = lazy(() => import('./admin/Admin'));
const Privacy = lazy(() => import('./Privacy'));

export default function App() {
  const path = usePath();
  if (path === '/admin' || path.startsWith('/admin/')) {
    return (
      <Suspense fallback={<p className="m-6 text-center">Caricamento…</p>}>
        <Admin />
      </Suspense>
    );
  }
  if (path.startsWith('/party')) {
    return (
      <Suspense fallback={<p className="m-6 text-center">Caricamento…</p>}>
        <Party path={path} />
      </Suspense>
    );
  }
  if (path === '/privacy' || path === '/privacy/') {
    return (
      <Suspense fallback={<p className="m-6 text-center">Caricamento…</p>}>
        <Privacy />
      </Suspense>
    );
  }
  return <ClassicGame />;
}
