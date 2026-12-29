# Guía: agregar un valor máximo opcional a la orden

**Objetivo:** el cliente puede indicar un valor máximo. La orden detiene solo los cobros de la factura que **superan** ese valor; los demás se pagan. Sin valor máximo, todo sigue como hoy.

**Ejemplo:** la factura 55120 tiene K-402 por $184.300 y K-403, con recargo, por $191.600. Con un máximo de $184.300 se detiene K-403 y se paga K-402.

**Antes de empezar:** ejecuta las pruebas del README, que deben pasar, y crea una rama. Si `servidor` está en ejecución, detenlo.

## Reglas que debes conservar

- Hay una sola orden por factura y no se modifica. Si ya existe una que no cubre el cobro, se responde 409; no se cambia el valor máximo.
- Un cobro por el valor exacto **no** se detiene: la regla es «supera».
- El estado se calcula en la vista `cobro_vigente`. No lo calcules también en Java ni en Angular.

## Paso 1. Base de datos

Crea `servidor/src/main/resources/db/migration/V3__valor_maximo.sql`:

```sql
ALTER TABLE orden_no_pago ADD COLUMN valor_maximo numeric(15, 2) CHECK (valor_maximo > 0);

CREATE OR REPLACE VIEW cobro_vigente AS
-- Copia aquí el SELECT completo de V1 y haz estos dos cambios:
```

1. Cambia la expresión del estado:

```sql
CASE WHEN c.estado = 'PROGRAMADO' AND o.recibida <= l.hora_limite
          AND (o.valor_maximo IS NULL OR c.valor > o.valor_maximo)
     THEN 'DETENIDO' ELSE c.estado END AS estado,
```

2. Agrega **al final** de las columnas:

```sql
o.id IS NOT NULL AS tiene_orden
```

## Paso 2. Servidor

En `servidor/src/main/java/co/arrayan/cobros/`:

| Archivo | Cambio |
|---|---|
| `Cobro.java` | Agrega `boolean tieneOrden` al final del record. En `puedeDetenerse`, exige `!tieneOrden`. |
| `ErrorNegocio.java` | Agrega `valorMaximoInvalido()` (400, `VALOR_MAXIMO_INVALIDO`) y `ordenNoCubreElCobro()` (409, `ORDEN_NO_CUBRE_EL_COBRO`). |
| `CobroRepositorio.java` | Lee `tiene_orden` en `cobro(...)`. Agrega `valor_maximo` al `INSERT` de `registrarOrden`. |
| `CobroServicio.java` | Recibe, valida y pasa `BigDecimal valorMaximo`. Ajusta los casos de abajo. |
| `CobroControlador.java` | Agrega `BigDecimal valorMaximo` a `OrdenSolicitud`, `tieneOrden` a `CobroRespuesta` y `boolean aTiempo` a `CobroAfectado`. |

**Repositorio:** un valor nulo se enlaza de otra forma.

```java
insercion = valorMaximo == null ? insercion.bindNull("valorMaximo", BigDecimal.class)
        : insercion.bind("valorMaximo", valorMaximo);
```

**Servicio, validación en `detener`:** la columna admite 13 enteros y 2 decimales.

```java
if (valorMaximo != null && (valorMaximo.signum() <= 0 || valorMaximo.scale() > 2
        || valorMaximo.precision() - valorMaximo.scale() > 13)) {
    return Mono.error(ErrorNegocio.valorMaximoInvalido());
}
```

**Servicio, caso `PROGRAMADO`:** ahora un cobro puede seguir programado aunque su factura tenga una orden.

```java
case PROGRAMADO -> {
    if (recibida.isAfter(cobro.horaLimite())) {
        yield Mono.<Resultado>error(ErrorNegocio.horaLimiteVencida());
    }
    yield cobro.tieneOrden() ? Mono.<Resultado>error(ErrorNegocio.ordenNoCubreElCobro())
            : registrar(cobro, cliente, recibida, motivo, valorMaximo);
}
```

**Servicio, `registrar`:** si otro titular se adelantó, vuelve a leer el cobro, porque su orden puede no cubrirlo.

```java
.switchIfEmpty(Mono.defer(() -> repositorio.buscar(cobro.id())
        .flatMap(actual -> actual.estado() == Estado.DETENIDO ? existente(actual)
                : Mono.<Resultado>error(ErrorNegocio.ordenNoCubreElCobro()))));
```

**Controlador, `aTiempo`:** `!r.orden().recibida().isAfter(c.horaLimite())`. Distingue por qué no se detuvo un cobro.

## Paso 3. Cliente

En `cliente/src/app/`:

| Archivo | Cambio |
|---|---|
| `cobros-api.ts` | `tieneOrden: boolean` en `Cobro`, `aTiempo: boolean` en `noDetenidos` y `valorMaximo: number \| null` en `detener`. |
| `detener-cobro.ts` | Agrega el control. En `detener()`, si es inválido, enfoca `#valor-maximo` y termina. En `enviar()`, pásalo a la API. |
| `detener-cobro.html` | Agrega el campo después del motivo, con `<label>`, ayuda y error enlazados con `aria-describedby`, igual que el motivo. |
| `cobros.html` | Si está `PROGRAMADO` y `tieneOrden`, muestra «La orden de esta factura no detiene este cobro». En `noDetenidos`, muestra la razón según `aTiempo`. |

```ts
protected readonly valorMaximo = new FormControl<number | null>(null, Validators.min(0.01));
```

```html
<input id="valor-maximo" type="number" min="0.01" step="0.01" [formControl]="valorMaximo"
  [readOnly]="fase() !== 'editando'" [attr.aria-invalid]="valorMaximo.invalid"
  aria-describedby="error-valor ayuda-valor" />
```

## Paso 4. Pruebas

En `CobrosApiTest.java`:

| Caso | Resultado esperado |
|---|---|
| Orden desde K-402 con máximo 184300 | 201; K-403 DETENIDO y K-402 PROGRAMADO |
| Repetirla desde K-402 | 409 `ORDEN_NO_CUBRE_EL_COBRO`, sin una orden nueva |
| Máximo de 0, -1, 10.555 o 14 enteros | 400 `VALOR_MAXIMO_INVALIDO` |
| Orden sin valor máximo | Las pruebas actuales pasan sin cambiarlas |

En `detener-cobro.spec.ts`: envía `valorMaximo` cuando se escribe y `null` cuando se deja vacío. Agrega `tieneOrden` y `aTiempo` a los datos de prueba, también en `cobros.spec.ts` y en `e2e/accesibilidad.spec.ts`.

Ejecuta `./mvnw test` y `npm test`. Actualiza la tabla de la API en el README.

## Errores frecuentes

| Error | Qué pasa | Cómo evitarlo |
|---|---|---|
| Editar `V1__esquema.sql` | Flyway detecta el cambio y el servidor no arranca | Crea siempre una migración nueva |
| Poner `tiene_orden` en medio de la vista | PostgreSQL rechaza `CREATE OR REPLACE VIEW` | Las columnas nuevas van al final |
| Olvidar `o.valor_maximo IS NULL` | Las órdenes actuales, como N-1, dejan de detener cobros | Verifica que K-408 siga DETENIDO |
| Usar `>=` en lugar de `>` | Se detiene un cobro que el cliente aceptó pagar | Prueba con el valor exacto |
| Usar `bind` con un nulo | R2DBC lanza una excepción | Usa `bindNull` |
| Usar `double` en Java | Aparecen errores de redondeo en dinero | Usa `BigDecimal` |
| Validar solo en Angular | Cualquiera puede llamar la API directamente | El servidor siempre valida |
