# Willaricuy

Aplicación Android de acompañamiento y ayuda ante situaciones de violencia, desarrollada en Kotlin con interfaces XML.

## Funciones actuales

- Inicio con **Emergencia**, **Pedir ayuda** y acceso a la bandeja de alertas. La navegación principal reúne **Inicio**, **Guía** y **Perfil**.
- Emisión, recepción y cancelación de alertas comunitarias. Los receptores pueden aceptar o rechazar la solicitud y consultar la zona aproximada en el mapa al aceptar.
- Foro anónimo en **Guía** para cuentas registradas, con publicaciones revisadas y mapa de calor por distrito. Se puede ampliar el mapa y abrir las cinco publicaciones más recientes de cada zona. El equipo revisor recibe la referencia y la foto adjunta.
- Orientación, información, guía de denuncia, Línea 100, preguntas frecuentes y ayuda profesional.
- Cuenta, perfil y preferencias de privacidad, notificaciones e idioma. Configuración inicial opcional con contactos, PIN local y respaldo voluntario.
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
