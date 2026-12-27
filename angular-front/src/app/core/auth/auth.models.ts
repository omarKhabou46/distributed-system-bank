export type UserRole = 'CLIENT' | 'ADMIN';

export const USER_ROLES = {
  CLIENT: 'CLIENT' as UserRole,
  ADMIN: 'ADMIN' as UserRole,
} as const;

export interface AuthUser {
  id: string;
  username: string;
  email: string;
  firstName: string;
  lastName: string;
  fullName: string;
  roles: string[];
}
