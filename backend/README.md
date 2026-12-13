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

`npm.cmd run db:migrar` comprueba el modelo antes de ejecutar los scripts 002 a 008. Revisa el destino y haz una prueba en una base local antes de aplicarlos en Supabase. El archivo 001 solo verifica el modelo. `db:verificar` indica por separado si faltan cuenta, foro, roles o sus vínculos y devuelve un código distinto de cero si falta alguna parte de la base.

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

## Ubicación nativa y avisos

- En **Compartir ubicación** puedes consultar tu posición y los servicios en un radio de 2 km sin avisar a terceros. La consulta de servicios usa una zona redondeada a dos decimales en Overpass. El mapa usa teselas de OpenStreetMap. La cobertura depende del proveedor. Un guion indica que no hay respuesta disponible.
- La [migración 008](sql/008_encuentro_alerta.sql) habilita el GPS mutuo desde la versión 1.3. Al confirmar el envío se registra `encuentro: true`. El receptor confirma el intercambio y envía su primer `punto` en la respuesta de aceptación. El servidor valida precisión, antigüedad y permisos. Solo el dispositivo que acepta obtiene el GPS del solicitante en el detalle. Solo el dispositivo que emitió la alerta ve los puntos de quienes aceptaron. Las versiones anteriores conservan la precisión aproximada.
- `PUT /api/comunidad/alertas/{id}/ubicacion` sustituye el último punto de cada participante. La pantalla del emisor actualiza cada 20 segundos y el mapa abierto solicita muestras cada 15 segundos. Al salir permanece la última muestra hasta el cierre o retiro. El ayudante puede usar **Dejar de compartir mi GPS** (`PUT /zona` con `{"compartir":false}`), lo cual retira su punto y el acceso preciso. Al cancelar se eliminan los puntos. Al expirar se bloquea su lectura y el proceso de limpieza los elimina.
- Si falla Overpass se utilizan los datos locales de Lima y Callao. Se incluyen centros con nombre que identifica comisaría u hospital, consultados el 13 de diciembre de 2026 en el recuadro (-12.43,-77.21,-11.72,-76.72). El archivo `app/src/main/res/raw/centros_lima.json` contiene una selección de datos de [OpenStreetMap](https://www.openstreetmap.org/copyright), © sus colaboradores, bajo [ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/). La cobertura puede ser incompleta.
- La bandeja consulta solicitudes pendientes en primer plano cada 5 segundos y al recibir FCM. El aviso se oculta en la vista discreta. Seleccionar un receptor o conseguir que FCM acepte un aviso no acredita que una persona lo haya leído.

## Verificar receptores y activar FCM

### Preparación local

1. En [Firebase](https://console.firebase.google.com/) elige el proyecto de la app y registra Android con `com.example.willaricuy`. Desde la raíz ejecuta `.\\gradlew.bat :app:signingReport` y agrega la huella SHA-1 de la firma de prueba. Repite el alta de la huella para cada firma de distribución.
2. Configura Google como proveedor de acceso o crea los clientes OAuth de Android y web en Google Cloud. Este proyecto verifica el ID de Google en Node. No migra las cuentas de Supabase. Descarga el archivo actualizado en `app/google-services.json`. Si el archivo no incluye el cliente web, define `GOOGLE_WEB_CLIENT_ID` en `backend/.env`.
3. Habilita [Firebase Cloud Messaging API](https://console.cloud.google.com/apis/library/fcm.googleapis.com). Usa una cuenta de servicio dedicada con el permiso [cloudmessaging.messages.create](https://docs.cloud.google.com/iam/docs/roles-permissions/firebasecloudmessaging). En un servidor de Google utiliza la identidad del entorno mediante ADC. Para desarrollo local con una clave JSON, guárdala fuera del repositorio en `%USERPROFILE%\\.willaricuy\\fcm.json` o configura su ruta absoluta con barras / en `GOOGLE_APPLICATION_CREDENTIALS`. La clave de servicio es privada y nunca debe incluirse en Android.
4. Desde la raíz, ejecuta `npm --prefix backend run fcm:configurar`. Comprueba el paquete, la correspondencia del proyecto y el cliente web, y pide una validación HTTP v1 sin entregar mensajes. Solo si tiene éxito actualiza `backend/.env`. Para repetir la comprobación sin guardar usa `npm --prefix backend run fcm:verificar`.
5. Reinicia el proceso Node e instala de nuevo Android. En emuladores de esta PC utiliza el puerto real de la API, por ejemplo `http://10.0.2.2:3001`. Para teléfonos fuera de la red de desarrollo despliega la API con HTTPS y configura `API_COMUNITARIA_URL`. Usa `NODE_ENV=production`, `ROLES_DEMO=false` y deshabilita las cuentas de demostración antes de exponer la API.
6. En un entorno aislado con dos dispositivos y Google Play Services, activa la participación con Google en uno, concede los permisos y usa el otro para enviar una alerta de prueba dentro de 1 km. Verifica con la app en primer plano y en segundo plano, abre el aviso, acepta y comparte el GPS, comprueba ambos puntos, retira tu GPS, y cancela la alerta. No envíes pruebas a receptores reales.

### Referencias de integración

Crea en el mismo proyecto de Google un cliente OAuth Android con el paquete y la huella SHA-1 de la firma de la app, y un cliente OAuth web para el servidor. Configura `GOOGLE_WEB_CLIENT_ID` en `backend/.env` con el identificador del cliente web. Android lo obtiene de la API al iniciar la verificación. Consulta [Credential Manager para Android](https://developer.android.com/identity/sign-in/credential-manager-siwg) y [verificación en el servidor](https://developers.google.com/identity/sign-in/android/backend-auth).

Consulta la [configuración de FCM HTTP v1](https://firebase.google.com/docs/cloud-messaging/send/v1-api).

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

## Demostración privada en Render

El modo de demostración remoto conserva las cuentas de clase con sus roles y contraseñas. En el servicio de Render usa `HOST=0.0.0.0`, `NODE_ENV=production`, `ROLES_DEMO=true` y `DEMO_ACCESS_KEY`. La clave debe contener 64 caracteres hexadecimales en minúsculas. Sin una clave válida, la API rechaza iniciar en ese modo.

Copia la misma `DEMO_ACCESS_KEY` y la URL HTTPS de Render como `API_COMUNITARIA_URL` en `willaricuy.local.properties` y compila un APK de depuración. La API requiere esa clave en las solicitudes de la app y conserva la autenticación y los permisos de cada cuenta. La ruta `/api/salud` sigue disponible para la comprobación de Render.

Distribuye el APK de depuración solo a quienes participan en la clase, ya que contiene la clave compartida de la demostración. Usa datos ficticios. Al terminar puedes suspender el servicio o cambiar la clave e invalidar los APK de prueba. Para una instalación pública, configura `ROLES_DEMO=false` y usa cuentas individuales.

## Equipo y conversaciones

[007](sql/007_interacciones_foro.sql) guarda los comentarios y los abrazos de cuentas autenticadas en publicaciones aprobadas. Cada cuenta puede dar un abrazo por publicación y retirarlo.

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
- Sigue pendiente la recuperación de contraseña. Compartir ubicación prepara el mensaje para que el usuario confirme el envío en WhatsApp o SMS.
