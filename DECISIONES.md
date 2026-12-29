# Registro de decisiones — DS-FS-20261228-yvb6
Inicio: 18:20 · Fin de la Parte 1: 18:37 · Fin: 20:04

## Supuestos
| # | Supuesto | Por qué lo asumí | Qué cambiaría si es falso |
|---|---|---|---|
| S-01 | Una factura se identifica por cuenta, empresa y número. | El glosario dice que cada empresa lleva su propia numeración; K-402 y K-406 comparten 55120 y son de empresas distintas. | Cambia la restricción única y el cruce de la vista. |
| S-02 | A las 8:00:00 p. m. exactas todavía se acepta la orden. | El enunciado permite detener «mientras no haya pasado la hora límite». | `<=` pasa a `<` en la vista y en `Cobro.puedeDetenerse`. |
| S-03 | La hora de recepción es la de llegada de la solicitud al servidor. | «Cuenta la hora en que el Banco recibe la orden»; la demora de la base de datos no debe perjudicar al cliente. | Se tomaría la hora de la base de datos. |
| S-04 | Una orden cubre también los cobros de esa factura que la empresa presente después. | La orden es «para que una factura no se pague» y es firme. | La orden tendría que guardar qué cobros cubre. |
| S-05 | Si un cobro de la factura ya pasó su hora límite, la orden se acepta para los demás y se informa cuál no se detuvo. | K-404 vence a las 8:00 p. m. y el sistema marca las 8:30; K-405 todavía se puede detener. | Se rechazaría la orden completa. |
| S-06 | Cualquier titular puede detener cualquier cobro de la cuenta, aunque lo haya inscrito otro. | El enunciado habla de «un cobro PROGRAMADO de su cuenta». | Se compararía el cliente con `inscrito_por`. |
| S-07 | El motor de cobros leerá la vista `cobro_vigente`. | La ejecución no se construye, pero el dinero solo se protege si el motor usa la misma regla. | Habría que publicar las órdenes al motor por otro medio. |

## Decisiones
### D-01 La orden detiene la factura, no el cobro
- **Tema:** datos
- **Contexto:** 1.900 clientes detuvieron un pago y días después les descontaron el dinero. Una empresa puede presentar la misma factura varias veces.
- **Alternativas consideradas:** marcar solo el cobro elegido: simple, pero repite el problema. Registrar la orden sobre cuenta, empresa y factura: cubre todas las presentaciones, a cambio de explicar el alcance al cliente.
- **Decisión:** orden por factura.
- **Por qué:** el glosario define la orden sobre la factura. K-408 lo demuestra: la factura 90233 tenía la orden N-1 y seguía PROGRAMADO.
- **Consecuencias y trade-offs:** detener K-402 detiene K-403. La respuesta lista los cobros afectados para que no sea una sorpresa.
- **Dónde se ve:** `V1__esquema.sql`, `detieneTodosLosCobrosDeLaFacturaYNadaMas`.

### D-02 El estado DETENIDO se calcula al consultar
- **Tema:** datos
- **Contexto:** pueden llegar cobros de una factura después de la orden.
- **Alternativas consideradas:** actualizar cada fila al registrar la orden: lectura más simple, pero cada proceso que inserte cobros tendría que recordar la regla. Calcularlo con un cruce: una sola fuente de verdad, con un cruce por fila leída.
- **Decisión:** vista `cobro_vigente`, que también calcula la hora límite.
- **Por qué:** un cobro nuevo nace detenido sin que nadie tenga que hacer nada.
- **Consecuencias y trade-offs:** el filtro por estado no usa un índice propio. Con 20.000 cobros, el p95 más alto fue de 99 ms, así que lo acepto.
- **Dónde se ve:** `V1__esquema.sql`, `detieneTambienLosCobrosQueLaEmpresaPresenteDespues`.

