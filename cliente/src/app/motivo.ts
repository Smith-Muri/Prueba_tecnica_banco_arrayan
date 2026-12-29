import { AbstractControl, ValidationErrors } from '@angular/forms';

/** La misma regla está en Motivo.java. El servidor decide; aquí solo se avisa antes. */
export const MOTIVO_MINIMO = 10;
export const MOTIVO_MAXIMO = 200;

/** Cuenta caracteres, no unidades UTF-16: un emoji vale uno, igual que en el servidor. */
export function largoDelMotivo(texto: string): number {
  return [...texto.trim()].length;
}

export function motivoValido(control: AbstractControl<string>): ValidationErrors | null {
  const largo = largoDelMotivo(control.value);
  return largo < MOTIVO_MINIMO || largo > MOTIVO_MAXIMO ? { largo } : null;
}
