import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable, timeout } from 'rxjs';

import { SESION } from './sesion';

export type Estado = 'PROGRAMADO' | 'PAGADO' | 'RECHAZADO' | 'DETENIDO';

export interface Cobro {
  cobroId: string;
  empresa: string;
  factura: string;
  fecha: string;
  valor: number;
  estado: Estado;
  puedeDetenerse: boolean;
  horaLimite: string;
}

export interface Pagina {
  cuentaTerminaEn: string;
  horaServidor: string;
  cobros: Cobro[];
  siguienteCursor: string | null;
}

export interface Orden {
  ordenId: string;
  empresa: string;
  factura: string;
  recibida: string;
  yaExistia: boolean;
  registradaPorOtroTitular: boolean;
  detenidos: { cobroId: string; fecha: string }[];
  noDetenidos: { cobroId: string; fecha: string }[];
}

const ESPERA_MAXIMA_MS = 10_000;

@Injectable({ providedIn: 'root' })
export class CobrosApi {
  private readonly http = inject(HttpClient);
  private readonly sesion = inject(SESION);

  consultar(estado: Estado | '', cursor: string | null): Observable<Pagina> {
    return this.http
      .get<Pagina>(`/api/v1/cuentas/${this.sesion.cuentaId}/cobros`, {
        params: { ...(estado && { estado }), ...(cursor && { cursor }) },
      })
      .pipe(timeout(ESPERA_MAXIMA_MS));
  }

  detener(cobroId: string, motivo: string): Observable<Orden> {
    return this.http
      .post<Orden>(`/api/v1/cobros/${cobroId}/ordenes-no-pago`, { motivo })
      .pipe(timeout(ESPERA_MAXIMA_MS));
  }
}

/** Explicación del Banco cuando rechazó la solicitud; null si no se sabe si la recibió. */
export function rechazoDelBanco(error: unknown): string | null {
  const esRechazo = error instanceof HttpErrorResponse && error.status >= 400 && error.status < 500;
  return esRechazo ? (error.error?.detail ?? 'El Banco no aceptó la solicitud.') : null;
}
