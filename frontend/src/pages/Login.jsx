import { useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { Field } from '../components/Modal'
import { KeyIcon } from '../components/Icons'
import '../styles/Auth.css'
import { apiFetch, SESSION_EXPIRED_PARAM } from '../utils/api'
import { storeUser } from '../utils/session'

export default function Login() {
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState(null)
  const [submitting, setSubmitting] = useState(false)

  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const sessionExpired = searchParams.has(SESSION_EXPIRED_PARAM)

  async function handleSubmit(e) {
    e.preventDefault()
    setError(null)
    setSubmitting(true)

    try {
      const response = await apiFetch('/api/v1/auth/login', {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({ username, password }),
      })

      if (!response.ok) {
        setError('Fel användarnamn eller lösenord')
        return
      }

      const userFromBackend = await response.json()

      // Inloggningen ligger i en HttpOnly-cookie. Här sparas bara det som ska visas.
      storeUser(userFromBackend)

      navigate('/')
    } catch {
      setError('Kunde inte nå servern. Försök igen om en stund.')
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <div className="page-fade auth-page">
      <div className="auth-card">
        <div className="auth-head">
          <span className="auth-mark" aria-hidden="true">
            <KeyIcon size={26} />
          </span>
          <h1>Välkommen tillbaka</h1>
          <p>Logga in för att boka och se dina bokningar.</p>
        </div>

        <form className="auth-form" onSubmit={handleSubmit}>
          {sessionExpired && (
            <p className="notice">
              Din inloggning gäller inte längre. Logga in igen.
            </p>
          )}

          <Field
            label="Användarnamn"
            value={username}
            onChange={e => setUsername(e.target.value)}
            autoComplete="username"
            autoFocus
            required
          />
          <Field
            label="Lösenord"
            type="password"
            value={password}
            onChange={e => setPassword(e.target.value)}
            autoComplete="current-password"
            required
          />

          {error && (
            <p className="notice notice-error" role="alert">
              {error}
            </p>
          )}

          <button className="btn btn-primary btn-block" disabled={submitting}>
            {submitting ? 'Loggar in …' : 'Logga in'}
          </button>

          <p className="auth-hint">
            Bara nyfiken? Testa <code>demo123</code> / <code>demo123</code>
          </p>
        </form>

        <p className="auth-footer">
          Inget konto än? <Link to="/register">Skapa ett här</Link>
        </p>
      </div>
    </div>
  )
}
