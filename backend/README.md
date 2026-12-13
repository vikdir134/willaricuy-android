# Backend de alertas comunitarias

Android consulta esta API y el servidor se conecta a PostgreSQL. Este módulo usa Node.js 22 o superior.

## Conectar la base de datos

Desde la carpeta `backend`, revisa que exista `.env`. Si falta, copia `.env.example` a `.env` y rellena las variables `PGHOST`, `PGPORT`, `PGDATABASE`, `PGUSER` y `PGPASSWORD`. Git ignora el archivo con los valores reales.

```powershell
npm.cmd ci
npm.cmd run db:verificar
```

`db:verificar` ejecuta [una consulta de solo lectura](sql/001_alertas_comunitarias.sql) que comprueba las tablas y firmas de funciones del esquema `willaricuy`. Lista los objetos ausentes e informa por separado sobre el foro. Para Supabase, usa `PGSSL=true` y `PGSSLROOTCERT=prod-ca-2021.crt`. La ruta del certificado puede ser absoluta o relativa a `backend`.

Si el equipo ya instaló el modelo 2.1 y la verificación pasa, las alertas no requieren migraciones. Para una base vacía usa una sola vez el archivo del equipo `BaseDatos/01_modelo_willaricuy.sql`. El rol de la API debe tener acceso privado al esquema, las tablas, las secuencias y las funciones necesarias. Conserva RLS y las credenciales de PostgreSQL en el servidor.

Para arrancar la API comprueba antes la base elegida. El servidor inicia la limpieza de ubicaciones y alertas comunitarias vencidas y procesa los avisos si configuraste FCM.

```powershell
npm.cmd start
```