### D-03 Una restricción única resuelve la concurrencia
- **Tema:** datos
- **Contexto:** dos titulares pueden detener la misma factura al tiempo, incluso desde réplicas distintas.
- **Alternativas consideradas:** consultar y luego insertar: tiene una ventana de carrera. Bloqueo en memoria: no sirve con dos réplicas. `SELECT ... FOR UPDATE`: correcto, pero retiene bloqueos y exige una transacción. Restricción única con `ON CONFLICT DO NOTHING`: una sola sentencia atómica.
- **Decisión:** restricción única.
- **Por qué:** la garantía queda en el único punto común a todas las réplicas.
- **Consecuencias y trade-offs:** la regla vive en PostgreSQL y hace falta una base de datos real para probarla.
- **Dónde se ve:** `CobroRepositorio.registrarOrden`, `dosTitularesALaVezDejanUnaSolaOrden`.

### D-04 Repetir una orden responde 200, no 409
- **Tema:** diseño
- **Contexto:** el segundo titular necesita una respuesta clara, y un cliente puede reintentar tras un corte de red.
- **Alternativas consideradas:** 409: señala el conflicto, pero muestra como fallo algo que ya quedó como el cliente quería. Clave de idempotencia: más general, pero agrega otro dato que guardar.
- **Decisión:** 201 al crear; 200 con la orden existente, `yaExistia` y `registradaPorOtroTitular`.
- **Por qué:** lo que el cliente pidió ya se cumple y reintentar es seguro.
- **Consecuencias y trade-offs:** el motivo del segundo titular no se guarda. No se revela el nombre ni el motivo del primero.
- **Dónde se ve:** `CobroServicio.existente`, `CobroControlador.detener`.

### D-05 Java 25, Spring Boot 4.2 y WebFlux
- **Tema:** stack
- **Contexto:** el enunciado exige Java con Spring WebFlux en versiones con soporte.
- **Alternativas consideradas:** Java 27: más nuevo, pero sin soporte extendido. Java 21: también LTS, sin ventaja en un proyecto nuevo.
- **Decisión:** Java 25 LTS, Spring Boot 4.2.1 y Maven Wrapper.
- **Por qué:** soporte prolongado, y el evaluador no necesita instalar Maven.
- **Consecuencias y trade-offs:** requiere JDK 25.
- **Dónde se ve:** `servidor/pom.xml`.

### D-06 PostgreSQL con R2DBC
- **Tema:** stack
- **Contexto:** el acceso a datos no puede bloquear el event loop y hay que medir con 20.000 cobros.
- **Alternativas consideradas:** H2: no requiere Docker, pero la medición y la concurrencia serían menos creíbles. JDBC en un pool de hilos aparte: funciona, pero anula la ventaja de WebFlux.
- **Decisión:** PostgreSQL 18 en Docker y R2DBC.
- **Por qué:** medir y probar la carrera entre titulares contra un motor real.
- **Consecuencias y trade-offs:** Docker es obligatorio. Flyway usa JDBC, que bloquea, pero solo al arrancar.
- **Dónde se ve:** `compose.yaml`, `application.yaml`.

### D-07 SQL explícito con DatabaseClient
- **Tema:** patrón
- **Contexto:** las consultas usan una vista, comparación de filas y `ON CONFLICT`.
- **Alternativas consideradas:** repositorios de Spring Data: menos código para operaciones simples, pero aquí casi todo sería `@Query`. jOOQ: tipado, con generación de código adicional.
- **Decisión:** `DatabaseClient` con parámetros enlazados.
- **Por qué:** se ve exactamente qué se ejecuta y no se concatenan valores.
- **Consecuencias y trade-offs:** el mapeo de filas es manual.
- **Dónde se ve:** `CobroRepositorio`.

### D-08 Paginación por cursor
- **Tema:** rendimiento
- **Contexto:** hay cuentas de 20.000 cobros y la lista puede cambiar mientras se recorre.
- **Alternativas consideradas:** `OFFSET`: permite saltar a una página, pero lee todo lo anterior y puede repetir o saltar filas. Cursor: costo estable y sin duplicados, sin saltos ni total.
- **Decisión:** cursor por fecha y número de cobro, en orden descendente.
- **Por qué:** la página que empieza después de 10.000 cobros respondió con p95 de 62 ms.
- **Consecuencias y trade-offs:** no se muestra «página 3 de 40». En cuentas muy grandes, los cobros más próximos no salen de primeros.
- **Dónde se ve:** `Cursor`, `CobroRepositorio.listar`, índice `cobro_listado`.

