import { CurrencyPipe, DatePipe } from '@angular/common';
import { afterNextRender, Component, computed, ElementRef, inject, Injector, signal, viewChild } from '@angular/core';
import { Subscription } from 'rxjs';

import { Cobro, CobrosApi, Estado, Orden, Pagina } from './cobros-api';
import { Cierre, DetenerCobro } from './detener-cobro';

const NOMBRES: Record<Estado, string> = {
  PROGRAMADO: 'Programado',
  PAGADO: 'Pagado',
  RECHAZADO: 'Rechazado por falta de saldo',
  DETENIDO: 'Detenido',
};

@Component({
  selector: 'app-cobros',
  imports: [CurrencyPipe, DatePipe, DetenerCobro],
  templateUrl: './cobros.html',
  styleUrl: './cobros.css',
})
export class Cobros {
  private readonly api = inject(CobrosApi);
  private readonly injector = inject(Injector);
  private readonly tituloLista = viewChild.required<ElementRef<HTMLElement>>('tituloLista');
  private readonly mensajeResultado = viewChild<ElementRef<HTMLElement>>('mensajeResultado');

  protected readonly nombres = NOMBRES;
  protected readonly estados = Object.keys(NOMBRES) as Estado[];

  protected readonly filtro = signal<Estado | ''>('');
  /** Cursores de las páginas recorridas; el último es el de la página actual. */
  private readonly cursores = signal<(string | null)[]>([null]);
  protected readonly numeroPagina = computed(() => this.cursores().length);

  protected readonly pagina = signal<Pagina | null>(null);
  protected readonly carga = signal<'cargando' | 'lista' | 'error'>('cargando');
  protected readonly anuncio = computed(() => {
    if (this.carga() === 'cargando') return 'Cargando cobros';
    const total = this.pagina()?.cobros.length ?? 0;
    return this.carga() === 'error' || total === 0
      ? ''
      : `Página ${this.numeroPagina()}, ${total} ${total === 1 ? 'cobro' : 'cobros'}`;
  });

  protected readonly seleccionado = signal<Cobro | null>(null);
  protected readonly orden = signal<Orden | null>(null);
  protected desfase = 0;

  private consulta?: Subscription;

  constructor() {
    this.cargar();
  }

  protected cargar(alTerminar?: () => void): void {
    this.consulta?.unsubscribe();
    this.carga.set('cargando');
    this.consulta = this.api.consultar(this.filtro(), this.cursores().at(-1) ?? null).subscribe({
      next: (pagina) => {
        this.desfase = Date.parse(pagina.horaServidor) - Date.now();
        this.pagina.set(pagina);
        this.carga.set('lista');
        alTerminar?.();
      },
      error: () => {
        this.pagina.set(null);
        this.carga.set('error');
      },
    });
  }

  protected filtrar(estado: string): void {
    this.filtro.set(estado as Estado | '');
    this.cursores.set([null]);
    this.cargar();
  }

  protected siguiente(cursor: string): void {
    this.cursores.update((c) => [...c, cursor]);
    this.cargar(() => this.enfocar(this.tituloLista));
  }

  protected anterior(): void {
    this.cursores.update((c) => c.slice(0, -1));
    this.cargar(() => this.enfocar(this.tituloLista));
  }

  protected abrir(cobro: Cobro): void {
    this.orden.set(null);
    this.seleccionado.set(cobro);
  }

  protected alCerrar({ orden, revisar }: Cierre): void {
    this.seleccionado.set(null);
    this.orden.set(orden);
    if (orden) {
      this.enfocar(this.mensajeResultado);
    }
    if (revisar) {
      this.cargar();
    }
  }

  private enfocar(elemento: () => ElementRef<HTMLElement> | undefined): void {
    afterNextRender(() => elemento()?.nativeElement.focus(), { injector: this.injector });
  }
}