En [la ruta de salud](http://127.0.0.1:3000/api/salud), `migracion` indica si existen los objetos de alertas y `foro` identifica la instalación independiente del foro.

## Emisión y participación

- La primera emisión registra una instalación invitada si la credencial es nueva. El servidor almacena el SHA-256 de la credencial. Una solicitud repetida con el mismo UUID devuelve la misma alerta durante su conservación. Cada cuenta puede crear hasta tres alertas en cinco minutos.
- Para recibir se requiere que la autenticación del equipo vincule el dispositivo a una cuenta `REGISTRADO` y `ACTIVO` con identidad verificada en `identidad_acceso`. El inicio de sesión general aún está pendiente en Android. La integración debe usar la misma credencial de `InstalacionComunitaria.token()` y asociar su resumen a `dispositivo.credencial_hash` desde el servidor tras verificar la identidad. El UUID que facilite el cliente, la cuenta del foro y el token FCM no acreditan la identidad.
- Android consulta `GET /api/comunidad/participacion` antes de pedir GPS. Se activa con `PUT` en la misma ruta, con `activo`, `tokenFcm`, `latitud`, `longitud`, `precisionM` y `edadMs`. Al pausar se envía únicamente `{"activo":false}` y el modelo retira las muestras de todos los dispositivos de la cuenta.
- Tanto la activación como la emisión requieren una muestra de hasta dos minutos con margen de hasta 100 m. Android redondea a tres decimales la posición del receptor y la disponibilidad vence 15 minutos después de la captura. La emisión incluye el UUID en `id` y la posición del emisor. La función `preparar_alerta_comunitaria` elige a las personas habilitadas en un radio de 1 km y crea sus avisos.
- La alerta dura una hora como máximo. El emisor puede cancelarla. El receptor solo accede a la zona redondeada a dos decimales tras aceptar. El cierre impide consultar el mapa. El servidor limpia las posiciones vencidas y conserva los metadatos hasta 24 horas tras el cierre o hasta 30 días si se autorizó el historial.

## Pruebas locales

Con PostgreSQL local, Node.js y las dependencias instaladas, ejecuta `npm.cmd test` desde `backend`. En la sesión de PowerShell define `PGHOST=127.0.0.1`, `PGPORT`, `PGUSER` y `PGPASSWORD` de una instancia local de pruebas con permiso para crear bases. Las pruebas exigen esos valores antes de leer `.env`. Buscan el modelo del equipo en `../../BaseDatos/01_modelo_willaricuy.sql` o en la ruta indicada por `MODELO_WILLARICUY`.

La suite crea una base temporal de nombre aleatorio, instala el modelo, prueba las rutas HTTP con identidades ficticias, simula FCM y retira la base al terminar. No requiere credenciales de Supabase ni de Firebase.

## Abrir la app con este backend

Desde la raíz de Android, esta compilación de depuración conecta el emulador a la API local.

```powershell
.\gradlew.bat assembleDebug -PAPI_COMUNITARIA_URL=http://10.0.2.2:3000
```

Para usar **Run** desde Android Studio con el mismo servidor, crea `willaricuy.local.properties` en la raíz del proyecto y agrega `API_COMUNITARIA_URL=http://10.0.2.2:3000`. Ajusta el puerto al que usa tu backend. Git ignora ese archivo. La opción `-PAPI_COMUNITARIA_URL` y la variable de entorno tienen prioridad sobre el archivo local.

Con un teléfono conectado por ADB, usa `adb reverse tcp:3000 tcp:3000` y compila con `-PAPI_COMUNITARIA_URL=http://127.0.0.1:3000`. Para instalar la app fuera de ese entorno, publica la API detrás de un proxy HTTPS y compila con la URL pública HTTPS. Para probar entre dos instalaciones, habilita la recepción en una y emite una alerta desde la otra, con ambas ubicaciones dentro del radio de 1 km.

## Activar los avisos FCM

1. Registra la app Android `com.example.willaricuy` en Firebase y coloca su `google-services.json` en `app/`.
2. Habilita Firebase Cloud Messaging API para el proyecto. En el backend configura `FIREBASE_PROJECT_ID` y credenciales de aplicación de Google con permiso de envío. Si usas un archivo de cuenta de servicio, guárdalo fuera del repositorio y señala su ruta en `GOOGLE_APPLICATION_CREDENTIALS`. [Configuración de FCM HTTP v1](https://firebase.google.com/docs/cloud-messaging/send/v1-api)
3. Reinicia el backend, instala la app, concede permiso para avisos y activa la recepción. Para recibir avisos por FCM, el dispositivo tiene que poder conectarse a Google Play Services.

El modelo requiere un token push y permiso de notificaciones para seleccionar receptores. Si el servidor tiene desactivado FCM, los avisos quedan en cola y la bandeja permite consultar las solicitudes ya asignadas. El aviso lleva solo el ID y la app consulta el estado al abrirlo.

## Foro y revisión de publicaciones

`db:migrar` aplica únicamente [002_foro_comunitario.sql](sql/002_foro_comunitario.sql). Android usa la misma `API_COMUNITARIA_URL` y abre el foro desde **Guía**. La lectura y el mapa están disponibles para visitantes. Para publicar se crea una cuenta del foro con nombre de usuario y contraseña. El autor puede consultar el estado en **Mis publicaciones**.

Desde `backend`, el equipo revisor usa la conexión privada a PostgreSQL para ver los envíos y decidir qué texto se publica.

```powershell
npm.cmd run foro:revisar -- pendientes
npm.cmd run foro:revisar -- ver <id>
npm.cmd run foro:revisar -- foto <id> evidencia.jpg
npm.cmd run foro:revisar -- aprobar <id> texto-publico.txt
npm.cmd run foro:revisar -- rechazar <id>
```

Para publicar el relato tal como se envió, omite `texto-publico.txt` al aprobar. Revisa que el texto público no identifique a personas ni revele direcciones. La referencia del lugar y la foto se guardan para el equipo revisor y quedan fuera de la API pública. El mapa agrupa por distrito los avisos comunitarios aprobados. La etiqueta de aviso describe lo reportado por la comunidad.

## Dónde está cada parte

- [servidor.js](src/servidor.js) recibe las solicitudes y valida sus datos.
- [servicio.js](src/servicio.js) reúne las operaciones de emisión, recepción, respuesta y cancelación.
- [consultas.js](src/consultas.js) contiene las consultas parametrizadas que ejecuta PostgreSQL.
- [notificaciones.js](src/notificaciones.js) toma los avisos pendientes, llama a Firebase y programa reintentos.
- [db.js](src/db.js) lee la configuración y abre las conexiones a PostgreSQL.
- [alertas.test.js](test/alertas.test.js) cubre el flujo comunitario sobre el modelo original.
