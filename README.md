# PistaMunicipal

PistaMunicipal permite a un municipio gestionar la reserva de una única pista de pádel. Los vecinos se registran y reservan desde su propia cuenta. El personal municipal dispone de un panel de administración.

## Acceso y permisos

La aplicación abre en la pantalla de acceso. Al iniciar sesión o registrarte, se abre el calendario. Al cerrar sesión vuelves al acceso. Si abres una ruta protegida sin sesión o esta caduca, la aplicación te lleva a `/acceso` y recupera el destino al volver a entrar, según los permisos de tu cuenta. Puedes recargar una vista o usar Atrás y Adelante en el navegador.

La API requiere un token para consultar la pista, las normas, la disponibilidad y los partidos abiertos. Las excepciones de acceso anónimo de la API son `POST /api/login`, `POST /api/registro`, `POST /api/recuperar-contrasena` y `POST /api/restablecer-contrasena`. Las rutas protegidas responden con `401` si falta un token válido y con `403` si la cuenta carece del permiso requerido.

El rol `VECINO` permite consultar **Mis reservas**, reservar para sí mismo, publicar partidos, ocupar una plaza y dejarla. El rol `ADMIN` también puede publicar partidos abiertos, ocupar una plaza y dejarla desde **Mis partidos**. El panel municipal permite consultar reservas, gestionar el horario semanal, bloquear franjas y cancelar reservas indicando un motivo. La creación de reservas a nombre de terceros se retiró.

Las vistas principales tienen rutas propias. `/calendario`, `/partidos-abiertos` y `/mi-cuenta` requieren sesión. `/mis-reservas` corresponde al vecino y `/gestion` y `/mis-partidos` al administrador. El acceso, el registro y la recuperación usan `/acceso`, `/registro` y `/recuperar-contrasena`.

## Arranque en Windows con Docker Desktop

Desde PowerShell, en la raíz del proyecto, ejecuta estos comandos para preparar una demo local.

```powershell
if (-not (Test-Path .env)) {
    Copy-Item .env.example .env
}
$secretoPista = [guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N')
(Get-Content .env -Encoding utf8 -Raw).Replace('PISTA_JWT_SECRET=', "PISTA_JWT_SECRET=$secretoPista").Replace('PISTA_ADMIN_PASSWORD=', 'PISTA_ADMIN_PASSWORD=SoloDemo2026') | Set-Content .env -Encoding utf8
docker compose up --build -d
```

