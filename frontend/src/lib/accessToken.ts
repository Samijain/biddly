/**
 * The current access token, in memory only: never localStorage, where any injected script could copy it.
 * A page reload forgets it; features/auth/session.ts gets a new one with the refresh cookie.
 */
let accessToken: string | null = null

/**
 * Set by features/auth/session.ts. http.ts calls it when the server refuses the token; it lives here, not in
 * session.ts, because session.ts already imports http.ts and the two can't import each other.
 */
let renewer: (() => Promise<boolean>) | null = null

export function getAccessToken(): string | null {
  return accessToken
}

export function setAccessToken(token: string | null): void {
  accessToken = token
}

export function setAccessTokenRenewer(renew: () => Promise<boolean>): void {
  renewer = renew
}

/** Resolves true when there's a new access token to retry with. */
export function renewAccessToken(): Promise<boolean> {
  return renewer ? renewer() : Promise.resolve(false)
}
