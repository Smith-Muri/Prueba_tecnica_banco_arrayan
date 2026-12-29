// Recorrido contra la API real con los datos iniciales. Necesita el servidor en ejecución.
import { expect, test } from '@playwright/test';

test('detener K-402 detiene la factura y deja K-406 programado', async ({ page }) => {
  await page.goto('/');
  const cobro = (id: string) => page.getByRole('listitem').filter({ hasText: `Cobro ${id}` });
  await expect(page.getByText('Cuenta terminada en 7715')).toBeVisible();
  await expect(cobro('K-408')).toContainText('Detenido');
  await expect(cobro('K-402')).toContainText('Programado');

  await cobro('K-402').getByRole('button').click();
  await page.getByLabel('Motivo').fill('Cambié de proveedor de energía');
  await page.getByRole('button', { name: 'Detener cobro', exact: true }).click();
  const inicio = Date.now();
  await expect(cobro('K-402')).toContainText('Programado');

  await expect(page.locator('.aviso-exito')).toContainText('El Banco recibió tu orden', { timeout: 15_000 });
  expect(Date.now() - inicio).toBeGreaterThan(9_000);
  await expect(cobro('K-402')).toContainText('Detenido');
  await expect(cobro('K-403')).toContainText('Detenido');
  await expect(cobro('K-406')).toContainText('Programado');
});
