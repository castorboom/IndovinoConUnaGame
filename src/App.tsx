import { lazy, Suspense } from 'react';
import ClassicGame from './classic/ClassicGame';
import { usePath } from './lib/router';

// La modalità Party (e con lei l'SDK Firebase) viene scaricata solo se serve.
const Party = lazy(() => import('./party/Party'));

export default function App() {
  const path = usePath();
  if (path.startsWith('/party')) {
    return (
      <Suspense fallback={<p className="m-6 text-center">Caricamento…</p>}>
        <Party path={path} />
      </Suspense>
    );
  }
  return <ClassicGame />;
}
