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
    $secretoPista = [guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N')
    (Get-Content .env.example -Encoding utf8 -Raw).Replace('PISTA_JWT_SECRET=', "PISTA_JWT_SECRET=$secretoPista").Replace('PISTA_ADMIN_PASSWORD=', 'PISTA_ADMIN_PASSWORD=SoloDemo2026') | Set-Content .env -Encoding utf8
}
docker compose up --build -d
```

- Aplicación en [localhost:3191](http://localhost:3191).
- API en `http://localhost:8191/api`. Las consultas requieren un token.
- El volumen `pista-municipal_mongo_datos` contiene MongoDB. `docker compose stop` y `docker compose down` conservan sus datos.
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

MongoDB guarda el partido y sus plazas en el documento de la reserva. Cada plaza referencia su cuenta y la ficha pública usa el alias.

## Gestión municipal e historial

El panel permite consultar el historial, cambiar el horario semanal, bloquear intervalos por mantenimiento, incidencias o torneos y cancelar dando un motivo. Si un bloqueo coincide con reservas confirmadas, el panel muestra cuáles son y rechaza el intervalo completo.

Las reservas manuales antiguas conservan el titular, el origen y el administrador que las gestionó. Siguen en el historial municipal y, si están próximas, aparecen en **Mis reservas** del titular. Se aplica el plazo de cancelación habitual. Las reservas nuevas se crean desde la sesión del propio vecino.


## Arranque sin Docker

Con Java 21 y Node.js, usa un replica set MongoDB. Puedes iniciarlo con `docker compose up -d mongo mongo-init`, después de configurar el secreto de la demo, o usar un replica set externo. En una terminal PowerShell desde la raíz:

```powershell
Set-Location backend
$env:MONGODB_URI = 'mongodb://127.0.0.1:27019/?replicaSet=pista&directConnection=true'
$env:MONGODB_DATABASE = 'pista_municipal'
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

## MongoDB y copias de seguridad

`MONGODB_URI` configura la conexión al replica set y `MONGODB_DATABASE` el nombre de la base. Compose usa por defecto `mongodb://mongo:27017/?replicaSet=pista` y `pista_municipal`. El puerto local de MongoDB se publica solo en `127.0.0.1` y se puede cambiar con `PISTA_MONGO_PORT`. La conexión local del ejemplo usa `directConnection=true` para el miembro de desarrollo, cuyo nombre interno es `mongo`. Para un despliegue usa un replica set protegido con autenticación y TLS, con la URI suministrada como secreto del entorno.

Para un respaldo consistente de la base de la demo, detén el backend mientras dura la copia. Desde la raíz:

```powershell
docker compose stop backend
docker compose exec -T mongo mongodump --db pista_municipal --archive=/tmp/pista.archive
New-Item -ItemType Directory -Force backend/data | Out-Null
docker compose cp mongo:/tmp/pista.archive ./backend/data/pista.archive
docker compose start backend
```

Guarda el archivo de respaldo fuera de Git. Para verificarlo, restáuralo en una base vacía con `mongorestore --archive=/tmp/pista.archive --nsFrom='pista_municipal.*' --nsTo='pista_restaurada.*'` y compara los recuentos antes de cambiar `MONGODB_DATABASE`. `docker compose down -v` elimina el volumen.

## Migración desde H2

1. Detén el backend que usa H2. Copia `backend/data/pista-municipal.mv.db` a un fichero `respaldo-*.mv.db` dentro de `backend/data` y verifica que ambos tienen el mismo SHA-256 con `Get-FileHash`. Conserva el original y, si usabas la versión Docker con H2, su volumen histórico.
2. Arranca MongoDB con el replica set listo y usa una base dedicada, con el backend de destino detenido durante la importación. Desde `backend`, sustituye el nombre de archivo por el del respaldo:

```powershell
$env:MONGODB_URI = 'mongodb://127.0.0.1:27019/?replicaSet=pista&directConnection=true'
$env:MONGODB_DATABASE = 'pista_municipal'
.\mvnw.cmd -Pimportar-h2 spring-boot:run '-Dspring-boot.run.main-class=com.miguelgalende.pista_municipal.migracion.ImportarH2' '-Dspring-boot.run.arguments=--simular data/respaldo-migracion.mv.db'
.\mvnw.cmd -Pimportar-h2 spring-boot:run '-Dspring-boot.run.main-class=com.miguelgalende.pista_municipal.migracion.ImportarH2' '-Dspring-boot.run.arguments=--importar data/respaldo-migracion.mv.db'
```

El importador abre el respaldo en solo lectura, valida las referencias y muestra los recuentos de cuentas, reservas, partidos, plazas, horarios, bloqueos y rechazos. La importación se puede repetir antes de que el destino reciba escrituras del backend. Usa `--verificar` en lugar de `--importar` para comparar el respaldo con el destino sin insertar documentos. Si hay documentos distintos con los mismos identificadores o filas incompatibles, interrumpe la operación con un diagnóstico. Si el origen usa credenciales H2 distintas, proporciona `PISTA_DB_USER` y `PISTA_DB_PASSWORD` solo en la terminal de importación.

3. Tras comparar recuentos y contenido, arranca el backend con la base importada y verifica el calendario y el historial. Para preservar las sesiones vigentes, usa el mismo secreto JWT que empleaba el backend anterior. Como H2 queda congelada tras el cambio, cualquier vuelta al origen debe tener en cuenta las escrituras posteriores en MongoDB.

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

La confirmación online usa `POST /api/reservas` con `inicio` en UTC, `bloques` entre 1 y 3 y la cabecera `Idempotency-Key`. El titular se obtiene de la sesión. Por ejemplo, enviar dos bloques reserva 60 minutos y consume una sola reserva en ambos límites. Una reserva finalizada sigue contando para su día de juego. El límite de tres activas solo incluye las futuras y las que están en curso. Repetir una confirmación con la misma cuenta, clave, inicio, duración, modalidad y posición del organizador cuando corresponda conserva su resultado. Las operaciones de agenda modifican primero un documento común de coordinación en una transacción del replica set. Los reintentos del driver vuelven a evaluar la disponibilidad y los límites ante conflictos transitorios.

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

Inicia un replica set dedicado, por ejemplo con `docker run -d --name pista-mongo-pruebas -p 127.0.0.1:27018:27017 mongo:8.0 --replSet pista --bind_ip_all`. Cuando responda, inicialízalo con `docker exec pista-mongo-pruebas mongosh --eval "rs.initiate({_id:'pista',members:[{_id:0,host:'localhost:27017'}]})"`. Maven crea una base aleatoria y la elimina al terminar. Usa una URI de pruebas independiente de desarrollo y producción.

```powershell
$env:PISTA_MONGO_TEST_URI = 'mongodb://127.0.0.1:27018/?replicaSet=pista&directConnection=true'
Set-Location backend
.\mvnw.cmd clean test
Set-Location ..\frontend
npm.cmd ci
$env:CI = 'true'
npm.cmd test -- --watchAll=false --runInBand
npm.cmd run build
```

PistaMunicipal usa Spring Boot 3.5.8, Java 21 y Maven 3.9.11. TeraPadel es un proyecto independiente que sirvió como referencia técnica. Se adaptaron la firma y validación JWT, el filtro Bearer, las reglas de acceso de Spring Security, la separación entre horario semanal, bloqueos y ocupación, y la confirmación idempotente. El frontend adapta el cliente HTTP, el patrón de selección de franjas y el formulario de acceso de TeraPadel.
