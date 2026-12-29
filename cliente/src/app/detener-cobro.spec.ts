import { registerLocaleData } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import localeEsCo from '@angular/common/locales/es-CO';
import { LOCALE_ID } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';

import { Cobro } from './cobros-api';
import { Cierre, DetenerCobro } from './detener-cobro';
import { largoDelMotivo } from './motivo';

const URL_ORDEN = '/api/v1/cobros/K-402/ordenes-no-pago';
const MOTIVO = 'Ya no uso este servicio';
const COBRO: Cobro = {
  cobroId: 'K-402',
  empresa: 'Energía del Norte',
  factura: '55120',
  fecha: '2027-01-04',
  valor: 184300,
  estado: 'PROGRAMADO',
  puedeDetenerse: true,
  horaLimite: '2027-01-04T01:00:00Z',
};

describe('DetenerCobro', () => {
  let fixture: ComponentFixture<DetenerCobro>;
  let http: HttpTestingController;
  let cierres: Cierre[];

  /** Abre el formulario cuando faltan `segundos` para la hora límite, según el reloj del Banco. */
  function abrir(segundos = 3600): void {
    const horaDelBanco = Date.parse(COBRO.horaLimite) - segundos * 1000;
    fixture = TestBed.createComponent(DetenerCobro);
    fixture.componentRef.setInput('cobro', COBRO);
    fixture.componentRef.setInput('desfase', horaDelBanco - Date.now());
    cierres = [];
    fixture.componentInstance.cerrado.subscribe((c) => cierres.push(c));
    fixture.detectChanges();
  }

  const pagina = () => fixture.nativeElement as HTMLElement;
  const texto = () => pagina().textContent!.replace(/\s+/g, ' ');
  const campo = () => pagina().querySelector('textarea')!;
  const boton = (nombre: string) =>
    [...pagina().querySelectorAll('button')].find((b) => b.textContent!.trim() === nombre)!;

  function escribir(motivo: string): void {
    campo().value = motivo;
    campo().dispatchEvent(new Event('input'));
    fixture.detectChanges();
  }

  function pulsar(nombre: string): void {
    boton(nombre).click();
    fixture.detectChanges();
  }

  function avanzar(ms: number): void {
    vi.advanceTimersByTime(ms);
    fixture.detectChanges();
  }

  beforeEach(() => {
    vi.useFakeTimers();
    registerLocaleData(localeEsCo);
    // jsdom no implementa los diálogos modales.
    HTMLDialogElement.prototype.showModal = function () {
      this.open = true;
    };
    HTMLDialogElement.prototype.close = function () {
      this.open = false;
      this.dispatchEvent(new Event('close'));
    };
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), { provide: LOCALE_ID, useValue: 'es-CO' }],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
    vi.useRealTimers();
  });

  it('no envía un motivo inválido y explica la regla', () => {
    abrir();
    escribir('   corto   ');
    pulsar('Detener cobro');
    avanzar(11_000);
    expect(texto()).toContain('El motivo debe tener entre 10 y 200 caracteres.');
    expect(campo().getAttribute('aria-invalid')).toBe('true');
  });

  it('envía a los 10 segundos, no antes, y solo confirma cuando el Banco responde', () => {
    abrir();
    escribir(`  ${MOTIVO}  `);
    pulsar('Detener cobro');
    avanzar(9_900);
    http.expectNone(URL_ORDEN);
    expect(texto()).toContain('El cobro todavía no está detenido');
    avanzar(100);
    const envio = http.expectOne(URL_ORDEN);
    expect(envio.request.body).toEqual({ motivo: MOTIVO });
    expect(cierres).toEqual([]);
    expect(texto()).toContain('El cobro todavía no está detenido');
    envio.flush({ ordenId: 'N-2' });
    expect(cierres).toEqual([{ orden: { ordenId: 'N-2' }, revisar: true }]);
  });

  it('si el cliente se arrepiente no envía nada y conserva el motivo', () => {
    abrir();
    escribir(MOTIVO);
    pulsar('Detener cobro');
    avanzar(5_000);
    pulsar('Me arrepentí, no enviar');
    avanzar(20_000);
    http.expectNone(URL_ORDEN);
    expect(campo().value).toBe(MOTIVO);
    expect(boton('Detener cobro')).toBeTruthy();
  });

  it('Escape durante la espera cancela el envío sin cerrar el formulario', () => {
    abrir();
    escribir(MOTIVO);
    pulsar('Detener cobro');
    const escape = new Event('cancel', { cancelable: true });
    pagina().querySelector('dialog')!.dispatchEvent(escape);
    avanzar(20_000);
    http.expectNone(URL_ORDEN);
    expect(escape.defaultPrevented).toBe(true);
    expect(cierres).toEqual([]);
  });

  it('avisa que se cerró una sola vez y sin esperar al evento del navegador', () => {
    abrir();
    // El navegador emite «close» después; si se esperara, podría cerrar un formulario recién abierto.
    HTMLDialogElement.prototype.close = function () {
      this.open = false;
    };
    const dialogo = pagina().querySelector('dialog')!;
    dialogo.dispatchEvent(new Event('cancel', { cancelable: true }));
    expect(cierres).toHaveLength(1);
    dialogo.dispatchEvent(new Event('close'));
    expect(cierres).toHaveLength(1);
  });

  it('cerrar la pantalla durante la espera no envía la orden', () => {
    abrir();
    escribir(MOTIVO);
    pulsar('Detener cobro');
    fixture.destroy();
    vi.advanceTimersByTime(20_000);
    http.expectNone(URL_ORDEN);
  });

  it('si se cae la red avisa que no hay confirmación y conserva el motivo', () => {
    abrir();
    escribir(MOTIVO);
    pulsar('Detener cobro');
    pulsar('Enviar ahora');
    http.expectOne(URL_ORDEN).error(new ProgressEvent('error'));
    fixture.detectChanges();
    expect(texto()).toContain('No pudimos confirmar si el Banco recibió la orden');
    expect(campo().value).toBe(MOTIVO);
    pulsar('Volver');
    expect(cierres).toEqual([{ orden: null, revisar: true }]);
  });

  it('si el Banco no responde en 10 segundos deja de esperar', () => {
    abrir();
    escribir(MOTIVO);
    pulsar('Detener cobro');
    pulsar('Enviar ahora');
    const envio = http.expectOne(URL_ORDEN);
    avanzar(10_000);
    expect(envio.cancelled).toBe(true);
    expect(texto()).toContain('No pudimos confirmar si el Banco recibió la orden');
  });

  it('muestra la razón del Banco cuando rechaza la orden', () => {
    abrir();
    escribir(MOTIVO);
    pulsar('Detener cobro');
    pulsar('Enviar ahora');
    http
      .expectOne(URL_ORDEN)
      .flush({ codigo: 'HORA_LIMITE_VENCIDA', detail: 'La hora límite ya pasó.' }, { status: 409, statusText: 'Conflict' });
    fixture.detectChanges();
    expect(texto()).toContain('La hora límite ya pasó.');
    expect(campo().value).toBe(MOTIVO);
  });

  it('acorta la espera para que la orden llegue antes de la hora límite', () => {
    abrir(8);
    escribir(MOTIVO);
    expect(texto()).toContain('La hora límite está por vencer');
    pulsar('Detener cobro');
    avanzar(6_000);
    http.expectOne(URL_ORDEN).flush({ ordenId: 'N-2' });
  });

  it('no deja enviar cuando la hora límite vence con el formulario abierto', () => {
    abrir(5);
    escribir(MOTIVO);
    avanzar(6_000);
    expect(texto()).toContain('La hora límite para detener este cobro ya pasó.');
    expect(boton('Detener cobro').disabled).toBe(true);
  });
});

describe('largoDelMotivo', () => {
  it('cuenta caracteres como el servidor', () => {
    expect(largoDelMotivo('  1234567890  ')).toBe(10);
    expect(largoDelMotivo('🙂'.repeat(9))).toBe(9);
  });
});
