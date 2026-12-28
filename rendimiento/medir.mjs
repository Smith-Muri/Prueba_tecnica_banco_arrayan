// Mide GET /cobros con 50 usuarios simultáneos sobre la cuenta de 20.000 cobros.
// Uso: node rendimiento/medir.mjs [segundos por escenario]
const URL_BASE = process.env.API ?? 'http://localhost:8080';
const USUARIOS = 50;
const SEGUNDOS = Number(process.argv[2] ?? 10);
const LIMITE_P95 = 300;
const ruta = `${URL_BASE}/api/v1/cuentas/A-90/cobros`;
const headers = { Authorization: 'Bearer token-carga' };

async function pedir(url) {
  const inicio = performance.now();
  const respuesta = await fetch(url, { headers });
  const cuerpo = await respuesta.json();
  if (!respuesta.ok) throw new Error(`HTTP ${respuesta.status}`);
  return { ms: performance.now() - inicio, cuerpo };
}

async function cargar(url, segundos) {
  const tiempos = [];
  let errores = 0;
  const fin = performance.now() + segundos * 1000;
  await Promise.all(
    Array.from({ length: USUARIOS }, async () => {
      while (performance.now() < fin) {
        try {
          tiempos.push((await pedir(url)).ms);
        } catch {
          errores++;
        }
      }
    }),
  );
  tiempos.sort((a, b) => a - b);
  const p = (q) => Math.round(tiempos[Math.floor(tiempos.length * q)] ?? NaN);
  return { 'pet/s': Math.round(tiempos.length / segundos), p50: p(0.5), p95: p(0.95), p99: p(0.99), errores };
}

// Una posición profunda: 100 páginas de 100 = 10.000 cobros.
let cursor = '';
for (let i = 0; i < 100; i++) {
  cursor = `&cursor=${(await pedir(`${ruta}?tamano=100${cursor}`)).cuerpo.siguienteCursor}`;
}

await cargar(ruta, 5); // Calentamiento de la JVM; no se mide.
const resultados = {
  'primera página': await cargar(ruta, SEGUNDOS),
  'página profunda': await cargar(`${ruta}?${cursor.slice(1)}`, SEGUNDOS),
  'filtro DETENIDO': await cargar(`${ruta}?estado=DETENIDO`, SEGUNDOS),
  'filtro RECHAZADO': await cargar(`${ruta}?estado=RECHAZADO`, SEGUNDOS),
};
console.table(resultados);
const cumple = Object.values(resultados).every((r) => r.p95 < LIMITE_P95 && r.errores === 0);
console.log(cumple ? `Cumple: p95 < ${LIMITE_P95} ms` : `NO cumple p95 < ${LIMITE_P95} ms sin errores`);
process.exit(cumple ? 0 : 1);