### D-09 Autenticación simulada con tokens en configuración
- **Tema:** seguridad
- **Contexto:** se pide identidad simulada, sin proveedores reales ni endpoints adicionales.
- **Alternativas consideradas:** encabezado con el id del cliente: más simple, pero cualquiera se hace pasar por otro cambiando un número. JWT: más realista, pero exige emitirlo y administrar claves.
- **Decisión:** un token opaco de prueba por cliente, validado por Spring Security.
- **Por qué:** cambiar a un proveedor real solo toca `Seguridad`.
- **Consecuencias y trade-offs:** los tokens están en el repositorio; no sirven para producción.
- **Dónde se ve:** `Seguridad`, `application.yaml`.

### D-10 Lo ajeno responde igual que lo inexistente
- **Tema:** seguridad
- **Contexto:** los números de cobro son fáciles de adivinar.
- **Alternativas consideradas:** 403: más explícito, pero confirma que el cobro existe.
- **Decisión:** 404 con el mismo mensaje en ambos casos.
- **Por qué:** no se filtra qué cobros o cuentas existen.
- **Consecuencias y trade-offs:** diagnosticar un acceso indebido es menos directo.
- **Dónde se ve:** `CobroServicio`, `noDistingueLoAjenoDeLoInexistente`.

### D-11 El motivo y la cuenta no llegan a registros ni errores
- **Tema:** seguridad
- **Contexto:** es un requisito, y los errores de PostgreSQL pueden citar la fila que falló.
- **Alternativas consideradas:** enmascarar en la configuración de logs: depende de patrones que se olvidan. No escribir el dato: menos detalle para diagnosticar.
- **Decisión:** los errores inesperados registran tipo, origen y petición, no el mensaje. El motivo no se devuelve nunca, y de la cuenta solo salen cuatro dígitos.
- **Por qué:** lo que no se escribe no se filtra.
- **Consecuencias y trade-offs:** diagnosticar un fallo exige reproducirlo.
- **Dónde se ve:** `ManejadorErrores`, `elMotivoNoApareceEnRespuestasNiRegistros`.

### D-12 El motivo se cuenta en caracteres, no en unidades UTF-16
- **Tema:** diseño
- **Contexto:** cliente, servidor y base de datos deben coincidir. Un emoji ocupa dos unidades en Java y JavaScript, y un carácter en PostgreSQL.
- **Alternativas consideradas:** `@Size`: estándar, pero cuenta unidades UTF-16 y aceptaría motivos que la base de datos rechaza.
- **Decisión:** quitar los espacios de los extremos y contar code points.
- **Por qué:** las tres capas aplican la misma regla.
- **Consecuencias y trade-offs:** validación propia en lugar de una anotación.
- **Dónde se ve:** `Motivo`, `validaElLargoDelMotivoEnCaracteres`.

### D-13 Reloj inyectado que avanza desde una fecha configurable
- **Tema:** pruebas
- **Contexto:** la fecha del sistema debe ser configurable y la hora límite se debe probar al milisegundo.
- **Alternativas consideradas:** reloj fijo: predecible, pero la hora límite nunca llegaría en la demostración. Cambiar la hora del equipo: afecta todo lo demás.
- **Decisión:** `Clock` con desfase; las pruebas lo reemplazan por uno controlado.
- **Por qué:** permite ver vencer un plazo y probar el instante exacto.
- **Consecuencias y trade-offs:** cada reinicio vuelve a la hora inicial.
- **Dónde se ve:** `CobrosApiApplication.reloj`, `aceptaJustoEnLaHoraLimiteYRechazaDespues`.

### D-14 Pruebas de la API completa contra PostgreSQL real
- **Tema:** pruebas
- **Contexto:** las reglas de más riesgo viven en SQL.
- **Alternativas consideradas:** pruebas unitarias con repositorios simulados: rápidas, pero no detectarían un error en la vista ni en la restricción única.
- **Decisión:** pruebas HTTP con Testcontainers.
- **Por qué:** cubren seguridad, reglas, SQL y formato de respuesta de una vez.
- **Consecuencias y trade-offs:** necesitan Docker y tardan más en arrancar.
- **Dónde se ve:** `CobrosApiTest`.

