import { DatePipe } from '@angular/common';
import {
  afterNextRender,
  Component,
  computed,
  DestroyRef,
  ElementRef,
  inject,
  Injector,
  input,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';

import { Cobro, CobrosApi, Orden, rechazoDelBanco } from './cobros-api';
import { largoDelMotivo, MOTIVO_MAXIMO, MOTIVO_MINIMO, motivoValido } from './motivo';

export const SEGUNDOS_PARA_ARREPENTIRSE = 10;
/** Tiempo reservado para que la orden viaje y llegue antes de la hora límite. */
const MARGEN_DE_ENVIO = 2;

/** orden: la que confirmó el Banco. revisar: hubo un envío y la lista puede haber cambiado. */
export interface Cierre {
  orden: Orden | null;
  revisar: boolean;
}

@Component({
  selector: 'app-detener-cobro',
  imports: [ReactiveFormsModule, DatePipe],
  templateUrl: './detener-cobro.html',
  styleUrl: './detener-cobro.css',
  host: { '(window:beforeunload)': 'avisarAlSalir($event)' },
})
export class DetenerCobro {
  readonly cobro = input.required<Cobro>();
  /** Milisegundos que el reloj del Banco va adelante del reloj de este equipo. */
  readonly desfase = input.required<number>();
  readonly cerrado = output<Cierre>();

  private readonly api = inject(CobrosApi);
  private readonly injector = inject(Injector);
  private readonly dialogo = viewChild.required<ElementRef<HTMLDialogElement>>('dialogo');

  protected readonly minimo = MOTIVO_MINIMO;
  protected readonly maximo = MOTIVO_MAXIMO;
  protected readonly motivo = new FormControl('', { nonNullable: true, validators: motivoValido });
  private readonly texto = toSignal(this.motivo.valueChanges, { initialValue: '' });
  protected readonly largo = computed(() => largoDelMotivo(this.texto()));

  protected readonly fase = signal<'editando' | 'espera' | 'enviando'>('editando');
  protected readonly error = signal<string | null>(null);

  private readonly ahora = signal(Date.now());
  private readonly enviaEn = signal(0);
  private temporizador?: ReturnType<typeof setTimeout>;
  private readonly cierre: Cierre = { orden: null, revisar: false };
  private yaAviso = false;

  private readonly restante = computed(
    () => Date.parse(this.cobro().horaLimite) - (this.ahora() + this.desfase()),
  );
  protected readonly vencido = computed(() => this.restante() < 0);
  /** Son 10 segundos, salvo que esperar tanto haga que la orden llegue tarde. */
  protected readonly espera = computed(() =>
    Math.max(0, Math.min(SEGUNDOS_PARA_ARREPENTIRSE, Math.floor(this.restante() / 1000) - MARGEN_DE_ENVIO)),
  );
  protected readonly esperaRecortada = computed(() => this.espera() < SEGUNDOS_PARA_ARREPENTIRSE);
  protected readonly cuenta = computed(() =>
    Math.max(0, Math.ceil((this.enviaEn() - this.ahora()) / 1000)),
  );
  protected readonly esperaInicial = signal(0);

  constructor() {
    const reloj = setInterval(() => this.ahora.set(Date.now()), 250);
    inject(DestroyRef).onDestroy(() => {
      clearInterval(reloj);
      clearTimeout(this.temporizador);
    });
    afterNextRender(() => this.dialogo().nativeElement.showModal());
  }

  protected detener(): void {
    this.ahora.set(Date.now());
    this.motivo.markAsTouched();
    if (this.motivo.invalid) {
      this.enfocar('#motivo');
      return;
    }
    if (this.vencido()) {
      return;
    }
    this.error.set(null);
    const espera = this.espera();
    if (espera === 0) {
      this.enviar();
      return;
    }
    this.esperaInicial.set(espera);
    this.enviaEn.set(this.ahora() + espera * 1000);
    this.fase.set('espera');
    this.temporizador = setTimeout(() => this.enviar(), espera * 1000);
    this.enfocar('#cancelar-envio');
  }

  protected arrepentirse(): void {
    clearTimeout(this.temporizador);
    this.fase.set('editando');
    this.enfocar('#motivo');
  }

  protected enviar(): void {
    clearTimeout(this.temporizador);
    this.fase.set('enviando');
    this.cierre.revisar = true;
    this.enfocar('#enviando');
    this.api.detener(this.cobro().cobroId, this.motivo.value.trim()).subscribe({
      next: (orden) => {
        this.cierre.orden = orden;
        this.cerrar();
      },
      error: (error: unknown) => {
        const rechazo = rechazoDelBanco(error);
        this.error.set(
          rechazo ??
            'No pudimos confirmar si el Banco recibió la orden. Vuelve a intentarlo: si ya la recibió, no se duplica.',
        );
        this.fase.set('editando');
        this.enfocar('#error-envio');
      },
    });
  }

  /** Escape cancela el envío pendiente antes que cerrar el formulario. */
  protected alPulsarEscape(evento: Event): void {
    evento.preventDefault();
    if (this.fase() === 'espera') {
      this.arrepentirse();
    } else if (this.fase() === 'editando') {
      this.cerrar();
    }
  }

  /**
   * Avisa de inmediato: el evento «close» llega después y podría cerrar un formulario recién abierto.
   * Ese evento también llama aquí, por si el navegador cierra el diálogo por su cuenta.
   */
  protected cerrar(): void {
    if (this.yaAviso) {
      return;
    }
    this.yaAviso = true;
    this.dialogo().nativeElement.close();
    this.cerrado.emit(this.cierre);
  }

  protected avisarAlSalir(evento: BeforeUnloadEvent): void {
    if (this.fase() !== 'editando') {
      evento.preventDefault();
    }
  }

  private enfocar(selector: string): void {
    afterNextRender(
      () => this.dialogo().nativeElement.querySelector<HTMLElement>(selector)?.focus(),
      { injector: this.injector },
    );
  }
}
