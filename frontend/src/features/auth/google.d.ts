/** The small part of Google Identity Services (https://accounts.google.com/gsi/client) that Biddly uses. */
interface GoogleCredentialResponse {
  /** The ID token: a JWT signed by Google, for our client ID only. */
  credential: string
}

interface GoogleAccountsId {
  initialize(options: { client_id: string; callback: (response: GoogleCredentialResponse) => void }): void
  renderButton(
    parent: HTMLElement,
    options: { theme?: 'outline' | 'filled_blue'; size?: 'large' | 'medium'; text?: 'signin_with' | 'continue_with'; width?: number },
  ): void
}

interface Window {
  google?: { accounts: { id: GoogleAccountsId } }
}
