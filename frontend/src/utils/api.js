// Gemensam fetch för alla anrop till backenden. Sköter två saker:
//
// 1. CSRF: ändrande anrop skickar med token från cookien XSRF-TOKEN i en header.
// 2. Utgångna inloggningar: svarar backenden 401 skickas användaren till
//    inloggningssidan i stället för att sidan blir hängande på "Laddar...".

import { clearStoredUser, isLoggedIn, storeUser } from './session'

const AUTH_URL = '/api/v1/auth/'
const SAFE_METHODS = ['GET', 'HEAD', 'OPTIONS']
export const SESSION_EXPIRED_PARAM = 'utgangen'

let redirecting = false

function readCsrfToken() {
  return document.cookie
    .split('; ')
    .find(cookie => cookie.startsWith('XSRF-TOKEN='))
    ?.slice('XSRF-TOKEN='.length)
}

async function getCsrfToken() {
  // Cookien saknas vid första besöket, till exempel om någon går direkt till /login
  if (!readCsrfToken()) await fetch(AUTH_URL + 'csrf')
  return readCsrfToken() ?? ''
}

export async function apiFetch(url, options = {}) {
  const headers = new Headers(options.headers)
  const method = (options.method ?? 'GET').toUpperCase()

  if (!SAFE_METHODS.includes(method)) {
    headers.set('X-XSRF-TOKEN', await getCsrfToken())
  }

  const response = await fetch(url, { ...options, headers })

  // 401 från /auth/ (fel lösenord, inte inloggad) hanteras där anropet görs
  if (response.status === 401 && !url.startsWith(AUTH_URL)) {
    clearStoredUser()

    // Flera anrop kan få 401 samtidigt; omdirigera bara en gång
    if (!redirecting) {
      redirecting = true
      window.location.replace(`/login?${SESSION_EXPIRED_PARAM}=1`)
    }
  }

  return response
}

// Körs innan appen ritas. Stämmer av den sparade användaren mot backenden, så att
// menyn inte visar någon som inloggad efter att sessionen har gått ut.
export async function restoreSession() {
  // Rensar lösenordet som äldre versioner sparade här
  localStorage.removeItem('auth')

  if (!isLoggedIn()) return

  try {
    const response = await apiFetch(AUTH_URL + 'me', {
      signal: AbortSignal.timeout(3000),
    })
    if (response.ok) storeUser(await response.json())
    else if (response.status === 401) clearStoredUser()
  } catch {
    // Backenden svarar inte. Visa sidan ändå, nästa anrop avgör.
  }
}

export async function logout() {
  try {
    const response = await apiFetch(AUTH_URL + 'logout', { method: 'POST' })
    if (!response.ok) throw new Error('Status ' + response.status)
  } catch (err) {
    // Cookien går inte att ta bort härifrån, så säg inte att det gick bra
    console.error('Utloggningen misslyckades', err)
    alert('Kunde inte logga ut. Försök igen om en stund.')
    return
  }
  clearStoredUser()
  window.location.href = '/'
}