### D-15 Un solo paquete, sin interfaces por capa
- **Tema:** arquitectura
- **Contexto:** son dos operaciones y dos entidades.
- **Alternativas consideradas:** arquitectura hexagonal: aísla el dominio, pero cada puerto tendría una sola implementación. Un paquete con controlador, servicio y repositorio: menos aislamiento y menos archivos.
- **Decisión:** controlador, servicio y repositorio en un paquete, con visibilidad de paquete.
- **Por qué:** un desarrollador junior debe poder extenderlo sin recorrer muchas capas.
- **Consecuencias y trade-offs:** si crece a más dominios, habrá que separarlo.
- **Dónde se ve:** `co.arrayan.cobros`.

### D-16 La IA como compañera de trabajo
- **Tema:** proceso
- **Contexto:** la prueba permite usar IA y tenía 120 minutos para tres partes.
- **Alternativas consideradas:** hacerlo todo a mano: control total, pero no alcanzaba a cubrir las tres partes con pruebas. Pedir la solución completa y entregarla sin mirar: era lo más rápido, pero no podría defenderla.
- **Decisión:** trabajé con Claude Code de forma cooperativa, en un ida y vuelta constante: pedir, revisar, probar, corregir y confirmar. La IA propuso el diseño y escribió buena parte del código, las pruebas y los documentos. Yo aprobé el diseño antes de construir, decidí cuándo pasar de una parte a la siguiente y levanté el proyecto en mi equipo para probarlo.
- **Por qué:** avanzar por partes me permitió entender cada una antes de seguir. Después de la Parte 1 me detuve a repasar cuál era el problema, qué alternativas había y qué se descartó. También frené la Parte 2 para publicar primero el repositorio, y pedí comprobar que el cliente estuviera en Angular y TypeScript.
- **Consecuencias y trade-offs:** avancé más de lo que habría logrado solo. A cambio, me toca estudiar a fondo lo que no escribí, porque respondo por todo lo que entrego.
- **Dónde se ve:** en todo el repositorio.

### D-17 Los 10 segundos ocurren antes de enviar la orden
- **Tema:** diseño
- **Contexto:** el cliente puede arrepentirse durante 10 segundos, pero la orden es firme desde que el Banco la recibe.
- **Alternativas consideradas:** enviar de inmediato y anular después: exige una anulación que el negocio prohíbe. Guardarla en el servidor como pendiente: sobrevive si se cierra la página, pero agrega un estado y un proceso que la confirme. Esperar en el navegador: simple y coherente con la regla, pero la orden se pierde si se cierra la página.
- **Decisión:** el navegador espera y luego envía. El cliente también puede enviar sin esperar.
- **Por qué:** mientras no se envía, el Banco no ha recibido nada y arrepentirse no contradice la regla.
- **Consecuencias y trade-offs:** la pantalla advierte que cerrar la página cancela el envío, y el navegador pide confirmación al salir.
- **Dónde se ve:** `detener-cobro.ts`, `detener-cobro.spec.ts`.

### D-18 «Detenido» solo se muestra cuando el Banco confirma
- **Tema:** diseño
- **Contexto:** hubo clientes que vieron «Cobro detenido» y el cobro se hizo, porque el aviso salió antes de que el Banco recibiera la orden.
- **Alternativas consideradas:** actualización optimista: se siente más rápida, pero es el error que originó las quejas. Esperar la respuesta y volver a consultar: cuesta una petición adicional.
- **Decisión:** el mensaje usa la respuesta del servidor y la lista se consulta otra vez.
- **Por qué:** el estado mostrado siempre viene del Banco. Además, una orden puede cambiar varios cobros de la lista.
- **Consecuencias y trade-offs:** el cliente espera un poco más.
- **Dónde se ve:** `cobros.ts` (`alCerrar`), `integracion.spec.ts`.

### D-19 La espera se acorta cerca de la hora límite
- **Tema:** diseño
- **Contexto:** cuenta la hora de recepción. Quien pulsa a las 7:59:55 p. m. enviaría a las 8:00:05.
- **Alternativas consideradas:** mantener siempre 10 segundos: el cliente cree que alcanzó y la orden se rechaza. Aceptar en el servidor la hora en que pulsó: contradice la regla y permite manipularla.
- **Decisión:** la espera es el menor valor entre 10 segundos y lo que falta menos 2 de margen, con un aviso antes de pulsar.
- **Por qué:** protege la intención del cliente, que es no pagar.
- **Consecuencias y trade-offs:** en los últimos segundos hay menos tiempo para arrepentirse, o ninguno. El margen de 2 segundos es una estimación.
- **Dónde se ve:** `espera` en `detener-cobro.ts`.

