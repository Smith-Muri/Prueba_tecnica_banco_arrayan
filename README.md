# Cobros automáticos — Banco Arrayán

Corte vertical para consultar los cobros automáticos de una cuenta y detener el pago de una factura.

## Requisitos

- JDK 25
- Docker en ejecución (PostgreSQL y pruebas de integración)
- Node 22.12 o superior de la rama 22, o Node 24 (cliente y medición de rendimiento)

Maven no hace falta: el repositorio incluye Maven Wrapper. En PowerShell o CMD usa `.\mvnw.cmd` en lugar de `./mvnw`.

## Ejecutar el servidor

```bash
docker compose up -d --wait
cd servidor
./mvnw spring-boot:run
```

Queda en `http://localhost:8080`. PostgreSQL usa el puerto 5433. Los datos de ejemplo se cargan al iniciar.

El reloj arranca el 28 de diciembre de 2026 a las 8:30 p. m. (hora de Colombia) y avanza desde ahí. Se cambia con la variable `FECHA_INICIAL`, por ejemplo `2027-01-03T19:59:00-05:00`.

Para volver a los datos iniciales: `docker compose down` y otra vez `docker compose up -d --wait`.

## Ejecutar el cliente

En otra terminal, con el servidor en ejecución:

```bash
cd cliente
npm ci
npm start
```

Queda en `http://localhost:4200` y entra como Laura. Para entrar como Diego o Rosa agrega `?cliente=C-2` o `?cliente=C-3`.

## Probar

Servidor:

```bash
cd servidor
./mvnw test
```

Cliente (la primera vez descarga los navegadores):

```bash
cd cliente
npx playwright install chromium firefox
npm test
```

`npm test` ejecuta las pruebas unitarias y la revisión de accesibilidad WCAG 2.2 AA en Chromium y Firefox. No necesita el servidor.

Para revisar también Edge, que debe estar instalado: `npx playwright test accesibilidad --project=edge`.

Recorrido completo contra la API real, con el servidor en ejecución y los datos recién cargados:

```bash
npm run test:integracion
```

Las pruebas del servidor levantan su propio PostgreSQL con Testcontainers; no usan la base de datos de desarrollo.

## Medir el rendimiento

Con el servidor en ejecución, desde la raíz:

```bash
docker compose cp rendimiento/datos.sql bd:/tmp/datos.sql
docker compose exec bd psql -q -U cobros -d cobros -f /tmp/datos.sql
node rendimiento/medir.mjs
```

Genera una cuenta con 20.000 cobros y la consulta con 50 usuarios simultáneos. Falla si algún p95 llega a 300 ms.

## API

Autenticación simulada: `Authorization: Bearer <token>`.

| Cliente | Token | Cuenta |
|---|---|---|
| Laura Peña (C-1) | `token-laura` | A-10 |
| Diego Peña (C-2) | `token-diego` | A-10 |
| Rosa Mejía (C-3) | `token-rosa` | A-20 |

### `GET /api/v1/cuentas/{cuentaId}/cobros`

| Parámetro | Valor |
|---|---|
| `estado` | Opcional: `PROGRAMADO`, `PAGADO`, `RECHAZADO` o `DETENIDO` |
| `tamano` | De 1 a 100; por defecto, 20 |
| `cursor` | El `siguienteCursor` de la página anterior; es nulo en la última |

Orden: fecha de cobro descendente y, si empatan, número de cobro descendente.

### `POST /api/v1/cobros/{cobroId}/ordenes-no-pago`

Cuerpo: `{ "motivo": "Entre 10 y 200 caracteres" }`

| Código | Cuándo |
|---|---|
| 201 | Se registró la orden |
| 200 | La factura ya estaba detenida; devuelve la orden existente |
| 400 | `MOTIVO_INVALIDO` o `SOLICITUD_INVALIDA` |
| 401 | `NO_AUTENTICADO` |
| 404 | `NO_ENCONTRADO`: no existe o es de otra cuenta |
| 409 | `HORA_LIMITE_VENCIDA` o `COBRO_NO_PROGRAMADO` |

La orden detiene todos los cobros de la misma factura. La respuesta separa los `detenidos` de los `noDetenidos`, cuya hora límite ya había pasado.

Los errores usan `application/problem+json` con un campo `codigo` estable.
