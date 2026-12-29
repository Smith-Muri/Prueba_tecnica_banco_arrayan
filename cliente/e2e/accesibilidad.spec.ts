// Revisión automática WCAG 2.2 AA en navegador real. La API se simula: no necesita el servidor.
import AxeBuilder from '@axe-core/playwright';
import { expect, Page, test } from '@playwright/test';

const base = { empresa: 'Gimnasio Cumbre', factura: '7781', valor: 129900 };
const respuesta = {
  cuentaTerminaEn: '7715',
  horaServidor: '2026-12-29T01:30:00Z',
  siguienteCursor: 'abc',
  cobros: [
    { ...base, cobroId: 'K-405', fecha: '2027-01-05', estado: 'PROGRAMADO', puedeDetenerse: true, horaLimite: '2027-01-05T01:00:00Z' },
    { ...base, cobroId: 'K-404', fecha: '2026-12-29', estado: 'PROGRAMADO', puedeDetenerse: false, horaLimite: '2026-12-29T01:00:00Z' },
    { ...base, cobroId: 'K-407', fecha: '2026-12-22', estado: 'DETENIDO', puedeDetenerse: false, horaLimite: '2026-12-22T01:00:00Z' },
    { ...base, cobroId: 'K-411', fecha: '2026-12-28', estado: 'PAGADO', puedeDetenerse: false, horaLimite: '2026-12-28T01:00:00Z' },
    { ...base, cobroId: 'K-401', fecha: '2026-12-23', estado: 'RECHAZADO', puedeDetenerse: false, horaLimite: '2026-12-23T01:00:00Z' },
  ],
};
const orden = {
  ordenId: 'N-2', empresa: 'Gimnasio Cumbre', factura: '7781', recibida: '2026-12-29T01:30:10Z',
  yaExistia: false, registradaPorOtroTitular: false,
  detenidos: [{ cobroId: 'K-405', fecha: '2027-01-05' }],
  noDetenidos: [{ cobroId: 'K-404', fecha: '2026-12-29' }],
};

async function revisar(page: Page): Promise<void> {
  const { violations } = await new AxeBuilder({ page })
    .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'])
    .analyze();
  expect(violations.map((v) => `${v.id}: ${v.nodes.map((n) => n.target).join(', ')}`)).toEqual([]);
}

const consultar = (page: Page, cuerpo: object, status = 200) =>
  page.route('**/api/v1/cuentas/**', (ruta) => ruta.fulfill({ status, json: cuerpo }));

test('lista, vacío y error', async ({ page }) => {
  await consultar(page, respuesta);
  await page.goto('/');
  await expect(page.getByRole('listitem')).toHaveCount(5);
  await revisar(page);

  await page.setViewportSize({ width: 320, height: 640 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(320);
  await revisar(page);

  await consultar(page, { ...respuesta, cobros: [], siguienteCursor: null });
  await page.reload();
  await expect(page.getByText('Esta cuenta no tiene cobros automáticos.')).toBeVisible();
  await revisar(page);

  await consultar(page, {}, 500);
  await page.reload();
  await expect(page.getByRole('button', { name: 'Reintentar' })).toBeVisible();
  await revisar(page);
});

test('formulario completo con teclado', async ({ page }) => {
  await consultar(page, respuesta);
  let falla = true;
  await page.route('**/ordenes-no-pago', (ruta) =>
    falla ? ruta.abort() : ruta.fulfill({ status: 201, json: orden }),
  );
  await page.goto('/');
  const abrir = page.getByRole('button', { name: 'Detener cobro K-405 de Gimnasio Cumbre' });
  const motivo = page.getByRole('textbox', { name: 'Motivo' });

  // Escape cierra y devuelve el foco al botón que abrió el formulario.
  await abrir.press('Enter');
  await expect(page.getByRole('dialog')).toBeVisible();
  await page.keyboard.press('Escape');
  await expect(abrir).toBeFocused();

  await abrir.press('Enter');
  await motivo.fill('corto');
  await page.getByRole('button', { name: 'Detener cobro', exact: true }).press('Enter');
  await expect(motivo).toBeFocused();
  await expect(motivo).toHaveAccessibleDescription(/El motivo debe tener entre 10 y 200 caracteres/);
  await revisar(page);

  await motivo.fill('Ya no voy al gimnasio');
  await page.getByRole('button', { name: 'Detener cobro', exact: true }).press('Enter');
  await expect(page.getByRole('button', { name: 'Me arrepentí, no enviar' })).toBeFocused();
  await revisar(page);

  await page.getByRole('button', { name: 'Enviar ahora' }).press('Enter');
  await expect(page.locator('#error-envio')).toBeFocused();
  await expect(motivo).toHaveValue('Ya no voy al gimnasio');
  await revisar(page);

  falla = false;
  await page.getByRole('button', { name: 'Detener cobro', exact: true }).press('Enter');
  await page.getByRole('button', { name: 'Enviar ahora' }).press('Enter');
  await expect(page.locator('.aviso-exito')).toBeFocused();
  await expect(page.locator('.aviso-exito')).toContainText('El Banco recibió tu orden N-2');
  await revisar(page);
});