### D-20 Los plazos usan el reloj del Banco
- **Tema:** diseño
- **Contexto:** el reloj del equipo del cliente puede estar mal, y la fecha del sistema es configurable.
- **Alternativas consideradas:** usar el reloj del equipo: más simple, pero muestra plazos falsos.
- **Decisión:** la consulta devuelve `horaServidor` y el cliente calcula la diferencia.
- **Por qué:** la pantalla y el servidor coinciden sobre cuándo vence el plazo.
- **Consecuencias y trade-offs:** queda un error igual al tiempo de respuesta. El servidor siempre decide.
- **Dónde se ve:** `cobros.ts`, `CobroControlador.PaginaRespuesta`.

### D-21 Un fallo de red no se presenta como orden rechazada
- **Tema:** diseño
- **Contexto:** si la conexión se cae, no se sabe si el Banco recibió la orden.
- **Alternativas consideradas:** decir «no se envió»: puede ser falso. Reintentar automáticamente: seguro por D-04, pero el cliente pierde el control sobre una orden que no se anula.
- **Decisión:** los rechazos (4xx) muestran la razón del Banco. Los demás dicen que no hay confirmación y que reintentar no duplica la orden.
- **Por qué:** el cliente sabe qué pasó y qué puede hacer, y conserva el motivo.
- **Consecuencias y trade-offs:** al cerrar el formulario después de un intento, la lista se consulta de nuevo.
- **Dónde se ve:** `rechazoDelBanco`, `DetenerCobro.enviar`.

### D-22 Angular 21 con señales y formularios reactivos
- **Tema:** stack
- **Contexto:** se exige una versión con soporte, y el equipo tiene Node 22.20.
- **Alternativas consideradas:** Angular 22: más reciente, pero pide Node 22.22.3. Angular 20: funciona, pero su soporte terminó en noviembre de 2026.
- **Decisión:** Angular 21, estado con señales y formulario reactivo.
- **Por qué:** tiene soporte y no obliga a cambiar Node. En la 21, los formularios con señales todavía son experimentales.
- **Consecuencias y trade-offs:** habrá que subir de versión antes de que termine su soporte en 2027.
- **Dónde se ve:** `cliente/package.json`.

### D-23 Diálogo nativo y sin biblioteca de componentes
- **Tema:** diseño
- **Contexto:** una sola pantalla con un formulario, WCAG 2.2 AA y tres navegadores.
- **Alternativas consideradas:** Angular Material: componentes ya probados, con más peso y estilos que adaptar. Página aparte: más simple, pero saca al cliente de la lista.
- **Decisión:** elemento `<dialog>` y CSS propio.
- **Por qué:** el navegador resuelve el foco, Escape y el bloqueo del fondo.
- **Consecuencias y trade-offs:** el cliente pesa unos 66 kB comprimidos. Si crecen las pantallas, convendrá una biblioteca.
- **Dónde se ve:** `detener-cobro.html`.

### D-24 Accesibilidad revisada en navegadores reales
- **Tema:** pruebas
- **Contexto:** se pide WCAG 2.2 AA y compatibilidad con Chrome, Edge y Firefox.
- **Alternativas consideradas:** axe sobre jsdom: rápido, pero no calcula contraste ni tamaños. Solo revisión manual: no se repite en cada cambio.
- **Decisión:** Playwright con axe en cada estado de la pantalla, más comprobaciones de foco, teclado y ancho de 320 px.
- **Por qué:** encontró dos errores: el filtro se desbordaba a 320 px y una carrera al reabrir el formulario.
- **Consecuencias y trade-offs:** hay que descargar navegadores. Una revisión automática no detecta todos los problemas.
- **Dónde se ve:** `cliente/e2e/accesibilidad.spec.ts`.

