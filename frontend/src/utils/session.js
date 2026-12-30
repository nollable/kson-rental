// Vem som är inloggad, enligt webbläsaren.
//
// Själva inloggningen ligger i en HttpOnly-cookie som JavaScript inte kommer åt.
// I localStorage sparas bara id, namn och isAdmin, för att kunna visa rätt menyer.
// Behörigheten avgörs alltid av backenden.

const USER_KEY = 'user'

export function getStoredUser() {
  return JSON.parse(localStorage.getItem(USER_KEY))
}

export function storeUser(user) {
  localStorage.setItem(USER_KEY, JSON.stringify(user))
}

export function clearStoredUser() {
  localStorage.removeItem(USER_KEY)
}

export function isLoggedIn() {
  return localStorage.getItem(USER_KEY) !== null
}
