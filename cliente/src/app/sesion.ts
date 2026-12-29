import { HttpInterceptorFn } from '@angular/common/http';
import { inject, InjectionToken } from '@angular/core';

export interface Sesion {
  nombre: string;
  token: string;
  cuentaId: string;
}

/** Autenticación simulada. El cliente se elige con ?cliente=C-2; por defecto entra Laura. */
const SESIONES: Record<string, Sesion> = {
  'C-1': { nombre: 'Laura Peña', token: 'token-laura', cuentaId: 'A-10' },
  'C-2': { nombre: 'Diego Peña', token: 'token-diego', cuentaId: 'A-10' },
  'C-3': { nombre: 'Rosa Mejía', token: 'token-rosa', cuentaId: 'A-20' },
};

export const SESION = new InjectionToken<Sesion>('Sesion', {
  providedIn: 'root',
  factory: () => {
    const id = new URLSearchParams(location.search).get('cliente') ?? '';
    return Object.hasOwn(SESIONES, id) ? SESIONES[id] : SESIONES['C-1'];
  },
});

export const autenticar: HttpInterceptorFn = (solicitud, siguiente) =>
  siguiente(
    solicitud.url.startsWith('/api/')
      ? solicitud.clone({ setHeaders: { Authorization: `Bearer ${inject(SESION).token}` } })
      : solicitud,
  );
