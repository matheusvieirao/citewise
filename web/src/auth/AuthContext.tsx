import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from 'react'
import { UserManager, WebStorageStateStore, type User } from 'oidc-client-ts'

export interface AuthValue {
  user: User | null
  isLoading: boolean
  login: () => Promise<void>
  logout: () => Promise<void>
  completeLogin: () => Promise<void>
}

export const AuthContext = createContext<AuthValue | null>(null)

export function useAuth(): AuthValue {
  const value = useContext(AuthContext)
  if (!value) throw new Error('useAuth must be used inside AuthProvider')
  return value
}

function createUserManager(): UserManager {
  const origin = window.location.origin
  return new UserManager({
    authority: import.meta.env.VITE_OIDC_AUTHORITY ?? 'http://localhost:8081/realms/citewise',
    client_id: import.meta.env.VITE_OIDC_CLIENT_ID ?? 'citewise-cli',
    redirect_uri: import.meta.env.VITE_OIDC_REDIRECT_URI ?? `${origin}/callback`,
    post_logout_redirect_uri: import.meta.env.VITE_OIDC_POST_LOGOUT_REDIRECT_URI ?? `${origin}/`,
    response_type: 'code',
    scope: 'openid profile',
    userStore: new WebStorageStateStore({ store: window.sessionStorage }),
  })
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const manager = useMemo(createUserManager, [])
  const [user, setUser] = useState<User | null>(null)
  const [isLoading, setIsLoading] = useState(true)

  useEffect(() => {
    let active = true
    manager
      .getUser()
      .then((stored) => {
        if (!active) return
        setUser(stored && !stored.expired ? stored : null)
        setIsLoading(false)
      })
      .catch(() => {
        if (active) setIsLoading(false)
      })
    return () => {
      active = false
    }
  }, [manager])

  const login = useCallback(() => manager.signinRedirect(), [manager])
  const logout = useCallback(async () => {
    await manager.signoutRedirect()
    setUser(null)
  }, [manager])
  const completeLogin = useCallback(async () => {
    const signedIn = await manager.signinRedirectCallback()
    setUser(signedIn)
    setIsLoading(false)
  }, [manager])

  const value = useMemo<AuthValue>(
    () => ({ user, isLoading, login, logout, completeLogin }),
    [user, isLoading, login, logout, completeLogin],
  )
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function displayName(user: User | null): string {
  if (!user) return 'Guest'
  return String(user.profile.name ?? user.profile.preferred_username ?? user.profile.email ?? 'Signed-in user')
}
