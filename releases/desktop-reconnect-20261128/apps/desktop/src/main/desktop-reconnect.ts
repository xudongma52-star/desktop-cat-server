export const DESKTOP_RECONNECT_SCHEME = 'desktop-cat'

export function isDesktopReconnect(args: readonly string[]): boolean {
  return args.some(arg => /^desktop-cat:\/\/reconnect\/?$/i.test(arg))
}

/** Keep one browser authorization for repeated clicks on this computer. */
export function createDesktopReconnect(connect: () => Promise<void>, reportError: (error: unknown) => void) {
  let pending: Promise<void> | undefined
  return () => {
    if (!pending) {
      pending = Promise.resolve().then(connect).catch(reportError).finally(() => { pending = undefined })
    }
    return pending
  }
}
