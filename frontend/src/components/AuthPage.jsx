import { useState } from 'react';
import { authApi } from '../api.js';
import Notice from './Notice.jsx';
import BrandMark from './BrandMark.jsx';
import { BRAND } from '../brand.js';
import { Clock, FileSpreadsheet, ShieldCheck } from 'lucide-react';

const MIN_PASSWORD = 8;

/** Anmelden oder neues Konto erstellen. */
export default function AuthPage({ onLoggedIn, message }) {
  const [mode, setMode] = useState('login');
  const [form, setForm] = useState({ firstName: '', lastName: '', email: '', password: '', password2: '', adminCode: '' });
  const [showAdmin, setShowAdmin] = useState(false);
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);

  const set = (name) => (e) => setForm({ ...form, [name]: e.target.value });

  async function submit(e) {
    e.preventDefault();
    setError(null);
    if (mode === 'register') {
      if (form.password.length < MIN_PASSWORD) {
        setError(`Das Passwort muss mindestens ${MIN_PASSWORD} Zeichen lang sein.`);
        return;
      }
      if (form.password !== form.password2) {
        setError('Die Passwörter stimmen nicht überein.');
        return;
      }
    }
    setBusy(true);
    try {
      const user =
        mode === 'login'
          ? await authApi.login(form.email, form.password)
          : await authApi.register({
              firstName: form.firstName,
              lastName: form.lastName,
              email: form.email,
              password: form.password,
              adminCode: showAdmin ? form.adminCode : '',
            });
      onLoggedIn(user);
    } catch (err) {
      setError(err.message);
    } finally {
      setBusy(false);
    }
  }

  function switchMode(next) {
    setMode(next);
    setError(null);
  }

  return (
    <div className="auth-split">
      <section className="auth-hero" aria-hidden="true">
        <BrandMark height={96} inverted large />
        <div className="auth-hero-body">
          <h2>{BRAND.tagline}</h2>
          <ul className="auth-features">
            <li>
              <Clock size={18} /> Arbeitszeit in Sekunden buchen – auch am Handy
            </li>
            <li>
              <FileSpreadsheet size={18} /> Monatsnachweise als Excel und PDF
            </li>
            <li>
              <ShieldCheck size={18} /> Jeder sieht nur seine eigenen Daten
            </li>
          </ul>
        </div>
        <p className="auth-hero-foot">© {new Date().getFullYear()} {BRAND.company}</p>
      </section>

      <div className="auth-panel">
      <div className="auth-card">
        <div className="auth-mobile-brand">
          <BrandMark height={56} />
        </div>
        <h1 className="auth-title">{mode === 'login' ? 'Willkommen zurück' : 'Konto erstellen'}</h1>
        <p className="auth-subtitle">
          {mode === 'login' ? 'Melde dich mit deiner E-Mail-Adresse an.' : 'Registriere dich in wenigen Sekunden.'}
        </p>

        <div className="segmented" role="tablist">
          <button role="tab" aria-selected={mode === 'login'} className={mode === 'login' ? 'active' : ''} onClick={() => switchMode('login')}>
            Anmelden
          </button>
          <button role="tab" aria-selected={mode === 'register'} className={mode === 'register' ? 'active' : ''} onClick={() => switchMode('register')}>
            Konto erstellen
          </button>
        </div>

        {message && !error && <Notice type="info">{message}</Notice>}
        {error && <Notice type="error">{error}</Notice>}

        <form className="form" onSubmit={submit}>
          {mode === 'register' && (
            <div className="grid-2">
              <label>
                Vorname
                <input value={form.firstName} onChange={set('firstName')} required autoComplete="given-name" />
              </label>
              <label>
                Nachname
                <input value={form.lastName} onChange={set('lastName')} required autoComplete="family-name" />
              </label>
            </div>
          )}
          <label>
            E-Mail
            <input type="email" value={form.email} onChange={set('email')} required autoComplete="email" />
          </label>
          <label>
            Passwort
            <input
              type="password"
              value={form.password}
              onChange={set('password')}
              required
              autoComplete={mode === 'login' ? 'current-password' : 'new-password'}
            />
          </label>
          {mode === 'register' && (
            <>
              <label>
                Passwort wiederholen
                <input type="password" value={form.password2} onChange={set('password2')} required autoComplete="new-password" />
              </label>
              <p className="hint small">Mindestens {MIN_PASSWORD} Zeichen.</p>

              <label className="checkbox">
                <input type="checkbox" checked={showAdmin} onChange={(e) => setShowAdmin(e.target.checked)} />
                <span>Ich bin Vorgesetzte/r und habe einen Admin-Code</span>
              </label>
              {showAdmin && (
                <label>
                  Admin-Code
                  <input type="password" value={form.adminCode} onChange={set('adminCode')} required autoComplete="off" />
                  <span className="hint small">Mit dem Code bekommst du Zugriff auf die Daten aller Mitarbeiter.</span>
                </label>
              )}
            </>
          )}
          <button type="submit" className="btn primary block" disabled={busy}>
            {busy ? 'Bitte warten …' : mode === 'login' ? 'Anmelden' : 'Konto erstellen'}
          </button>
        </form>
      </div>
      </div>
    </div>
  );
}
