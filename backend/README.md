# Backend de alertas comunitarias

Android consulta esta API y el servidor se conecta a PostgreSQL. Este módulo usa Node.js 22 o superior.

## Conectar la base de datos

Desde la carpeta `backend`, revisa que exista `.env`. Si falta, copia `.env.example` a `.env` y rellena las variables `PGHOST`, `PGPORT`, `PGDATABASE`, `PGUSER` y `PGPASSWORD`. Git ignora el archivo con los valores reales.

```powershell
npm.cmd ci
npm.cmd run db:verificar
```

`db:verificar` ejecuta [una consulta de solo lectura](sql/001_alertas_comunitarias.sql) que comprueba las tablas y firmas de funciones del esquema `willaricuy`. Lista los objetos ausentes e informa por separado sobre el foro. Para Supabase, usa `PGSSL=true` y `PGSSLROOTCERT=prod-ca-2021.crt`. La ruta del certificado puede ser absoluta o relativa a `backend`.

Para una base vacía, instala primero el modelo original del equipo `BaseDatos/01_modelo_willaricuy.sql`. Si el esquema `willaricuy` ya está instalado, conserva sus tablas y funciones. El rol privado de la API necesita permisos de acceso sin desactivar RLS.

`npm.cmd run db:migrar` comprueba el modelo antes de ejecutar los scripts 002 a 006. Revisa el destino y haz una prueba en una base local antes de aplicarlos en Supabase. El archivo 001 solo verifica el modelo. `db:verificar` indica por separado si faltan cuenta, foro, roles o sus vínculos y devuelve un código distinto de cero si falta alguna parte de la base.

Para arrancar la API comprueba antes la base elegida. El servidor inicia la limpieza de ubicaciones y alertas comunitarias vencidas y procesa los avisos si configuraste FCM.

```powershell
npm.cmd start
```

