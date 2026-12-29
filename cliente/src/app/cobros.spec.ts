import { registerLocaleData } from '@angular/common';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting, TestRequest } from '@angular/common/http/testing';
import localeEsCo from '@angular/common/locales/es-CO';
import { LOCALE_ID } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';

import { Cobros } from './cobros';
import { Cobro } from './cobros-api';
import { DetenerCobro } from './detener-cobro';
import { autenticar } from './sesion';

function cobro(cambios: Partial<Cobro>): Cobro {
  return {
    cobroId: 'K-405',
    empresa: 'Gimnasio Cumbre',
    factura: '7781',
    fecha: '2027-01-05',
    valor: 129900,
    estado: 'PROGRAMADO',
    puedeDetenerse: true,
    horaLimite: '2027-01-05T01:00:00Z',
    ...cambios,
  };
}

describe('Cobros', () => {
  let fixture: ComponentFixture<Cobros>;
  let http: HttpTestingController;

  const pagina = () => fixture.nativeElement as HTMLElement;
  const texto = () => pagina().textContent!.replace(/\s+/g, ' ');
  const boton = (nombre: string) =>
    [...pagina().querySelectorAll('button')].find((b) => b.textContent!.trim().startsWith(nombre));
  const consulta = (): TestRequest => http.expectOne((r) => r.url === '/api/v1/cuentas/A-10/cobros');

  function responder(cobros: Cobro[], siguienteCursor: string | null = null): TestRequest {
    const peticion = consulta();
    peticion.flush({ cuentaTerminaEn: '7715', horaServidor: '2026-12-29T01:30:00Z', cobros, siguienteCursor });
    fixture.detectChanges();
    return peticion;
  }

  function pulsar(nombre: string): void {
    boton(nombre)!.click();
    fixture.detectChanges();
  }

  beforeEach(() => {
    registerLocaleData(localeEsCo);
    HTMLDialogElement.prototype.showModal = function () {
      this.open = true;
    };
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([autenticar])),
        provideHttpClientTesting(),
        { provide: LOCALE_ID, useValue: 'es-CO' },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(Cobros);
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  it('muestra la carga y después los cobros con su hora límite en hora de Colombia', () => {
    expect(texto()).toContain('Cargando cobros');
    const peticion = responder([
      cobro({}),
      cobro({ cobroId: 'K-404', fecha: '2026-12-29', puedeDetenerse: false, horaLimite: '2026-12-29T01:00:00Z' }),
    ]);
    expect(peticion.request.headers.get('Authorization')).toBe('Bearer token-laura');
    expect(texto()).toMatch(/Puedes detenerlo hasta el 4 de enero, 8:00\sp\.\sm\./);
    expect(texto()).toMatch(/Ya no se puede detener: el límite fue el 28 de diciembre, 8:00\sp\.\sm\./);
    expect(texto()).toContain('Cuenta terminada en 7715');
    expect(pagina().querySelectorAll('li button')).toHaveLength(1);
  });

  it('distingue la cuenta sin cobros del filtro sin resultados', () => {
    responder([]);
    expect(texto()).toContain('Esta cuenta no tiene cobros automáticos.');
    const filtro = pagina().querySelector('select')!;
    filtro.value = 'PAGADO';
    filtro.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    expect(responder([]).request.params.get('estado')).toBe('PAGADO');
    expect(texto()).toContain('No tienes cobros con este estado.');
  });

  it('si falla la consulta permite reintentar', () => {
    consulta().error(new ProgressEvent('error'));
    fixture.detectChanges();
    expect(texto()).toContain('No pudimos consultar tus cobros');
    pulsar('Reintentar');
    responder([cobro({})]);
    expect(texto()).toContain('Gimnasio Cumbre');
  });

  it('avanza y retrocede con el cursor del servidor', () => {
    responder([cobro({})], 'abc');
    pulsar('Siguiente');
    expect(responder([cobro({ cobroId: 'K-1' })]).request.params.get('cursor')).toBe('abc');
    expect(texto()).toContain('Página 2');
    expect(boton('Siguiente')!.disabled).toBe(true);
    pulsar('Anterior');
    expect(responder([cobro({})], 'abc').request.params.has('cursor')).toBe(false);
  });

  it('al confirmar la orden vuelve a consultar y avisa lo que no se detuvo', () => {
    responder([cobro({})]);
    pulsar('Detener');
    const formulario = fixture.debugElement.query((n) => n.componentInstance instanceof DetenerCobro);
    (formulario.componentInstance as DetenerCobro).cerrado.emit({
      revisar: true,
      orden: {
        ordenId: 'N-2',
        empresa: 'Gimnasio Cumbre',
        factura: '7781',
        recibida: '2026-12-29T01:30:00Z',
        yaExistia: false,
        registradaPorOtroTitular: false,
        detenidos: [{ cobroId: 'K-405', fecha: '2027-01-05' }],
        noDetenidos: [{ cobroId: 'K-404', fecha: '2026-12-29' }],
      },
    });
    fixture.detectChanges();
    responder([cobro({ estado: 'DETENIDO', puedeDetenerse: false })]);
    expect(texto()).toContain('El Banco recibió tu orden N-2');
    expect(texto()).toMatch(/No alcanzamos a detener: K-404 del 29 de diciembre/);
    expect(pagina().querySelector('.estado')!.textContent).toContain('Detenido');
  });
});