- Aplicación en [localhost:3191](http://localhost:3191).
- API en `http://localhost:8191/api`. Las consultas requieren un token.
- El volumen `pista-municipal_datos` contiene la base H2. Se conserva al ejecutar `docker compose down`.
- El administrador se crea al iniciar por primera vez con el correo configurado. Cambiar la contraseña de entorno después de crearlo no modifica su contraseña guardada.
- La contraseña del ejemplo es ficticia y está pensada para una demo local.

## Recuperar contraseña

Configura el SMTP del backend con `SPRING_MAIL_HOST`, `SPRING_MAIL_PORT`, `SPRING_MAIL_USERNAME` y `SPRING_MAIL_PASSWORD`. Si el proveedor requiere STARTTLS, activa `SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_ENABLE=true` y `SPRING_MAIL_PROPERTIES_MAIL_SMTP_AUTH=true`. Configura también `PISTA_CORREO_REMITENTE` y `PISTA_URL_PUBLICA` con la dirección base del frontend, por ejemplo `http://localhost:3191` para una demo local.

Con Docker Compose, añade estas variables a `.env` y vuelve a ejecutar `docker compose up --build -d`. Si arrancas con Maven, exporta las variables en la terminal del backend antes de iniciarlo. Usa HTTPS para la dirección del frontend en producción.

Desde **Iniciar sesión**, pulsa **¿Has olvidado tu contraseña?**. El enlace que llega por correo caduca a los 30 minutos y solo sirve una vez. Al guardar la nueva contraseña se invalidan las sesiones anteriores.

## Información legal del pie

Configura `REACT_APP_ENTIDAD_TITULAR` con el nombre oficial del ayuntamiento y las variables `REACT_APP_AVISO_LEGAL_URL`, `REACT_APP_PRIVACIDAD_URL` y `REACT_APP_ACCESIBILIDAD_URL` con los enlaces HTTPS oficiales aplicables a PistaMunicipal. En Docker Compose, configura estas variables en `.env` y reconstruye el frontend con `docker compose up --build -d`. En desarrollo, defínelas en la terminal del frontend antes de ejecutar `npm.cmd start`.

Para publicar el servicio, el ayuntamiento debe aportar su identificación y contacto, la información de privacidad aplicable al tratamiento de cuentas, reservas y partidos, y la declaración de accesibilidad del servicio. La información de privacidad debe cubrir el responsable y el contacto del delegado de protección de datos, finalidades, base jurídica, conservación, destinatarios y transferencias cuando procedan, derechos y reclamación. La declaración de accesibilidad debe reflejar la evaluación del sitio, el contenido inaccesible, si lo hay, y los canales de comunicación y reclamación. Si falta un enlace, el pie indica que el documento está pendiente. Para el registro, la información de privacidad debe estar disponible antes de enviar el formulario.

## Probar ambos perfiles

1. En la pantalla de acceso pulsa **Crear cuenta**. Introduce tu nombre. Los apellidos y el teléfono son opcionales. Usa, por ejemplo, `usuario@example.test` y `VecinoDemo2026`. Tras el registro se inicia la sesión. Para probar el inicio de sesión, ciérrala y vuelve a entrar con esos datos.
2. En el calendario, selecciona un bloque libre para mañana y elige una duración de 30, 60 o 90 minutos. Revisa la selección y pulsa **Confirmar reserva**. Abre **Mis reservas** para verla.
3. Cierra sesión y entra con `admin@example.test` y `SoloDemo2026`, o con las credenciales de administrador de tu `.env`. La reserva aparece en el **Panel de administración**.
4. Cancélala indicando un motivo. Crea un bloqueo de mantenimiento en una franja futura y comprueba su estado en **Calendario**.

## Partidos abiertos

En el calendario, elige el inicio y la duración. En **Tipo de reserva**, selecciona **Partido abierto**, escoge tu posición y pulsa **Publicar partido**. En la primera participación se pide un alias público, por ejemplo «Ana G.». Desde ese momento la pista queda reservada aunque el partido tenga plazas libres. **Reserva privada** sigue siendo la opción inicial para los vecinos. El administrador confirma directamente como partido abierto.

Cierra sesión y crea una segunda cuenta de vecino o inicia sesión con ella. Abre **Partidos abiertos**, elige una posición libre y pulsa **Confirmar mi plaza**. Las fichas muestran la hora local de la pista, las cuatro posiciones y el estado de partido completo. El alias es el único dato personal de los jugadores que aparece en la ficha. Cada partido usa una referencia independiente de la reserva.

En **Mis reservas**, quien se une puede **Dejar mi plaza** hasta el inicio. Quien organiza puede **Cancelar partido completo** dentro del plazo configurado. La cancelación administrativa conserva su motivo. Cancelar el partido libera la pista y todas las plazas. El límite de una reserva al día y tres activas incluye las participaciones, contando cada partido una vez por persona.

El esquema H2 añade el alias, una referencia opcional de partido en la reserva y la tabla `plazas_partido`. Las reservas anteriores siguen siendo privadas y conservan sus datos históricos.

## Gestión municipal e historial

El panel permite consultar el historial, cambiar el horario semanal, bloquear intervalos por mantenimiento, incidencias o torneos y cancelar dando un motivo. Si un bloqueo coincide con reservas confirmadas, el panel muestra cuáles son y rechaza el intervalo completo.

Las reservas manuales antiguas conservan el titular, el origen y el administrador que las gestionó. Siguen en el historial municipal y, si están próximas, aparecen en **Mis reservas** del titular. Se aplica el plazo de cancelación habitual. Las reservas nuevas se crean desde la sesión del propio vecino.


## Arranque sin Docker

Con Java 21 y Node.js, abre dos terminales de PowerShell desde la raíz. En la primera:

```powershell
Set-Location backend
$env:PISTA_JWT_SECRET = [guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N')
$env:PISTA_ADMIN_EMAIL = 'admin@example.test'
$env:PISTA_ADMIN_PASSWORD = 'SoloDemo2026'
.\mvnw.cmd spring-boot:run
```

El backend escucha en el puerto `8191`. En la segunda terminal, arranca el frontend en el puerto `3191`.

```powershell
Set-Location frontend
npm.cmd ci
$env:PORT = '3191'
$env:BROWSER = 'none'
npm.cmd start
```

## Dónde se guardan los datos

| Entorno | Base H2 |
| --- | --- |
| Windows desde `backend` | `jdbc:h2:file:./data/pista-municipal`. El archivo es `backend/data/pista-municipal.mv.db`. La ruta relativa se resuelve desde el directorio de trabajo del backend. |
| Docker Compose | `jdbc:h2:file:/datos/pista-municipal`. El archivo `/datos/pista-municipal.mv.db` está en el volumen nombrado `pista-municipal_datos` con el nombre de proyecto por defecto. Docker Desktop administra su ubicación. |
| Demo reproducible en Windows | `backend/data-demo/ayuntamiento.mv.db`, seleccionada explícitamente con `PISTA_DB_URL`. |
| Verificación anterior de persistencia en Windows | `backend/data-demo/verificacion-persistencia.mv.db`. Este archivo contiene los datos ficticios de aquella prueba de reinicio. |
| Pruebas de integración | `jdbc:h2:mem:pista-test`. Los datos viven en el proceso de pruebas, sin archivo persistente. |

El archivo H2 guarda cuentas, reservas, plazas de partidos, horarios y bloqueos. El frontend de desarrollo dirige las llamadas a la API mediante un proxy y Nginx cumple la misma función en Docker. Los dos directorios de datos locales quedan fuera de Git. Con el backend detenido se puede copiar el archivo H2 como respaldo. En Docker, `docker compose restart` y `docker compose down` conservan el volumen. `docker compose down -v` lo elimina junto con los datos.

## Demo aislada y comprobación de persistencia en Windows

En una terminal PowerShell, desde la raíz, ejecuta:

```powershell
Set-Location backend
$env:PISTA_DB_URL = 'jdbc:h2:file:./data-demo/ayuntamiento'
$env:PISTA_DB_USER = 'sa'
$env:PISTA_DB_PASSWORD = ''
$env:SERVER_PORT = '8192'
$env:SERVER_ADDRESS = '127.0.0.1'
$env:PISTA_JWT_SECRET = [guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N')
$env:PISTA_ADMIN_EMAIL = 'admin@example.test'
$env:PISTA_ADMIN_PASSWORD = 'SoloDemo2026'
.\mvnw.cmd spring-boot:run
```

En otra terminal, desde la raíz:

```powershell
Set-Location frontend
npm.cmd ci
$env:PORT = '3192'
$env:HOST = '127.0.0.1'
$env:BROWSER = 'none'
$env:PISTA_API_PROXY = 'http://127.0.0.1:8192'
npm.cmd start
```

1. Abre [localhost:3192](http://127.0.0.1:3192). Crea la cuenta ficticia `usuario@example.test` con `VecinoDemo2026`. Elige un inicio libre para mañana, selecciona 60 minutos si los dos bloques están disponibles y confirma.
2. Entra al panel municipal como `admin@example.test` con `SoloDemo2026`. Bloquea una franja distinta para mañana con el motivo «Mantenimiento de demo».
3. En **Calendario**, comprueba los estados **Ocupada** y **Bloqueada**. Guarda la fecha y las horas.
4. Detén ambos servicios con `Ctrl+C`. En las mismas terminales, ejecuta de nuevo `.\mvnw.cmd spring-boot:run` y `npm.cmd start` respectivamente. Las variables de la terminal conservan la ruta de la base y la clave de sesión.
5. Comprueba los dos estados en la misma fecha, la reserva en **Mis reservas** y la reserva y el bloqueo con su motivo en el **Panel de administración**.

## Reglas iniciales de demo

| Regla | Valor inicial |
| --- | --- |
| Apertura | Todos los días, de 09:00 a 21:00 |
| Duración | 30, 60 o 90 minutos en bloques libres y consecutivos del mismo día |
| Límite diario por vecino | Una reserva no cancelada por día de juego en la zona del municipio |
| Antelación máxima | Hasta 14 días naturales después de hoy, inclusive |
| Cancelación por el vecino | Hasta 4 horas antes del inicio, inclusive |
| Límite por vecino | 3 reservas activas simultáneas, incluidas las empezadas hasta que finalicen |
| Zona horaria | `Europe/Madrid`, configurable a `Atlantic/Canary` |

La antelación, el plazo de cancelación y la zona se configuran mediante las variables de `.env.example`. Los bloques de 30 minutos, el límite diario y el máximo de tres reservas activas son reglas fijas. El panel permite cambiar el horario semanal de cada día o cerrarlo. Si una reserva futura quedaría fuera del horario nuevo o coincidiría con un bloqueo, el panel pide resolver antes esa reserva mediante la cancelación motivada. Los bloqueos se introducen en hora municipal. En el cambio de otoño, un bloqueo con una hora repetida abarca desde la primera ocurrencia de su inicio hasta la última ocurrencia de su fin. Las horas inexistentes durante el cambio de primavera se rechazan.

Las fechas del calendario y el horizonte de reserva se calculan en la zona del municipio. Las franjas tienen duración real en minutos. Los plazos de cancelación se calculan desde el inicio en la zona municipal y expresan horas transcurridas. La API y la base guardan el inicio y fin como instantes UTC. El navegador formatea las horas con la zona de la pista.

La confirmación online usa `POST /api/reservas` con `inicio` en UTC, `bloques` entre 1 y 3 y la cabecera `Idempotency-Key`. El titular se obtiene de la sesión. Por ejemplo, enviar dos bloques reserva 60 minutos y consume una sola reserva en ambos límites. Una reserva finalizada sigue contando para su día de juego. El límite de tres activas solo incluye las futuras y las que están en curso. Repetir una confirmación con la misma cuenta, clave, inicio, duración, modalidad y posición del organizador cuando corresponda conserva su resultado. El backend coordina los cambios de horario, bloqueos y confirmaciones con un bloqueo transaccional sobre la fila de la pista. H2 se ejecuta en el proceso del backend y el despliegue usa una sola instancia de ese servicio.

## Dónde está cada funcionalidad

| Funcionalidad | Backend en `com.miguelgalende.pista_municipal` | Frontend en `frontend/src` |
| --- | --- | --- |
| Portada, calendario y reserva online | `disponibilidad/` expone la disponibilidad y la configuración de la pista. `reserva/` valida y confirma las franjas. | `inicio/` contiene la bienvenida para visitantes. `calendario/` contiene la cuadrícula y la confirmación tras el acceso. |
| Acceso y cuentas de vecinos | `usuario/` contiene el registro y el acceso. `security/` aplica los permisos y verifica el JWT. | `acceso/` contiene el formulario de acceso y registro. |
| Partidos abiertos | `reserva/Partidos.java` gestiona las plazas y `AgendaPista.java` comparte el bloqueo y los límites con la confirmación. | `partidos/` contiene el listado y el selector de posiciones. |
| Mis reservas | `reserva/ReservasController.java` expone el listado y la cancelación del titular. | `mis-reservas/` contiene el listado y la acción de cancelar. |
| Gestión municipal | `reserva/GestionMunicipalController.java` expone el historial, la cancelación municipal, los horarios y los bloqueos. `Reservas.java` concentra las operaciones que comparten el bloqueo transaccional. | `gestion-municipal/` contiene el panel municipal. |

`PistaMunicipalApplication.java` sigue en el paquete raíz y `configuracion/` contiene las propiedades, el reloj y los errores comunes de la API. Los recursos de Spring están en `backend/src/main/resources`. Las pruebas de integración que cruzan varias funcionalidades están en `backend/src/test`.

`frontend/src/App.jsx` coordina la navegación, la sesión y el paso del calendario al acceso. Los estilos de cada recorrido están junto a sus componentes, y `styles.css` contiene la presentación compartida.

## Archivos locales

Maven y el soporte de Java del IDE escriben compilados en carpetas `target`. Si el IDE conserva la ruta de la copia anterior del proyecto puede reaparecer `pista-municipal/target`. Git ignora todas las carpetas `target`, además de `frontend/node_modules`, `frontend/build` y `frontend/coverage`.


## Pruebas

```powershell
Set-Location backend
.\mvnw.cmd clean test
Set-Location ..\frontend
npm.cmd ci
$env:CI = 'true'
npm.cmd test -- --watchAll=false --runInBand
npm.cmd run build
```

PistaMunicipal usa Spring Boot 3.5.8, Java 21 y Maven 3.9.11. TeraPadel es un proyecto independiente que sirvió como referencia técnica. Se adaptaron la firma y validación JWT, el filtro Bearer, las reglas de acceso de Spring Security, la separación entre horario semanal, bloqueos y ocupación, y la confirmación idempotente. El frontend adapta el cliente HTTP, el patrón de selección de franjas y el formulario de acceso de TeraPadel.
