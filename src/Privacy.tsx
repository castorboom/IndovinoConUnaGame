import type { ReactNode } from 'react';
import { Screen } from './party/ui';

const EMAIL = 'scrivialoris@gmail.com';

function Section({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section className="mt-7">
      <h2 className="text-xl font-bold">{title}</h2>
      <div className="mt-2 space-y-3">{children}</div>
    </section>
  );
}

const List = ({ children }: { children: ReactNode }) => <ul className="list-disc space-y-2 pl-5">{children}</ul>;

function Out({ href, children }: { href: string; children: ReactNode }) {
  return (
    <a href={href} target="_blank" rel="noopener noreferrer" className="underline">
      {children}
    </a>
  );
}

/** Informativa unica per il sito e per l'app Android: il suo indirizzo è nella scheda di Google Play. */
export default function Privacy() {
  return (
    <Screen back="/">
      <h1 className="text-3xl font-extrabold">Informativa sulla privacy</h1>
      <p className="mt-2 text-line">
        Vale per il sito indovinoconuna.it e per l'app Android «L'Indovino con Una!» su telefono, tablet e TV. Ultimo
        aggiornamento: 19 dicembre 2026.
      </p>

      <Section title="In breve">
        <p>
          Per giocare non servono registrazione, email o numero di telefono. Il gioco è gratuito, non ha pubblicità e non
          vende i tuoi dati. Nelle partite online servono solo il nome e l'avatar che scegli: può essere un soprannome.
        </p>
      </Section>

      <Section title="Chi è il responsabile">
        <p>
          Il titolare del trattamento è Loris, sviluppatore del gioco. Per qualunque domanda o richiesta scrivi a{' '}
          <a href={`mailto:${EMAIL}`} className="underline">
            {EMAIL}
          </a>
          .
        </p>
      </Section>

      <Section title="Dati delle partite online">
        <p>Quando ospiti una partita online o vi partecipi, sul server di gioco (Google Firebase) vengono salvati:</p>
        <List>
          <li>il nome e l'avatar che hai scelto, visibili a chi è nella stessa stanza;</li>
          <li>le tue risposte, il momento in cui le dai e il punteggio;</li>
          <li>un identificativo casuale creato per il tuo dispositivo, che non contiene il tuo nome né la tua email.</li>
        </List>
        <p>
          Questi dati servono solo a far funzionare la partita che hai chiesto. Si cancellano quando chi ospita chiude la
          stanza; se non la chiude, restano finché lo stesso codice viene riusato per un'altra partita o finché non ne
          chiedi la cancellazione. La partita in presenza e il gioco da soli non salvano nomi o risposte sul server.
        </p>
      </Section>

      <Section title="Dati che restano sul tuo dispositivo">
        <p>
          Nome, avatar, preferenze, partite in corso e statistiche personali sono salvati sul dispositivo. Li elimini
          cancellando i dati del sito o dell'app, oppure disinstallando l'app.
        </p>
      </Section>

      <Section title="Contatori delle canzoni">
        <p>
          Per regolare la difficoltà contiamo quante volte ogni canzone viene giocata e indovinata. Sono totali per canzone:
          non dicono chi ha giocato.
        </p>
      </Section>

      <Section title="Funzioni dell'app Android">
        <List>
          <li>
            <strong>Partite vicine.</strong> Mentre una stanza online è in attesa, l'app annuncia sulla rete locale il codice
            della stanza e il nome del dispositivo, così gli altri possono entrare con un tocco.
          </li>
          <li>
            <strong>Codice QR.</strong> Lo scanner è quello di Google Play Services. L'app non chiede l'accesso alla
            fotocamera e riceve solo il testo del codice, non le immagini.
          </li>
          <li>L'app non usa la posizione, i contatti o il microfono, e non contiene Google Analytics.</li>
        </List>
      </Section>

      <Section title="Cookie e statistiche del sito">
        <p>
          Sul sito Google Analytics misura le visite solo se lo accetti nel banner dei cookie. Puoi rifiutare: il gioco
          funziona allo stesso modo.
        </p>
      </Section>

      <Section title="Servizi esterni">
        <p>
          Come ogni servizio su Internet, questi fornitori ricevono dati tecnici come l'indirizzo IP e il tipo di
          dispositivo quando il gioco li contatta. Alcuni possono trattarli fuori dall'Unione Europea, con le garanzie
          descritte nelle loro informative.
        </p>
        <List>
          <li>
            <Out href="https://policies.google.com/privacy">Google</Out>: Firebase (partite online e catalogo), scanner dei
            QR e, sul sito e col tuo consenso, Analytics.
          </li>
          <li>
            <Out href="https://www.apple.com/it/legal/privacy/">Apple</Out>: anteprime audio, copertine e ricerca dei brani.
          </li>
          <li>
            <Out href="https://vercel.com/legal/privacy-policy">Vercel</Out>: ospita il sito.
          </li>
          <li>
            <Out href="https://www.cookieyes.com/privacy-policy/">CookieYes</Out>: banner dei cookie del sito.
          </li>
        </List>
      </Section>

      <Section title="Perché possiamo usarli">
        <p>
          I dati di gioco servono a fornirti la partita che chiedi. I dati tecnici e i contatori servono al legittimo
          interesse di far funzionare e migliorare il gioco in sicurezza. Le statistiche del sito si basano sul tuo consenso.
        </p>
      </Section>

      <Section title="I tuoi diritti">
        <p>
          Puoi chiedere di vedere, correggere o cancellare i tuoi dati, limitarne l'uso, opporti o riceverne una copia,
          scrivendo all'indirizzo qui sopra. Per trovarli indica il codice della stanza e il nome usato: il server non sa chi
          sei. Puoi anche rivolgerti al <Out href="https://www.garanteprivacy.it/">Garante per la protezione dei dati personali</Out>.
        </p>
      </Section>

      <Section title="Minori">
        <p>
          Il gioco non è rivolto in modo specifico ai bambini. Chi ha meno di 14 anni dovrebbe giocare con un genitore e usare
          un soprannome.
        </p>
      </Section>

      <Section title="Modifiche">
        <p>Se cambia qualcosa aggiorniamo questa pagina e la data in alto.</p>
      </Section>
    </Screen>
  );
}
