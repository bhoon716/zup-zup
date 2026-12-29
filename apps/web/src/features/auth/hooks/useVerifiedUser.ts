import { useAuthStore } from "../store/useAuthStore";

export function useVerifiedUser() {
  return useAuthStore((state) => (state.isAuthenticated ? state.user : null));
}
