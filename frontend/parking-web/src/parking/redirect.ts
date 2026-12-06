/** Leaves the app for another site (the PSP checkout). A module of its own so tests can mock it. */
export function redirectTo(url: string): void {
  window.location.assign(url)
}