### D-25 El motivo solo vive en la memoria del formulario
- **Tema:** seguridad
- **Contexto:** el motivo es un dato personal y el cliente no debe perderlo si falla el envío.
- **Alternativas consideradas:** guardarlo en `localStorage`: sobrevive a una recarga, pero queda en equipos compartidos.
- **Decisión:** se conserva mientras el formulario está abierto y no se escribe en la consola ni en el navegador.
- **Por qué:** cumple lo pedido sin dejar rastro.
- **Consecuencias y trade-offs:** si se recarga la página, se pierde.
- **Dónde se ve:** `detener-cobro.ts`.

### D-26 No publicar los resultados en vivo antes del 30 de diciembre
- **Tema:** operación
- **Contexto:** Operaciones propone 4 réplicas de 8 GB y volver al portal 3.3.0.
- **Alternativas consideradas:** aceptar la propuesta: el 30 usaría el 72 % de la red, sin margen si cae una réplica, y desde el 8 de enero necesitaría el 288 %. Corregir y publicar en dos días: no deja tiempo para una prueba de carga.
- **Decisión:** mantener 3.2.0 y publicar cuando el servidor filtre por cuenta.
- **Por qué:** más memoria retrasa la caída, pero no reduce el tráfico. Además, se enviaban cobros ajenos.
- **Consecuencias y trade-offs:** el 30 no habrá resultados en vivo.
- **Dónde se ve:** `INCIDENTE.md`.

### D-27 La guía de extensión se probó antes de escribirla
- **Tema:** proceso
- **Contexto:** un desarrollador junior debe poder seguirla sin ayuda.
- **Alternativas consideradas:** describir los pasos sin ejecutarlos: más rápido, pero omite casos. Dejar la extensión hecha en el repositorio: no se pidió.
- **Decisión:** aplicarla en una copia, pasar las pruebas y documentar esos pasos.
- **Por qué:** apareció un caso que no era evidente: una factura con orden puede tener cobros que siguen programados.
- **Consecuencias y trade-offs:** la guía queda atada a la estructura actual del código.
- **Dónde se ve:** `GUIA-EXTENSION.md`.

## Tiempo por parte
| Parte | Sugerido | Real | Horario |
|---|---|---|---|
| 1. API y persistencia | 30 min | 17 min | 18:20 a 18:37 |
| 2. Interfaz | 25 min | 24 min | 19:24 a 19:48, incluida la publicación del repositorio |
| 3. Incidente, riesgos y extensión | 20 min | 3 min de redacción | 20:01 a 20:04 |

La Parte 3 aparece corta porque el incidente se analizó al comienzo, al leer el enunciado, y ese tiempo está contado en la Parte 1. Entre las 20:01 y las 20:04, la IA redactó los documentos y probó la guía de extensión en una copia del proyecto.

`DECISIONES.md` se escribió durante cada parte. El tiempo restante fue de revisión y prueba manual. Después de la entrega solo aclaré esta sección y D-16.

## Verificación
Consulta de cobros con 50 usuarios simultáneos, 20.000 cobros y 10 segundos por escenario. Cliente, servidor y base de datos en el mismo equipo.

| Escenario | Peticiones/s | p50 | p95 | p99 | Errores |
|---|---|---|---|---|---|
| Primera página | 924 | 50 ms | 91 ms | 116 ms | 0 |
| Después de 10.000 cobros | 1.145 | 42 ms | 62 ms | 79 ms | 0 |
| Filtro DETENIDO | 1.332 | 37 ms | 52 ms | 68 ms | 0 |
| Filtro RECHAZADO | 755 | 63 ms | 99 ms | 117 ms | 0 |

No medí el registro de órdenes bajo carga ni con varias réplicas.

| Qué | Resultado |
|---|---|
| Pruebas del servidor | 22 pasan |
| Pruebas unitarias del cliente | 17 pasan |
| Accesibilidad y teclado en Chromium, Firefox y Edge | Sin incumplimientos detectados por axe |
| Recorrido completo contra la API real | Pasa en Chromium |

No probé con un lector de pantalla ni con usuarios.

## Lo que dejé fuera y por qué
- **Ejecución de los cobros:** el enunciado la excluye. S-07 deja escrito de qué debe leer el motor.
- **Resultados en vivo:** no se piden en el corte y fueron el origen del incidente.

## Si tuviera más tiempo
- Probaría la pantalla con NVDA; axe no reemplaza una prueba con lector de pantalla.
- Mediría el registro de órdenes con concurrencia y dos réplicas del servidor.
