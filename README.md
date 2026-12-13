# Willaricuy

Aplicación Android de acompañamiento y ayuda ante situaciones de violencia, desarrollada en Kotlin con interfaces XML.

## Funciones actuales

- Inicio con **Emergencia**, **Pedir ayuda** y acceso a la bandeja de alertas. La navegación principal reúne **Inicio**, **Guía** y **Perfil**.
- Emisión, recepción y cancelación de alertas comunitarias. El mapa muestra tu ubicación, comisarías y hospitales cercanos. Al aceptar y compartir GPS en una alerta nueva, ambas partes pueden consultar sus últimos puntos mientras el permiso siga vigente. Los avisos llegan a la bandeja de la app y a Android mediante FCM cuando está configurado.
- Foro anónimo en **Guía** para cuentas registradas, con publicaciones revisadas y mapa de calor por distrito. Se puede ampliar el mapa y abrir las cinco publicaciones más recientes de cada zona. El equipo revisor recibe la referencia y la foto adjunta.
- Orientación, información, guía de denuncia, Línea 100, preguntas frecuentes y ayuda profesional.
- Cuenta, perfil y preferencias de privacidad y notificaciones. Configuración inicial opcional con contactos, PIN local y respaldo voluntario.
- Opción **Ocultar**, que muestra una vista discreta con fecha y hora.