En [la ruta de salud](http://127.0.0.1:3000/api/salud), `migracion` indica si existen los objetos de alertas y `foro` identifica la instalación independiente del foro.

## Emisión y participación

- La primera emisión registra una instalación invitada si la credencial es nueva. El servidor almacena el SHA-256 de la credencial. Una solicitud repetida con el mismo UUID devuelve la misma alerta durante su conservación. Cada cuenta puede crear hasta tres alertas en cinco minutos.
- Inicia sesión con una cuenta de Perfil. Al activar Participación elige el mismo correo en Google. El servidor valida el token de Google, la audiencia, el correo verificado y un reto de un solo uso que vence a los cinco minutos. El identificador estable de Google vincula la cuenta con `willaricuy.identidad_acceso`. Cada sesión recibe su propio dispositivo con su misma fecha de vencimiento. Cerrar sesión en el servidor revoca ese dispositivo y retira su ubicación y token push. Una sesión nueva requiere verificar otra vez.
- Android consulta `GET /api/comunidad/participacion` antes de pedir GPS. Se activa con `PUT` en la misma ruta, con `activo`, `tokenFcm`, `latitud`, `longitud`, `precisionM` y `edadMs`. Al pausar se envía únicamente `{"activo":false}` y el modelo retira las muestras de todos los dispositivos de la cuenta.
- Tanto la activación como la emisión requieren una muestra de hasta dos minutos con margen de hasta 100 m. Android redondea a tres decimales la posición del receptor y la disponibilidad vence 15 minutos después de la captura. La emisión incluye el UUID en `id` y la posición del emisor. La función `preparar_alerta_comunitaria` elige a las personas habilitadas en un radio de 1 km y crea sus avisos.
- La alerta dura una hora como máximo. El emisor puede cancelarla. El receptor solo accede a la zona redondeada a dos decimales tras aceptar. El cierre impide consultar el mapa. El servidor limpia las posiciones vencidas y conserva los metadatos hasta 24 horas tras el cierre o hasta 30 días si se autorizó el historial.

## Pruebas locales

Con PostgreSQL local, Node.js y las dependencias instaladas, ejecuta `npm.cmd test` desde `backend`. En la sesión de PowerShell define `PGHOST=127.0.0.1`, `PGPORT`, `PGUSER` y `PGPASSWORD` de una instancia local de pruebas con permiso para crear bases. Las pruebas exigen esos valores antes de leer `.env`. Buscan el modelo del equipo en `../../BaseDatos/01_modelo_willaricuy.sql` o en la ruta indicada por `MODELO_WILLARICUY`.

La suite crea una base temporal aleatoria, instala el modelo, aplica dos veces las migraciones, prueba las rutas HTTP con identidades ficticias y retira la base al terminar. Google y FCM se simulan. Para ejecutar solo las pruebas de cuenta y foro sin base de datos, usa `node --test test/cuenta-seguridad.test.js test/foro-cuenta-unica.test.js`.

## Abrir la app con este backend

Desde la raíz de Android, esta compilación de depuración conecta el emulador a la API local.

```powershell
.\gradlew.bat assembleDebug -PAPI_COMUNITARIA_URL=http://10.0.2.2:3000
```

Para usar **Run** desde Android Studio con el mismo servidor, crea `willaricuy.local.properties` en la raíz del proyecto y agrega `API_COMUNITARIA_URL=http://10.0.2.2:3000`. Ajusta el puerto al que usa tu backend. Git ignora ese archivo. La opción `-PAPI_COMUNITARIA_URL` y la variable de entorno tienen prioridad sobre el archivo local.

Con un teléfono conectado por ADB, usa `adb reverse tcp:3000 tcp:3000` y compila con `-PAPI_COMUNITARIA_URL=http://127.0.0.1:3000`. Para instalar la app fuera de ese entorno, publica la API detrás de un proxy HTTPS y compila con la URL pública HTTPS. Para probar entre dos instalaciones, habilita la recepción en una y emite una alerta desde la otra, con ambas ubicaciones dentro del radio de 1 km.

## Verificar receptores y activar FCM

Crea en el mismo proyecto de Google un cliente OAuth Android con el paquete y la huella SHA-1 de la firma de la app, y un cliente OAuth web para el servidor. Configura `GOOGLE_WEB_CLIENT_ID` en `backend/.env` con el identificador del cliente web. Android lo obtiene de la API al iniciar la verificación. Consulta [Credential Manager para Android](https://developer.android.com/identity/sign-in/credential-manager-siwg) y [verificación en el servidor](https://developers.google.com/identity/sign-in/android/backend-auth).

1. Registra la app Android `com.example.willaricuy` en Firebase y coloca su `google-services.json` en `app/`.
2. Habilita Firebase Cloud Messaging API para el proyecto. En el backend configura `FIREBASE_PROJECT_ID` y credenciales de aplicación de Google con permiso de envío. Si usas un archivo de cuenta de servicio, guárdalo fuera del repositorio y señala su ruta en `GOOGLE_APPLICATION_CREDENTIALS`. [Configuración de FCM HTTP v1](https://firebase.google.com/docs/cloud-messaging/send/v1-api)
3. Reinicia el backend, instala la app, concede permiso para avisos y activa la recepción. Para recibir avisos por FCM, el dispositivo tiene que poder conectarse a Google Play Services.

El modelo requiere un token push y permiso de notificaciones para seleccionar receptores. Si el servidor tiene desactivado FCM, los avisos quedan en cola y la bandeja permite consultar las solicitudes ya asignadas. El aviso lleva solo el ID y la app consulta el estado al abrirlo.

## Foro y revisión de publicaciones

El foro usa la cuenta de Perfil para leer, acceder al mapa y publicar desde **Guía**. El autor puede consultar el estado en **Mis publicaciones**. Las publicaciones antiguas se conservan sin reasignar sus autores. El mapa se abre desde **Guía y Comunidad** o desde el foro. El color y el número de cada distrito representan todas sus publicaciones públicas, tanto mensajes como avisos. Los envíos pendientes o rechazados quedan fuera del mapa. La búsqueda conserva la escala de intensidad de todos los distritos.

Toca el mapa o el distrito de la lista para consultar las cinco publicaciones más recientes, ordenadas por fecha de creación. La ruta `GET /api/foro/distritos/{id}/publicaciones` usa la sesión de Perfil y devuelve solo el ID, el texto público y la fecha. Se conserva la ruta `/avisos` para versiones anteriores.

Con una cuenta de rol `APROBADOR` entra a **Guía → Foro → Revisar publicaciones**. Abre una publicación, revisa su evidencia y ajusta el texto público antes de aprobar o rechazar. El servidor registra el revisor, impide la autoaprobación y solo acepta la primera decisión. El equipo también puede usar la consola de administración desde `backend` si tiene conexión privada a PostgreSQL.

```powershell
npm.cmd run foro:revisar -- pendientes
npm.cmd run foro:revisar -- ver <id>
npm.cmd run foro:revisar -- foto <id> evidencia.jpg
npm.cmd run foro:revisar -- aprobar <id> texto-publico.txt
npm.cmd run foro:revisar -- rechazar <id>
```

Para publicar el relato tal como se envió, omite `texto-publico.txt` al aprobar. Revisa que el texto público no identifique a personas ni revele direcciones. La referencia del lugar y la foto se guardan para el equipo revisor y quedan fuera de la API pública. Las zonas de calor corresponden al centro de cada distrito y no revelan la ubicación exacta del envío.

## Equipo y conversaciones

[006](sql/006_roles_ayuda.sql) agrega los roles y el historial de chat a las cuentas que realmente inician sesión en la app. Esta parte funciona sin la vinculación de Google para alertas. El registro público siempre crea un `USUARIO`. El servidor comprueba la sesión y el rol en cada solicitud.

En **Guía → Información → Ayuda profesional**, un usuario ve el directorio filtrado por especialidad y sus chats. El primer mensaje abre el hilo. Un `PROFESIONAL` solo ve las personas que le escribieron. Un aprobador puede consultar el directorio. Los mensajes se guardan en PostgreSQL, sin cifrado de extremo a extremo. La app consulta mensajes nuevos cada 3 segundos con el chat abierto y la bandeja cada 6 segundos. No hay avisos de chat en segundo plano.

Las cuentas de clase están marcadas con `demo=true`. Para probarlas con el servidor local configura `HOST=127.0.0.1`, `ROLES_DEMO=true` y el puerto de tu APK en `backend/.env`. No expongas este servidor mediante un proxy o túnel. En producción desactiva `ROLES_DEMO`, usa `NODE_ENV=production` y crea cuentas individuales verificadas con claves propias. Los perfiles de prueba tienen disponibilidad continua y no acreditan atención real.

En una base de desarrollo nueva se puede ejecutar `node src/crear-equipo.js` desde `backend` con un arreglo JSON de 13 objetos con campos `correo` y `clave` por entrada estándar. Los tres primeros son aprobadores. Los diez siguientes reciben las especialidades del directorio. El script cancela el lote si un correo ya existe y nunca reasigna cuentas. No almacenes el arreglo en Git.

## Dónde está cada parte

- [servidor.js](src/servidor.js) recibe las solicitudes y valida sus datos.
- [servicio.js](src/servicio.js) reúne las operaciones de emisión, recepción, respuesta y cancelación.
- [consultas.js](src/consultas.js) contiene las consultas parametrizadas que ejecuta PostgreSQL.
- [notificaciones.js](src/notificaciones.js) toma los avisos pendientes, llama a Firebase y programa reintentos.
- [db.js](src/db.js) lee la configuración y abre las conexiones a PostgreSQL.
- [alertas.test.js](test/alertas.test.js) cubre la integración local de cuentas, respaldo, foro, receptores y avisos.

## Cuenta y privacidad

- [002](sql/002_foro_comunitario.sql) instala el foro y [003](sql/003_cuenta_privacidad.sql) instala los usuarios, las sesiones y el respaldo voluntario de contactos.
- [004](sql/004_foro_cuenta_unica.sql) asocia las nuevas publicaciones con Perfil y [005](sql/005_cuenta_alertas.sql) vincula la cuenta y cada sesión verificada con el modelo de alertas.
- `/api/auth/registro`, `/api/auth/login` y `/api/auth/logout` administran la sesión de siete días. `/api/usuarios/me` y `/api/usuarios/preferencias` gestionan el perfil. Revocar el consentimiento elimina la copia de `/v1/contactos/respaldo`.
- Los POST a `/api/usuarios/receptor/verificar` y `/api/usuarios/receptor/vincular` usan el token de la cuenta. Para las rutas comunitarias, Android envía `Bearer cuenta.<token>` tras verificar. La API resuelve el dispositivo en la sesión. La credencial de invitado solo mantiene las emisiones locales anteriores.
- El PIN protege el perfil y la salida de la vista discreta en Android 6 o superior. Las emergencias siguen accesibles desde Inicio. Android 5 conserva la sesión solo en memoria.
- Quedan pendientes la recuperación de contraseña y la sincronización de comentarios y abrazos. Compartir ubicación prepara el mensaje para que el usuario confirme el envío en WhatsApp o SMS.
