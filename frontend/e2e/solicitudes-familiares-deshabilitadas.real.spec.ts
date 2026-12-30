import { randomBytes, randomUUID } from 'node:crypto';
import { expect, test } from '@playwright/test';
import { AdminSeed, csrfHeaders, loginAdminUi, syntheticDni } from './support/seed';

test.skip(!process.env.E2E_SHARD && process.env.E2E_SOLICITUDES !== 'false', 'requiere bandera apagada');

test('bandera apagada: el servidor impide consultar y comenzar una solicitud', async ({ browser, page, baseURL }) => {
  const admin = await browser.newContext({ baseURL });
  const anonimo = await browser.newContext({ baseURL });
  try {
    const gestion = await admin.newPage();
    await loginAdminUi(gestion);
    const sufijo = randomBytes(3).toString('hex');
    const familia = await new AdminSeed(admin.request).createFamilyWithUser(anonimo.request, 'E2E C3 apagado ' + sufijo, {
      nombre: 'Persona ficticia', apellido: 'C3', email: 'c3-off-' + sufijo + '@example.test',
      password: 'Fam-' + randomBytes(8).toString('hex'),
    });
    await page.goto('/login');
    await page.getByLabel(/^Correo electrónico/).fill(familia.email);
    await page.getByLabel(/^Contraseña/).fill(familia.password);
    await page.getByRole('button', { name: 'Ingresar' }).click();
    await expect(page).toHaveURL(/\/familia$/);

    await expect(page.getByRole('navigation', { name: 'Principal' }).getByRole('link', { name: 'Deportistas', exact: true })).toBeVisible();
    await expect(page.getByRole('navigation', { name: 'Principal' }).getByRole('link', { name: 'Solicitudes de deportistas' })).toHaveCount(0);
    await page.goto('/familia/solicitudes');
    await expect(page.getByText('Las solicitudes no están disponibles por ahora.')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Solicitar incorporación' })).toHaveCount(0);
    await gestion.goto('/admin/solicitudes-familiares');
    await expect(gestion.getByText('Las solicitudes familiares no están disponibles por ahora.')).toBeVisible();
    // The home read stays a 200 and the menu shows no number for a module that is off.
    const inicio = await admin.request.get('/api/admin/inicio');
    expect(inicio.status()).toBe(200);
    if (process.env.E2E_CORRECCIONES_FAMILIA === 'false') {
      expect(await inicio.json()).toMatchObject({ solicitudesFamiliaresPendientes: null });
      await expect(gestion.getByRole('navigation', { name: 'Principal' }).getByRole('link', { name: 'Deportistas', exact: true })).toBeVisible();
      await expect(gestion.getByRole('navigation', { name: 'Principal' })
        .getByRole('link', { name: 'Solicitudes familiares', exact: true })).toHaveCount(0);
    }
    const ruta = '/api/familia/solicitudes/deportistas';
    expect((await page.request.get(ruta)).status()).toBe(503);
    expect((await admin.request.get('/api/admin/solicitudes-familiares')).status()).toBe(503);
    const alta = await page.request.post(ruta, {
      headers: { ...(await csrfHeaders(page.request)), 'Idempotency-Key': randomUUID() },
      data: { datos: { nombre: 'Alta ficticia', apellido: 'Sintético', dni: syntheticDni() }, relacionDeclarada: 'Madre' },
    });
    expect(alta.status()).toBe(503);
  } finally {
    await Promise.all([admin.close(), anonimo.close()]);
  }
});