Se puede entrar como invitado, consultar orientación y emitir una alerta. El foro, la ayuda profesional y el respaldo voluntario usan la cuenta de Perfil. Para recibir alertas, la sesión se verifica con Google desde Participación y el servidor vincula el dispositivo con el modelo 2.1 de PostgreSQL. Los aprobadores revisan el foro y los profesionales responden desde su bandeja. Consulta la [configuración del equipo y el chat](backend/README.md#equipo-y-conversaciones). Las llamadas y el envío de ubicación por WhatsApp o SMS se confirman en la aplicación externa.

## Tecnologías

Kotlin, layouts XML, AppCompat y SharedPreferences. El mapa usa OpenStreetMap y los avisos usan Firebase Cloud Messaging cuando está configurado. Compatible con Android 5.0 (API 21) o superior.

## Ejecutar el proyecto

1. Abre la carpeta `WillaricuyAndroid` en Android Studio.
2. Selecciona **JDK 17** en la configuración de Gradle e instala **Android SDK Platform 34**.
3. Sincroniza el proyecto con Gradle.
4. Selecciona un emulador o teléfono y pulsa **Run**.

Con JDK 17 configurado, genera el APK de depuración desde PowerShell.

```powershell
.\gradlew.bat assembleDebug
```

El APK se genera en `app/build/outputs/apk/debug/app-debug.apk`.

Para usar las alertas, configura la URL de la API al compilar. El [README del backend](backend/README.md) explica cómo verificar el modelo 2.1, hacer pruebas locales, compilar para el emulador y configurar Firebase.

El foro compartido usa la misma `API_COMUNITARIA_URL`. La sección [Foro y revisión de publicaciones](backend/README.md#foro-y-revisión-de-publicaciones) explica cómo revisar los envíos y publicarlos.

### Configuración del equipo

El repositorio incluye el código, las migraciones 002 a 008 y `backend/.env.example`. Si solo compilas Android, necesitas el archivo `app/google-services.json` del proyecto Firebase para FCM y `API_COMUNITARIA_URL` para conectar con la API. Pon la URL en `willaricuy.local.properties` y recompila. Para la demostración en Render se necesita también `DEMO_ACCESS_KEY` en el mismo archivo privado al compilar la variante `debug`. No compartas la clave ni el APK fuera del equipo de prueba.

Si cada integrante firma su APK con la clave de depuración de su equipo, registra cada SHA-1 en la misma app Android de Firebase para la verificación con Google. Usa `.\\gradlew.bat :app:signingReport` para obtenerla. Descarga nuevamente `google-services.json` después de agregar la huella. Para las pruebas con FCM usa un teléfono con Google Play Services o un emulador con una imagen de Google Play.

Git ignora `google-services.json`, `willaricuy.local.properties`, `local.properties`, los APK, los archivos de firma y el `backend/.env` real. Quien ejecute el servidor configura PostgreSQL y las credenciales de FCM en su entorno. La clave de la cuenta de servicio debe permanecer del lado del servidor.

### Probar en un celular por USB

1. Inicia el backend y confirma que `/api/salud` responda. En este ejemplo escucha en el puerto 3001.
2. Habilita **Opciones de desarrollador** y **Depuración USB** en Android. Conecta el teléfono y acepta la autorización USB. [Guía de Android Studio](https://developer.android.com/studio/run/device?hl=es-419)
3. Desde PowerShell en la raíz del repositorio, conecta el puerto del teléfono al del equipo y genera el APK.

   ```powershell
   $adb = Join-Path $env:LOCALAPPDATA 'Android/Sdk/platform-tools/adb.exe'
   & $adb devices
   & $adb -d reverse tcp:3001 tcp:3001
   .\\gradlew.bat :app:assembleDebug -PAPI_COMUNITARIA_URL=http://127.0.0.1:3001
   & $adb -d install -r app/build/outputs/apk/debug/app-debug.apk
   ```

4. Abre Willaricuy y prueba el acceso de Perfil, la bandeja y el mapa. Para probar FCM usa dos instalaciones en un entorno aislado, por ejemplo un teléfono receptor y un emulador emisor. En el receptor, marca alertas en **Perfil → Notificaciones**, abre **Recepción cercana** y activa la participación durante 15 minutos con una cuenta de Google que coincida con su correo en Willaricuy. Permite el GPS preciso y las notificaciones. Simula en el emulador una ubicación a menos de 1 km del receptor y comprueba los avisos en primer y segundo plano. En ambos dispositivos instala la versión 1.3. Confirma **Aceptar y compartir** y comprueba los puntos en ambos mapas. Revisa la hora de la última actualización. Para actualizar los puntos mantén abiertas la pantalla de alerta del emisor y el mapa del receptor. Al retirar el permiso comprueba que desaparecen los puntos precisos. Cancela la alerta al terminar. Si la participación vence, vuelve a activarla.

La conexión por USB necesita que la API de ese equipo siga activa. Para usar la app desde teléfonos sin USB ni acceso al equipo de desarrollo, compílala con la URL HTTPS de un backend accesible para el equipo.

## Estructura

- `app/src/main/java/com/example/willaricuy/`: pantallas y comportamiento de la aplicación.
- `app/src/main/java/com/example/willaricuy/alertas/`: conexión con la API y recepción de avisos del módulo de alertas comunitarias.
- `app/src/main/res/`: diseños, textos, colores, imágenes y fuentes.
- `backend/`: API, conexión a PostgreSQL, consultas y pruebas de alertas comunitarias.
- `gradle/`: configuración del Gradle Wrapper.
- `licencias/`: licencias de las fuentes Inter y Nunito.

### Configuración inicial (cuenta y privacidad)

Desde la primera apertura mediante el icono de Willaricuy se muestra un asistente de cuatro pasos: bienvenida, cuenta (registro/inicio de sesión o invitado), contactos de confianza, y PIN/preferencias/pantalla discreta. Usa las pantallas existentes y la paleta compartida. Se puede saltar todo desde cualquier paso con «Ir a Inicio ahora», sin requerir conexión ni cuenta; el avance se conserva localmente y al terminar no vuelve a aparecer. El respaldo de los contactos en el asistente se solicita explícitamente después de agregarlos y solo aparece con consentimiento vigente; recuperar agrega sin eliminar contactos locales.

Pruebas en un emulador de desarrollo (sin datos reales):
1. Primera apertura: comprobar «Ir a Inicio ahora», sin backend ni sesión. Verificar que Inicio y el menú de ayuda se abren sin registrarse. No efectuar llamadas reales.
2. Primera apertura con backend: crear cuenta de prueba, alternar registro/login si procede, comprobar que al regresar con sesión válida se muestran los contactos. Cancelar el formulario no debe avanzar.
3. Añadir un contacto ficticio desde el gestor; verificar el contador. Sin consentimiento, los botones de respaldo/recuperación no aparecen. Con consentimiento, respaldar mediante confirmación y recuperar sin duplicar.
4. Configurar PIN opcional, comprobar la pantalla discreta y elegir preferencias; finalizar y volver a abrir para verificar que el asistente no se repite. Comprobar que Perfil permite cambiar las opciones.
5. Girar el emulador en cada paso y confirmar que se conserva el avance. Probar el botón Atrás y omitir contactos y PIN.
